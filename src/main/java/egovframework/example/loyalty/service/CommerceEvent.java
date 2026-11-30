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
package egovframework.example.loyalty.service;

import java.time.Instant;
import java.util.UUID;

/**
 * Server-produced commerce event. Only the fields applicable to its type are populated.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
public record CommerceEvent(UUID eventId, CommerceEventType type, Instant occurredAt, UUID orderId, UUID customerId,
		Long itemAmount, Long shippingFee, Long pointsRedeemed, Long paidAmount,
		String reason, Long pointsShortfall, Long refundAmount) {

	public String eventType() {
		return switch (type) {
			case ORDER_PAID -> "order.paid";
			case ORDER_CANCELLED -> "order.cancelled";
			case ORDER_REFUNDED -> "order.refunded";
		};
	}

	public String currency() {
		return "KRW";
	}
}
