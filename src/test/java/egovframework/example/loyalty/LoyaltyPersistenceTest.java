/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package egovframework.example.loyalty;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import jakarta.annotation.Resource;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.context.ContextConfiguration;

import egovframework.example.loyalty.service.CommerceEventType;
import egovframework.example.loyalty.service.CommerceEventVO;
import egovframework.example.loyalty.service.CustomerVO;
import egovframework.example.loyalty.service.LedgerEntryType;
import egovframework.example.loyalty.service.LoyaltyLedgerEntryVO;
import egovframework.example.loyalty.service.OrderState;
import egovframework.example.loyalty.service.OrderVO;
import egovframework.example.loyalty.service.impl.CommerceEventMapper;
import egovframework.example.loyalty.service.impl.CustomerMapper;
import egovframework.example.loyalty.service.impl.LoyaltyLedgerMapper;
import egovframework.example.loyalty.service.impl.OrderMapper;
import egovframework.test.EgovTestAbstractSpring;

/**
 * Exercises the loyalty SQL through the actual Spring-registered mappers.
 *
 * @author Factory
 * @since 2026.11.30
 * @version 1.0
 */
@ContextConfiguration(classes = EgovTestAbstractSpring.class)
class LoyaltyPersistenceTest extends EgovTestAbstractSpring {

	private static final Instant TEST_TIME = Instant.parse("2026-11-30T06:00:00.123456789Z");

	@Resource(name = "customerMapper")
	private CustomerMapper customers;

	@Resource(name = "orderMapper")
	private OrderMapper orders;

	@Resource(name = "commerceEventMapper")
	private CommerceEventMapper events;

	@Resource(name = "loyaltyLedgerMapper")
	private LoyaltyLedgerMapper ledger;

	@Test
	void P1_A2_balance_sums_signed_entries_for_customer() {
		var order = createOrder();
		var otherOrder = createOrder();
		assertThat(ledger.selectBalance(order.customerId())).isZero();
		assertThat(ledger.selectEntries(order.customerId())).isEmpty();

		var earn = entry(order, LedgerEntryType.EARN, 459, 0);
		var redeem = entry(order, LedgerEntryType.REDEEM, -120, 1);
		var reversal = entry(order, LedgerEntryType.REVERSAL, -39, 2);
		var returnedPoints = entry(order, LedgerEntryType.REVERSAL, 25, 3);
		ledger.insertEntry(returnedPoints);
		ledger.insertEntry(reversal);
		ledger.insertEntry(redeem);
		ledger.insertEntry(earn);
		ledger.insertEntry(entry(otherOrder, LedgerEntryType.EARN, 3_000_000_000L, 0));

		assertThat(ledger.selectBalance(order.customerId())).isEqualTo(BigInteger.valueOf(325));
		assertThat(ledger.selectBalance(otherOrder.customerId())).isEqualTo(BigInteger.valueOf(3_000_000_000L));
		assertThat(ledger.selectEntries(order.customerId())).containsExactly(earn, redeem, reversal, returnedPoints);
	}

	@Test
	void P1_A2_balance_sums_beyond_signed_long_range() {
		var firstOrder = createOrder();
		var secondOrder = createOrderForCustomer(firstOrder.customerId());
		var otherOrder = createOrder();
		ledger.insertEntry(entry(firstOrder, LedgerEntryType.EARN, Long.MAX_VALUE, 0));
		ledger.insertEntry(entry(secondOrder, LedgerEntryType.EARN, 2, 1));
		ledger.insertEntry(entry(secondOrder, LedgerEntryType.REVERSAL, -1, 2));
		ledger.insertEntry(entry(otherOrder, LedgerEntryType.EARN, 5, 0));
		assertThat(ledger.selectBalance(firstOrder.customerId())).isEqualTo(new BigInteger("9223372036854775808"));
		assertThat(ledger.selectBalance(otherOrder.customerId())).isEqualTo(BigInteger.valueOf(5));
	}

	@Test
	void P1_A3_duplicate_event_and_second_earn_are_rejected_by_database() {
		var order = createOrder();
		var otherOrder = createOrder();
		var paid = new CommerceEventVO(UUID.randomUUID(), order.orderId(), CommerceEventType.ORDER_PAID, TEST_TIME, null);

		assertThat(events.insertEvent(paid)).isEqualTo(1);
		assertThat(events.findEvent(paid.eventId())).isEqualTo(paid);
		assertThat(events.findEventByOrderAndType(order.orderId(), CommerceEventType.ORDER_PAID)).isEqualTo(paid);
		assertThatThrownBy(() -> events.insertEvent(new CommerceEventVO(
				paid.eventId(), otherOrder.orderId(), paid.type(), TEST_TIME, null)))
				.isInstanceOf(DuplicateKeyException.class);
		assertThatThrownBy(() -> events.insertEvent(new CommerceEventVO(
				UUID.randomUUID(), order.orderId(), paid.type(), TEST_TIME, null)))
				.isInstanceOf(DuplicateKeyException.class);

		var zeroEarn = entry(order, LedgerEntryType.EARN, 0, 0);
		assertThat(ledger.findEarnByOrder(order.orderId())).isNull();
		assertThat(ledger.insertEntry(zeroEarn)).isEqualTo(1);
		assertThat(ledger.findEarnByOrder(order.orderId())).isEqualTo(zeroEarn);
		assertThatThrownBy(() -> ledger.insertEntry(entry(order, LedgerEntryType.EARN, 10, 1)))
				.isInstanceOf(DuplicateKeyException.class);
		assertThat(ledger.selectEntries(order.customerId())).containsExactly(zeroEarn);
	}

