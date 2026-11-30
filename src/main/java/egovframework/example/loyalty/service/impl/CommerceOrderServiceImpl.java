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

import java.math.BigInteger;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.egovframe.rte.fdl.cmmn.EgovAbstractServiceImpl;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import egovframework.example.loyalty.service.CommerceEvent;
import egovframework.example.loyalty.service.CommerceEventType;
import egovframework.example.loyalty.service.CommerceEventVO;
import egovframework.example.loyalty.service.CommerceOrderService;
import egovframework.example.loyalty.service.LedgerEntryType;
import egovframework.example.loyalty.service.LoyaltyLedgerEntryVO;
import egovframework.example.loyalty.service.OrderState;
import egovframework.example.loyalty.service.OrderVO;
import egovframework.example.loyalty.service.PaymentProvider;
import jakarta.annotation.Resource;

/**
 * Advances server orders and applies their loyalty events in the same database transaction.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
@Service("commerceOrderService")
public class CommerceOrderServiceImpl extends EgovAbstractServiceImpl implements CommerceOrderService {

	@Resource(name = "orderMapper")
	private OrderMapper orders;
	@Resource(name = "customerMapper")
	private CustomerMapper customers;
	@Resource(name = "commerceEventMapper")
	private CommerceEventMapper events;
	@Resource(name = "loyaltyLedgerMapper")
	private LoyaltyLedgerMapper ledger;

	private final ObjectProvider<PaymentProvider> payments;

	public CommerceOrderServiceImpl(ObjectProvider<PaymentProvider> payments) {
		this.payments = payments;
	}

	@Override
	public CommerceEvent recordPayment(UUID orderId) {
		OrderVO order = lockOrder(orderId);
		if (order.state() != OrderState.CREATED) {
			return recordedEvent(order, CommerceEventType.ORDER_PAID);
		}

		lockCustomer(order);
		long charged = Math.addExact(order.paidAmount(), order.shippingFee());
		paymentProvider().charge(orderId, charged);

		CommerceEventVO event = new CommerceEventVO(UUID.randomUUID(), orderId, CommerceEventType.ORDER_PAID,
				Instant.now(), null);
		requireWrite(orders.markPaid(orderId));
		requireWrite(events.insertEvent(event));
		CommerceEvent paid = snapshot(event, order);
		// A zero award is still a processed paid event.
		append(order, LedgerEntryType.EARN, paid.paidAmount() / 100, paid.type().name(), paid.occurredAt());
		return paid;
	}

	@Override
	public CommerceEvent cancel(UUID orderId, String reason) {
		return terminate(orderId, reason, OrderState.CANCELLED, CommerceEventType.ORDER_CANCELLED);
	}

	@Override
	public CommerceEvent refund(UUID orderId, String reason) {
		return terminate(orderId, reason, OrderState.REFUNDED, CommerceEventType.ORDER_REFUNDED);
	}

	@Override
	public Optional<CommerceEvent> redeliver(UUID eventId) {
		CommerceEventVO event = events.findEvent(Objects.requireNonNull(eventId));
		if (event == null) {
			return Optional.empty();
		}
		// A registered event and its ledger effects commit together. Redelivery
		// returns the original outcome, never repeats the payment or ledger write.
		return Optional.of(snapshot(event, orders.findOrder(event.orderId())));
	}

	private CommerceEvent terminate(UUID orderId, String reason, OrderState target, CommerceEventType type) {
		OrderVO order = lockOrder(orderId);
		if (order.state() == target) {
			return recordedEvent(order, type);
		}
		if (order.state() == OrderState.CREATED) {
			throw new PaymentNotProcessedException();
		}
		if (order.state() != OrderState.PAID) {
			throw new IllegalStateException("The order already has a different terminal state.");
		}
		lockCustomer(order);
		LoyaltyLedgerEntryVO earn = ledger.findEarnByOrder(orderId);
		if (earn == null) {
			throw new PaymentNotProcessedException();
		}

		Objects.requireNonNull(reason, "A terminal event needs a reason.");
		PaymentProvider payment = paymentProvider();
		Instant occurredAt = Instant.now();
		long shortfall = reverseLoyalty(order, earn.points(), reason, occurredAt);
		long refund = Math.subtractExact(Math.addExact(order.paidAmount(), order.shippingFee()), shortfall);
		payment.refund(orderId, refund);

		CommerceEventVO event = new CommerceEventVO(UUID.randomUUID(), orderId, type, occurredAt, reason);
		requireWrite(orders.markTerminal(orderId, target, shortfall, refund));
		requireWrite(events.insertEvent(event));
		return snapshot(event, orders.findOrder(orderId));
	}

	private long reverseLoyalty(OrderVO order, long earned, String reason, Instant occurredAt) {
		if (order.pointsRedeemed() > 0) {
			append(order, LedgerEntryType.REVERSAL, order.pointsRedeemed(), "REDEEMED_POINTS_RETURNED", occurredAt);
		}

		BigInteger balance = ledger.selectBalance(order.customerId());
		if (balance.signum() < 0) {
			throw new IllegalStateException("The ledger balance is invalid.");
		}
		// A balance may exceed the range of one ledger entry. Cap before narrowing.
		long removed = balance.min(BigInteger.valueOf(earned)).longValueExact();
		append(order, LedgerEntryType.REVERSAL, -removed, reason, occurredAt);
		return earned - removed;
	}

	private OrderVO lockOrder(UUID orderId) {
		if (orders.lockOrder(Objects.requireNonNull(orderId)) != 1) {
			throw new IllegalArgumentException("The order does not exist.");
		}
		return orders.findOrder(orderId);
	}

	private void lockCustomer(OrderVO order) {
		requireWrite(customers.lockCustomer(order.customerId()));
	}

	private void append(OrderVO order, LedgerEntryType type, long points, String reason, Instant occurredAt) {
		requireWrite(ledger.insertEntry(new LoyaltyLedgerEntryVO(UUID.randomUUID(), order.customerId(), order.orderId(),
				type, points, reason, occurredAt)));
	}

	private CommerceEvent recordedEvent(OrderVO order, CommerceEventType type) {
		CommerceEventVO event = events.findEventByOrderAndType(order.orderId(), type);
		if (event == null) {
			throw new IllegalStateException("The order has no receipt for its recorded state.");
		}
		return snapshot(event, order);
	}

	private static CommerceEvent snapshot(CommerceEventVO event, OrderVO order) {
		boolean paid = event.type() == CommerceEventType.ORDER_PAID;
		return new CommerceEvent(event.eventId(), event.type(), event.occurredAt(), order.orderId(), order.customerId(),
				paid ? order.itemAmount() : null, paid ? order.shippingFee() : null,
				paid ? order.pointsRedeemed() : null, paid ? order.paidAmount() : null, event.reason(),
				paid ? null : order.pointsShortfall(), paid ? null : order.refundAmount());
	}

	private PaymentProvider paymentProvider() {
		PaymentProvider provider = payments.getIfUnique();
		if (provider == null) {
			throw new IllegalStateException("No sample payment provider is configured.");
		}
		return provider;
	}

	private static void requireWrite(int affectedRows) {
		if (affectedRows != 1) {
			throw new IllegalStateException("The order transaction did not update the expected row.");
		}
	}
}
