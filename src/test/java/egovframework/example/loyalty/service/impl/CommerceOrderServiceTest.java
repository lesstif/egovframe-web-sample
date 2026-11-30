/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package egovframework.example.loyalty.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.transaction.TestTransaction;

import egovframework.example.loyalty.service.CommerceEvent;
import egovframework.example.loyalty.service.CommerceEventType;
import egovframework.example.loyalty.service.CommerceOrderService;
import egovframework.example.loyalty.service.CustomerVO;
import egovframework.example.loyalty.service.LedgerEntryType;
import egovframework.example.loyalty.service.LoyaltyLedgerEntryVO;
import egovframework.example.loyalty.service.LoyaltyReadService;
import egovframework.example.loyalty.service.OrderState;
import egovframework.example.loyalty.service.OrderVO;
import egovframework.example.loyalty.service.PaymentProvider;
import egovframework.test.EgovTestAbstractSpring;

/**
 * Focused contract checks for paid-order transitions and their ledger effects.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
@ContextConfiguration(classes = { EgovTestAbstractSpring.class, CommerceOrderServiceImpl.class,
		LoyaltyReadServiceImpl.class },
		initializers = CommerceOrderServiceTest.PaymentFixture.class)
class CommerceOrderServiceTest extends EgovTestAbstractSpring {

	@Autowired
	private CommerceOrderService commerce;
	@Autowired
	private FakePayment payments;
	@Autowired
	private CustomerMapper customers;
	@Autowired
	private OrderMapper orders;
	@Autowired
	private LoyaltyLedgerMapper ledger;
	@Autowired
	private CommerceEventMapper events;
	@Autowired
	private LoyaltyReadService reads;

	private UUID customerId;

	@BeforeEach
	void createCustomer() {
		payments.charges.clear();
		payments.refunds.clear();
		payments.appliedCharges.clear();
		payments.appliedRefunds.clear();
		customerId = UUID.randomUUID();
		customers.insertCustomer(new CustomerVO(customerId, "fixture-" + customerId));
	}

	@Test
	void P1_A1_paid_order_earns_one_percent_rounded_down_excluding_shipping() {
		UUID firstOrder = order(45_900, 3_000, 0);
		UUID secondOrder = order(990, 2_000, 0);

		CommerceEvent paid = commerce.recordPayment(firstOrder);
		commerce.recordPayment(secondOrder);

		assertThat(paid.type()).isEqualTo(CommerceEventType.ORDER_PAID);
		assertThat(paid.eventType()).isEqualTo("order.paid");
		assertThat(paid.orderId()).isEqualTo(firstOrder);
		assertThat(paid.customerId()).isEqualTo(customerId);
		assertThat(paid.currency()).isEqualTo("KRW");
		assertThat(paid.itemAmount()).isEqualTo(45_900);
		assertThat(paid.paidAmount()).isEqualTo(45_900);
		assertThat(paid.shippingFee()).isEqualTo(3_000);
		assertThat(paid.pointsRedeemed()).isZero();
		assertThat(events.findEvent(paid.eventId()).occurredAt()).isEqualTo(paid.occurredAt());
		assertThat(orders.findOrder(firstOrder).state()).isEqualTo(OrderState.PAID);
		assertThat(payments.charges).containsExactly(48_900L, 2_990L);
		assertThat(ledger.findEarnByOrder(firstOrder).points()).isEqualTo(459);
		assertThat(ledger.findEarnByOrder(secondOrder).points()).isEqualTo(9);
	}

	@Test
	void P1_A2_balance_is_the_signed_sum_of_the_customers_ledger() {
		UUID firstOrder = order(45_900, 0, 0);
		commerce.recordPayment(firstOrder);
		commerce.recordPayment(order(990, 0, 0));
		commerce.cancel(firstOrder, "cancelled by request");

		assertThat(ledger.selectEntries(customerId)).extracting(LoyaltyLedgerEntryVO::points)
				.containsExactlyInAnyOrder(459L, 9L, -459L);
		assertThat(ledger.selectBalance(customerId)).isEqualTo(BigInteger.valueOf(9));
	}

	@Test
	void P1_A3_repeated_paid_delivery_returns_original_event_and_earns_once() {
		UUID order = order(99, 400, 0);
		assertThat(commerce.redeliver(UUID.randomUUID())).isEmpty();
		CommerceEvent original = commerce.recordPayment(order);

		assertThat(commerce.redeliver(original.eventId())).contains(original);
		assertThat(commerce.recordPayment(order)).isEqualTo(original);
		assertThat(payments.charges).containsExactly(499L);
		assertThat(ledger.selectEntries(customerId)).singleElement()
				.satisfies(entry -> {
					assertThat(entry.type()).isEqualTo(LedgerEntryType.EARN);
					assertThat(entry.points()).isZero();
				});
	}

	@Test
	void P1_A3_payment_provider_deduplicates_retries_after_order_transaction_rollback() {
		UUID order = order(45_900, 3_000, 0);
		TestTransaction.flagForCommit();
		TestTransaction.end();

		TestTransaction.start();
		CommerceEvent rolledBackPayment = commerce.recordPayment(order);
		TestTransaction.flagForRollback();
		TestTransaction.end();

		TestTransaction.start();
		assertThat(orders.findOrder(order).state()).isEqualTo(OrderState.CREATED);
		assertThat(commerce.redeliver(rolledBackPayment.eventId())).isEmpty();
		assertThat(ledger.selectEntries(customerId)).isEmpty();
		CommerceEvent paid = commerce.recordPayment(order);
		TestTransaction.flagForCommit();
		TestTransaction.end();

		TestTransaction.start();
		assertThat(commerce.redeliver(paid.eventId())).contains(paid);
		assertThat(commerce.recordPayment(order)).isEqualTo(paid);
		assertThat(ledger.selectEntries(customerId)).extracting(LoyaltyLedgerEntryVO::points).containsExactly(459L);
		CommerceEvent rolledBackRefund = commerce.refund(order, "full refund");
		TestTransaction.flagForRollback();
		TestTransaction.end();

		TestTransaction.start();
		assertThat(orders.findOrder(order).state()).isEqualTo(OrderState.PAID);
		assertThat(commerce.redeliver(rolledBackRefund.eventId())).isEmpty();
		assertThat(ledger.selectBalance(customerId)).isEqualTo(BigInteger.valueOf(459));
		CommerceEvent refunded = commerce.refund(order, "full refund");
		TestTransaction.flagForCommit();
		TestTransaction.end();

		TestTransaction.start();
		assertThat(commerce.redeliver(refunded.eventId())).contains(refunded);
		assertThat(commerce.refund(order, "full refund")).isEqualTo(refunded);
		assertThat(orders.findOrder(order).state()).isEqualTo(OrderState.REFUNDED);
		assertThat(ledger.selectBalance(customerId)).isZero();
		assertThat(ledger.selectEntries(customerId)).extracting(LoyaltyLedgerEntryVO::points)
				.containsExactlyInAnyOrder(459L, -459L);
		assertThat(payments.charges).containsExactly(48_900L, 48_900L);
		assertThat(payments.refunds).containsExactly(48_900L, 48_900L);
		assertThat(payments.appliedCharges).containsExactlyEntriesOf(Map.of(order, 48_900L));
		assertThat(payments.appliedRefunds).containsExactlyEntriesOf(Map.of(order, 48_900L));
	}

	@Test
	void P1_A4_terminal_transition_is_retryable_until_paid_and_then_applies_only_once() {
		UUID order = order(20_000, 500, 0);

		assertThatThrownBy(() -> commerce.refund(order, "early"))
				.isInstanceOf(CommerceOrderService.PaymentNotProcessedException.class);
		assertThat(events.findEventByOrderAndType(order, CommerceEventType.ORDER_REFUNDED)).isNull();
		assertThat(orders.findOrder(order).state()).isEqualTo(OrderState.CREATED);
		assertThat(ledger.selectEntries(customerId)).isEmpty();
		assertThat(payments.refunds).isEmpty();

		CommerceEvent paid = commerce.recordPayment(order);
		CommerceEvent refunded = commerce.refund(order, "refund requested");

		assertThat(refunded.type()).isEqualTo(CommerceEventType.ORDER_REFUNDED);
		assertThat(refunded.reason()).isEqualTo("refund requested");
		assertThat(refunded.pointsShortfall()).isZero();
		assertThat(refunded.refundAmount()).isEqualTo(20_500);
		assertThat(orders.findOrder(order).state()).isEqualTo(OrderState.REFUNDED);
		assertThat(commerce.refund(order, "different reason")).isEqualTo(refunded);
		assertThat(commerce.redeliver(refunded.eventId())).contains(refunded);
		assertThat(commerce.redeliver(paid.eventId())).contains(paid);
		assertThatThrownBy(() -> commerce.cancel(order, "different terminal action"))
				.isInstanceOf(IllegalStateException.class);
		assertThat(payments.refunds).containsExactly(20_500L);
		assertThat(ledger.selectEntries(customerId)).extracting(LoyaltyLedgerEntryVO::points)
				.containsExactlyInAnyOrder(200L, -200L);
		assertThat(ledger.selectBalance(customerId)).isZero();
	}

	@Test
	void P1_A4_refund_deducts_only_the_unrecoverable_points_from_money() {
		UUID order = order(40_000, 0, 0);
		commerce.recordPayment(order);
		ledger.insertEntry(new LoyaltyLedgerEntryVO(UUID.randomUUID(), customerId, order(300, 0, 300),
				LedgerEntryType.REDEEM, -300, "fixture redemption", Instant.now()));

		CommerceEvent refund = commerce.refund(order, "refund requested");

		assertThat(refund.pointsShortfall()).isEqualTo(300);
		assertThat(refund.refundAmount()).isEqualTo(39_700);
		assertThat(payments.refunds).containsExactly(39_700L);
		assertThat(ledger.selectEntries(customerId)).anySatisfy(entry -> {
			assertThat(entry.type()).isEqualTo(LedgerEntryType.REVERSAL);
			assertThat(entry.points()).isEqualTo(-100);
		});
		assertThat(ledger.selectBalance(customerId)).isZero();
	}

	@Test
	void P1_A4_empty_balance_still_records_a_reversal_and_the_full_shortfall() {
		UUID order = order(40_000, 0, 0);
		commerce.recordPayment(order);
		ledger.insertEntry(new LoyaltyLedgerEntryVO(UUID.randomUUID(), customerId, order(400, 0, 400),
				LedgerEntryType.REDEEM, -400, "fixture redemption", Instant.now()));

		CommerceEvent refund = commerce.refund(order, "refund requested");

		assertThat(refund.pointsShortfall()).isEqualTo(400);
		assertThat(refund.refundAmount()).isEqualTo(39_600);
		assertThat(ledger.selectEntries(customerId).stream()
				.filter(entry -> entry.orderId().equals(order) && entry.type() == LedgerEntryType.REVERSAL))
				.extracting(LoyaltyLedgerEntryVO::points).containsExactly(0L);
		assertThat(ledger.selectBalance(customerId)).isZero();
	}

	@Test
	void P1_A2_P1_A4_large_balance_is_read_exactly_and_reversed_without_narrowing() {
		// Each maximum-price order earns 92,233,720,368,547,758 points.
		// After 100 such orders, a 400-point award pushes the balance past Long.MAX_VALUE.
		for (int i = 0; i < 100; i++) {
			commerce.recordPayment(order(Long.MAX_VALUE, 0, 0));
		}
		UUID order = order(40_000, 0, 0);
		commerce.recordPayment(order);
		assertThat(reads.balance("fixture-" + customerId)).contains(new BigInteger("9223372036854776200"));

		CommerceEvent refund = commerce.refund(order, "full refund");

		assertThat(refund.pointsShortfall()).isZero();
		assertThat(refund.refundAmount()).isEqualTo(40_000);
		assertThat(ledger.selectEntries(customerId).stream()
				.filter(entry -> entry.orderId().equals(order) && entry.type() == LedgerEntryType.REVERSAL))
				.extracting(LoyaltyLedgerEntryVO::points).containsExactly(-400L);
		assertThat(reads.balance("fixture-" + customerId)).contains(new BigInteger("9223372036854775800"));
	}

	@Test
	void P1_A4_returns_previously_redeemed_points_then_reverses_earned_points() {
		commerce.recordPayment(order(1_000_000, 0, 0));
		UUID order = order(50_000, 3_000, 10_000);
		ledger.insertEntry(new LoyaltyLedgerEntryVO(UUID.randomUUID(), customerId, order,
				LedgerEntryType.REDEEM, -10_000, "fixture redemption", Instant.now()));

		CommerceEvent paid = commerce.recordPayment(order);
		CommerceEvent cancelled = commerce.cancel(order, "cancelled by request");

		assertThat(paid.paidAmount()).isEqualTo(40_000);
		assertThat(ledger.findEarnByOrder(order).points()).isEqualTo(400);
		assertThat(cancelled.refundAmount()).isEqualTo(43_000);
		assertThat(ledger.selectEntries(customerId).stream()
				.filter(entry -> entry.orderId().equals(order) && entry.type() == LedgerEntryType.REVERSAL))
				.extracting(LoyaltyLedgerEntryVO::points).containsExactlyInAnyOrder(10_000L, -400L);
		assertThat(ledger.selectBalance(customerId)).isEqualTo(BigInteger.valueOf(10_000));
	}

	private UUID order(long items, long shipping, long redeemed) {
		UUID order = UUID.randomUUID();
		orders.insertOrder(new OrderVO(order, customerId, OrderState.CREATED, items, shipping, redeemed, null, null));
		return order;
	}

	static class PaymentFixture implements ApplicationContextInitializer<ConfigurableApplicationContext> {
		@Override
		public void initialize(ConfigurableApplicationContext context) {
			context.getBeanFactory().registerSingleton("paymentProvider", new FakePayment());
		}
	}

	private static class FakePayment implements PaymentProvider {
		private final List<Long> charges = new ArrayList<>();
		private final List<Long> refunds = new ArrayList<>();
		private final Map<UUID, Long> appliedCharges = new HashMap<>();
		private final Map<UUID, Long> appliedRefunds = new HashMap<>();

		@Override
		public void charge(UUID orderId, long amount) {
			charges.add(amount);
			applyOnce(appliedCharges, orderId, amount);
		}

		@Override
		public void refund(UUID orderId, long amount) {
			refunds.add(amount);
			applyOnce(appliedRefunds, orderId, amount);
		}

		private static void applyOnce(Map<UUID, Long> effects, UUID orderId, long amount) {
			Long priorAmount = effects.putIfAbsent(orderId, amount);
			if (priorAmount != null && priorAmount != amount) {
				throw new IllegalStateException("Conflicting retry amount.");
			}
		}
	}
}