	@Test
	void P1_A4_terminal_transition_requires_paid_state_and_can_only_happen_once() {
		var order = createOrder();
		assertThat(orders.insertOrder(new OrderVO(UUID.randomUUID(), order.customerId(), OrderState.PAID,
				40_000, 0, 0, null, null))).isZero();
		assertThat(orders.lockOrder(order.orderId())).isEqualTo(1);
		assertThat(orders.lockOrder(UUID.randomUUID())).isZero();
		assertThat(customers.lockCustomer(order.customerId())).isEqualTo(1);
		assertThat(customers.lockCustomer(UUID.randomUUID())).isZero();
		assertThat(orders.findOrder(order.orderId())).isEqualTo(order);
		assertThat(order.paidAmount()).isEqualTo(40_000);
		assertThat(orders.markTerminal(order.orderId(), OrderState.REFUNDED, 300, 39_700)).isZero();
		assertThat(orders.markPaid(order.orderId())).isEqualTo(1);
		assertThat(orders.markPaid(order.orderId())).isZero();
		assertThat(orders.markTerminal(order.orderId(), OrderState.CREATED, 300, 39_700)).isZero();
		assertThatThrownBy(() -> orders.markTerminal(order.orderId(), OrderState.REFUNDED, 300, 40_000))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(orders.markTerminal(order.orderId(), OrderState.REFUNDED, 300, 39_700)).isEqualTo(1);
		assertThat(orders.markTerminal(order.orderId(), OrderState.CANCELLED, 0, 40_000)).isZero();
		assertThat(orders.markPaid(order.orderId())).isZero();

		assertThat(orders.findOrder(order.orderId())).isEqualTo(new OrderVO(order.orderId(), order.customerId(),
				OrderState.REFUNDED, 40_000, 0, 0, 300L, 39_700L));
		var refund = new CommerceEventVO(UUID.randomUUID(), order.orderId(), CommerceEventType.ORDER_REFUNDED,
				TEST_TIME, "Full refund requested");
		assertThat(events.insertEvent(refund)).isEqualTo(1);
		assertThat(events.findEventByOrderAndType(order.orderId(), CommerceEventType.ORDER_REFUNDED)).isEqualTo(refund);
	}

	@Test
	void P1_A5_subject_lookup_matches_only_the_registered_customer() {
		var customerId = UUID.randomUUID();
		var customer = new CustomerVO(customerId, "fixture-" + customerId);
		var customerWithPaddedSubject = new CustomerVO(UUID.randomUUID(), customer.authSubject() + " ");
		assertThat(customers.insertCustomer(customer)).isEqualTo(1);
		assertThat(customers.findByAuthSubject(customer.authSubject())).isEqualTo(customer);
		assertThat(customers.findByAuthSubject(customer.authSubject().toUpperCase(Locale.ROOT))).isNull();
		assertThat(customers.findByAuthSubject(customerWithPaddedSubject.authSubject())).isNull();
		assertThat(customers.insertCustomer(customerWithPaddedSubject)).isEqualTo(1);
		assertThat(customers.findByAuthSubject(customerWithPaddedSubject.authSubject())).isEqualTo(customerWithPaddedSubject);
		assertThat(customers.findByAuthSubject(customer.authSubject())).isEqualTo(customer);
	}

	@Test
	void P1_A5_subject_insertion_rejects_overlength_without_occupying_the_shorter_subject() {
		String maxLengthSubject = "x".repeat(1023) + " ";
		assertThatThrownBy(() -> customers.insertCustomer(new CustomerVO(UUID.randomUUID(), maxLengthSubject + " ")))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> customers.insertCustomer(new CustomerVO(UUID.randomUUID(), maxLengthSubject + " ".repeat(100))))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(customers.findByAuthSubject(maxLengthSubject)).isNull();
		var customer = new CustomerVO(UUID.randomUUID(), maxLengthSubject);
		assertThat(customers.insertCustomer(customer)).isEqualTo(1);
		assertThat(customers.findByAuthSubject(maxLengthSubject)).isEqualTo(customer);
		assertThat(customers.findByAuthSubject(maxLengthSubject + " ")).isNull();
	}

	private OrderVO createOrder() {
		var customerId = UUID.randomUUID();
		customers.insertCustomer(new CustomerVO(customerId, "fixture-" + customerId));
		return createOrderForCustomer(customerId);
	}

	private OrderVO createOrderForCustomer(UUID customerId) {
		var order = new OrderVO(UUID.randomUUID(), customerId, OrderState.CREATED, 40_000, 0, 0, null, null);
		orders.insertOrder(order);
		return order;
	}

	private static LoyaltyLedgerEntryVO entry(OrderVO order, LedgerEntryType type, long points, long seconds) {
		return new LoyaltyLedgerEntryVO(UUID.randomUUID(), order.customerId(), order.orderId(), type, points,
				"test fixture", TEST_TIME.plusSeconds(seconds));
	}
}
