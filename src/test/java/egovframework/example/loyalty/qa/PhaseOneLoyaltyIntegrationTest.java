/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package egovframework.example.loyalty.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import egovframework.example.loyalty.service.CommerceEvent;
import egovframework.example.loyalty.service.CommerceEventType;
import egovframework.example.loyalty.service.CommerceEventVO;
import egovframework.example.loyalty.service.CommerceOrderService;
import egovframework.example.loyalty.service.CustomerTokenVerifier;
import egovframework.example.loyalty.service.CustomerVO;
import egovframework.example.loyalty.service.LedgerEntryType;
import egovframework.example.loyalty.service.LoyaltyLedgerEntryVO;
import egovframework.example.loyalty.service.OrderState;
import egovframework.example.loyalty.service.OrderVO;
import egovframework.example.loyalty.service.PaymentProvider;
import egovframework.example.loyalty.service.impl.CommerceEventMapper;
import egovframework.example.loyalty.service.impl.CustomerMapper;
import egovframework.example.loyalty.service.impl.LoyaltyLedgerMapper;
import egovframework.example.loyalty.service.impl.OrderMapper;
import egovframework.test.EgovTestAbstractSpringMvc;

/**
 * Exercises Phase 1 through the order service, production SQL and MVC routes.
 *
 * @author eGovFrame
 * @since 2026-11-30
 * @version 1.0
 */
class PhaseOneLoyaltyIntegrationTest extends EgovTestAbstractSpringMvc {

	private static final String BALANCE_ROUTE = "/loyalty/balance.do";
	private static final String LEDGER_ROUTE = "/loyalty/ledger.do";

	@Autowired
	private CommerceOrderService orderService;

	@Autowired
	private CustomerMapper customers;

	@Autowired
	private OrderMapper orders;

	@Autowired
	private LoyaltyLedgerMapper ledger;

	@Autowired
	private CommerceEventMapper events;

	@Autowired
	private RequestMappingHandlerMapping mappings;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@TestBean(methodName = "testPaymentProvider")
	private PaymentProvider paymentProvider;

	@TestBean(methodName = "testTokenVerifier")
	private CustomerTokenVerifier tokenVerifier;

	@Test
	void P1_A1_order_service_earns_on_paid_items_only_and_rounds_down() {
		UUID customer = customer("earn");
		UUID contractOrder = order(customer, 45_900, 3_000, 0);
		UUID roundingOrder = order(customer, 990, 500, 0);
		// Preload only the order amounts from commerce §3. No checkout or redemption path is needed.
		UUID discountedOrder = order(customer, 50_000, 3_000, 10_000);

		CommerceEvent first = orderService.recordPayment(contractOrder);
		CommerceEvent rounded = orderService.recordPayment(roundingOrder);
		CommerceEvent discounted = orderService.recordPayment(discountedOrder);

		assertPaid(first, contractOrder, customer, 45_900, 3_000, 0, 459);
		assertPaid(rounded, roundingOrder, customer, 990, 500, 0, 9);
		assertPaid(discounted, discountedOrder, customer, 40_000, 3_000, 10_000, 400);
		assertThat(ledger.selectBalance(customer)).isEqualTo(BigInteger.valueOf(868));
	}

	@Test
	void P1_A2_balance_endpoint_returns_exact_whole_points_beyond_long_range() throws Exception {
		UUID customer = customerWithSubject("verified-large");
		for (int i = 0; i < 100; i++) {
			orderService.recordPayment(order(customer, Long.MAX_VALUE, 0, 0));
		}
		orderService.recordPayment(order(customer, 800, 0, 0));

		// A hundred awards of floor(Long.MAX_VALUE / 100), plus eight points, is 2^63.
		BigInteger expectedBalance = BigInteger.ONE.shiftLeft(63);
		assertThat(ledger.selectBalance(customer)).isEqualTo(expectedBalance);
		String response = mockMvc.perform(get(BALANCE_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer token-large"))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(response).isEqualTo("{\"balance\":" + expectedBalance + "}");
	}

	@Test
	void P1_A1_paid_order_change_event_and_earn_roll_back_together() {
		UUID customer = customer("rollback");
		UUID order = order(customer, 45_900, 3_000, 0);

		new TransactionTemplate(transactionManager).executeWithoutResult(transaction -> {
			CommerceEvent paid = orderService.recordPayment(order);
			assertPaid(paid, order, customer, 45_900, 3_000, 0, 459);
			transaction.setRollbackOnly();
		});

		assertThat(orders.findOrder(order).state()).isEqualTo(OrderState.CREATED);
		assertThat(events.findEventByOrderAndType(order, CommerceEventType.ORDER_PAID)).isNull();
		assertThat(ledger.selectEntries(customer)).isEmpty();
	}

	@Test
	void P1_A3_simultaneous_payments_and_later_retry_record_one_earn() throws Exception {
		UUID customer = customer("replay");
		UUID order = order(customer, 45_900, 3_000, 0);
		CountDownLatch transactionsOpened = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService workers = Executors.newFixedThreadPool(2);
		try {
			Future<CommerceEvent> first = workers.submit(() -> recordPaymentWhenReady(order, transactionsOpened, start));
			Future<CommerceEvent> second = workers.submit(() -> recordPaymentWhenReady(order, transactionsOpened, start));
			assertThat(transactionsOpened.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			CommerceEvent paid = first.get(10, TimeUnit.SECONDS);
			assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(paid);
			assertThat(orderService.recordPayment(order)).isEqualTo(paid);
			assertThat(ledger.selectEntries(customer)).singleElement().satisfies(entry -> {
				assertThat(entry.orderId()).isEqualTo(order);
				assertThat(entry.type()).isEqualTo(LedgerEntryType.EARN);
				assertThat(entry.points()).isEqualTo(459);
			});
			assertThat(ledger.selectBalance(customer)).isEqualTo(BigInteger.valueOf(459));
			assertThat(payment().charges).containsOnlyOnce(new Payment(order, 48_900));
		} finally {
			start.countDown();
			workers.shutdownNow();
			assertThat(workers.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
		}
	}

	@Test
	void P1_A4_cancel_and_refund_each_append_one_reversal_and_preserve_earns() {
		UUID customer = customer("terminal");
		UUID cancelledOrder = order(customer, 45_900, 3_000, 0);
		UUID refundedOrder = order(customer, 990, 500, 0);
		orderService.recordPayment(cancelledOrder);
		orderService.recordPayment(refundedOrder);

		CommerceEvent cancellation = orderService.cancel(cancelledOrder, "Cancelled");
		CommerceEvent refund = orderService.refund(refundedOrder, "Refunded");
		assertThat(orderService.cancel(cancelledOrder, "Retry")).isEqualTo(cancellation);
		assertThat(orderService.refund(refundedOrder, "Retry")).isEqualTo(refund);

		assertStoredEvent(cancellation, cancelledOrder, CommerceEventType.ORDER_CANCELLED, "order.cancelled", "Cancelled");
		assertStoredEvent(refund, refundedOrder, CommerceEventType.ORDER_REFUNDED, "order.refunded", "Refunded");
		assertTerminal(cancelledOrder, OrderState.CANCELLED, 0, 48_900);
		assertTerminal(refundedOrder, OrderState.REFUNDED, 0, 1_490);
		assertOrderEntries(customer, cancelledOrder, 459, -459);
		assertOrderEntries(customer, refundedOrder, 9, -9);
		assertThat(ledger.selectBalance(customer)).isZero();
		assertThat(payment().refunds).containsOnlyOnce(new Payment(cancelledOrder, 48_900))
				.containsOnlyOnce(new Payment(refundedOrder, 1_490));
	}

	@Test
	void P1_A4_refund_caps_reversal_and_subtracts_the_section_four_shortfall() {
		UUID customer = customer("shortfall");
		UUID order = order(customer, 40_000, 0, 0);
		orderService.recordPayment(order);
		assertThat(ledger.selectBalance(customer)).isEqualTo(BigInteger.valueOf(400));

		recordFixtureRedemption(customer, order(customer, 300, 0, 300));
		assertThat(ledger.selectBalance(customer)).isEqualTo(BigInteger.valueOf(100));

		CommerceEvent refund = orderService.refund(order, "Full refund");

		assertStoredEvent(refund, order, CommerceEventType.ORDER_REFUNDED, "order.refunded", "Full refund");
		assertTerminal(order, OrderState.REFUNDED, 300, 39_700);
		assertOrderEntries(customer, order, 400, -100);
		assertThat(ledger.selectBalance(customer)).isZero();
		assertThat(payment().refunds).containsOnlyOnce(new Payment(order, 39_700));
	}

	@Test
	void P1_A4_refund_returns_redeemed_points_before_removing_the_earned_points() {
		UUID customer = customer("refund-redeemed");
		orderService.recordPayment(order(customer, 30_000, 0, 0));
		UUID refundOrder = order(customer, 40_300, 0, 300);
		recordFixtureRedemption(customer, refundOrder);
		orderService.recordPayment(refundOrder);
		recordFixtureRedemption(customer, order(customer, 300, 0, 300));
		assertThat(ledger.selectBalance(customer)).isEqualTo(BigInteger.valueOf(100));

		orderService.refund(refundOrder, "Full refund");

		assertTerminal(refundOrder, OrderState.REFUNDED, 0, 40_000);
		assertThat(ledger.selectEntries(customer)).filteredOn(entry -> entry.orderId().equals(refundOrder)
				&& entry.type() == LedgerEntryType.REVERSAL).extracting(LoyaltyLedgerEntryVO::points)
				.containsExactlyInAnyOrder(300L, -400L);
		assertThat(ledger.selectBalance(customer)).isZero();
	}

	@Test
	void P1_A5_verified_subject_reads_only_its_balance_and_ledger() throws Exception {
		UUID firstCustomer = customerWithSubject("verified-first");
		UUID secondCustomer = customerWithSubject("verified-second");
		UUID firstOrder = order(firstCustomer, 45_900, 3_000, 0);
		UUID secondOrder = order(secondCustomer, 990, 500, 0);
		orderService.recordPayment(firstOrder);
		orderService.recordPayment(secondOrder);

		String firstBalance = mockMvc.perform(get(BALANCE_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer token-first"))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String secondBalance = mockMvc.perform(get(BALANCE_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer token-second"))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(firstBalance).isEqualTo("{\"balance\":459}");
		assertThat(secondBalance).isEqualTo("{\"balance\":9}");

		String firstHistory = mockMvc.perform(get(LEDGER_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer token-first"))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String secondHistory = mockMvc.perform(get(LEDGER_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer token-second"))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(firstHistory).contains(firstOrder.toString()).doesNotContain(secondOrder.toString());
		assertThat(secondHistory).contains(secondOrder.toString()).doesNotContain(firstOrder.toString());

		for (String route : List.of(BALANCE_ROUTE, LEDGER_ROUTE)) {
			assertDenied(route, "customerId", secondCustomer.toString(), secondOrder);
			assertDenied(route, "customer_id", secondCustomer.toString(), secondOrder);
			assertDenied(route, "authSubject", "verified-second", secondOrder);
			assertDenied(route, "auth_subject", "verified-second", secondOrder);
			mockMvc.perform(get(route)).andExpect(status().isUnauthorized());
			mockMvc.perform(get(route).header(HttpHeaders.AUTHORIZATION, "Bearer verified-first"))
					.andExpect(status().isUnauthorized());
			mockMvc.perform(get(route).header(HttpHeaders.AUTHORIZATION, "Bearer token-unmapped"))
					.andExpect(status().isForbidden());
		}
	}

	@Test
	void P1_A1_order_event_ingress_is_not_registered_in_MVC() throws Exception {
		var loyaltyMappings = mappings.getHandlerMethods().entrySet().stream()
				.filter(mapping -> mapping.getValue().getBeanType().getPackageName()
						.startsWith("egovframework.example.loyalty."))
				.toList();
		assertThat(loyaltyMappings).allSatisfy(mapping -> assertThat(mapping.getKey().getMethodsCondition().getMethods())
				.containsExactly(RequestMethod.GET));
		assertThat(loyaltyMappings.stream().flatMap(mapping -> mapping.getKey().getPatternValues().stream()))
				.containsExactlyInAnyOrder(BALANCE_ROUTE, LEDGER_ROUTE);
		for (String route : List.of(BALANCE_ROUTE, LEDGER_ROUTE)) {
			mockMvc.perform(post(route).header(HttpHeaders.AUTHORIZATION, "Bearer token-first"))
					.andExpect(status().isMethodNotAllowed());
		}
	}

	private void assertPaid(CommerceEvent event, UUID order, UUID customer, long paidAmount, long shippingFee,
			long pointsRedeemed, long earnedPoints) {
		assertThat(event.orderId()).isEqualTo(order);
		assertThat(event.customerId()).isEqualTo(customer);
		assertThat(event.currency()).isEqualTo("KRW");
		assertThat(event.paidAmount()).isEqualTo(paidAmount);
		assertThat(event.itemAmount()).isEqualTo(paidAmount + pointsRedeemed);
		assertThat(event.shippingFee()).isEqualTo(shippingFee);
		assertThat(event.pointsRedeemed()).isEqualTo(pointsRedeemed);
		assertStoredEvent(event, order, CommerceEventType.ORDER_PAID, "order.paid", null);
		assertThat(orders.findOrder(order).state()).isEqualTo(OrderState.PAID);
		assertThat(ledger.findEarnByOrder(order)).satisfies(entry -> {
			assertThat(entry.customerId()).isEqualTo(customer);
			assertThat(entry.points()).isEqualTo(earnedPoints);
		});
		assertThat(payment().charges).containsOnlyOnce(new Payment(order, paidAmount + shippingFee));
	}

	private void assertStoredEvent(CommerceEvent event, UUID order, CommerceEventType type, String eventType,
			String reason) {
		assertThat(event.type()).isEqualTo(type);
		assertThat(event.eventType()).isEqualTo(eventType);
		CommerceEventVO stored = events.findEventByOrderAndType(order, type);
		assertThat(stored).isEqualTo(new CommerceEventVO(event.eventId(), order, type, event.occurredAt(), reason));
		assertThat(events.findEvent(event.eventId())).isEqualTo(stored);
	}

	private void assertTerminal(UUID order, OrderState state, long shortfall, long refundAmount) {
		OrderVO saved = orders.findOrder(order);
		assertThat(saved.state()).isEqualTo(state);
		assertThat(saved.pointsShortfall()).isEqualTo(shortfall);
		assertThat(saved.refundAmount()).isEqualTo(refundAmount);
	}

	private void assertOrderEntries(UUID customer, UUID order, long earn, long reversal) {
		List<LoyaltyLedgerEntryVO> entries = ledger.selectEntries(customer);
		assertThat(entries.stream().filter(entry -> entry.orderId().equals(order) && entry.type() == LedgerEntryType.EARN))
				.singleElement().satisfies(entry -> assertThat(entry.points()).isEqualTo(earn));
		assertThat(entries.stream().filter(entry -> entry.orderId().equals(order) && entry.type() == LedgerEntryType.REVERSAL))
				.singleElement().satisfies(entry -> assertThat(entry.points()).isEqualTo(reversal));
	}

	private void assertDenied(String route, String selector, String value, UUID inaccessibleOrder) throws Exception {
		String response = mockMvc.perform(get(route).header(HttpHeaders.AUTHORIZATION, "Bearer token-first")
				.param(selector, value)).andExpect(status().isForbidden())
				.andReturn().getResponse().getContentAsString();
		assertThat(response).doesNotContain(inaccessibleOrder.toString(), "\"balance\"", "\"entries\"");
	}

	private CommerceEvent recordPaymentWhenReady(UUID order, CountDownLatch transactionsOpened, CountDownLatch start) {
		// Both worker threads must have their own active transaction before either calls the service.
		return new TransactionTemplate(transactionManager).execute(transaction -> {
			transactionsOpened.countDown();
			try {
				if (!start.await(5, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Concurrent payment calls did not start");
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("Concurrent payment call was interrupted", e);
			}
			return orderService.recordPayment(order);
		});
	}

	private UUID customer(String purpose) {
		return customerWithSubject(purpose + "-" + UUID.randomUUID());
	}

	private UUID customerWithSubject(String subject) {
		UUID id = UUID.randomUUID();
		customers.insertCustomer(new CustomerVO(id, subject));
		return id;
	}

	private UUID order(UUID customer, long amount, long shipping, long redeemed) {
		UUID id = UUID.randomUUID();
		orders.insertOrder(new OrderVO(id, customer, OrderState.CREATED, amount, shipping, redeemed, null, null));
		return id;
	}

	private void recordFixtureRedemption(UUID customer, UUID order) {
		ledger.insertEntry(new LoyaltyLedgerEntryVO(UUID.randomUUID(), customer, order,
				LedgerEntryType.REDEEM, -300, "Fixture redemption", Instant.now()));
	}

	private RecordingPaymentProvider payment() {
		return (RecordingPaymentProvider) paymentProvider;
	}

	static PaymentProvider testPaymentProvider() {
		return new RecordingPaymentProvider();
	}

	static CustomerTokenVerifier testTokenVerifier() {
		return token -> switch (token) {
			case "token-first" -> Optional.of("verified-first");
			case "token-second" -> Optional.of("verified-second");
			case "token-large" -> Optional.of("verified-large");
			case "token-unmapped" -> Optional.of("not-mapped-to-a-customer");
			default -> Optional.empty();
		};
	}

	private record Payment(UUID order, long amount) {
	}

	private static final class RecordingPaymentProvider implements PaymentProvider {
		private final List<Payment> charges = new CopyOnWriteArrayList<>();
		private final List<Payment> refunds = new CopyOnWriteArrayList<>();

		@Override
		public void charge(UUID order, long amount) {
			charges.add(new Payment(order, amount));
		}

		@Override
		public void refund(UUID order, long amount) {
			refunds.add(new Payment(order, amount));
		}
	}
}
