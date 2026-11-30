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

import java.util.Optional;
import java.util.UUID;

/**
 * Internal commands for orders provisioned by the server. Not an HTTP boundary.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
public interface CommerceOrderService {

	CommerceEvent recordPayment(UUID orderId);

	CommerceEvent cancel(UUID orderId, String reason);

	CommerceEvent refund(UUID orderId, String reason);

	/**
	 * Redelivers the result of an already registered event. An unregistered event
	 * has no effect and may be retried after the originating transaction commits.
	 */
	Optional<CommerceEvent> redeliver(UUID eventId);

	/**
	 * The terminal command can be retried once the paid event has been processed.
	 *
	 * @author Factory Droid
	 * @since 2026.11.30
	 * @version 1.0
	 */
	class PaymentNotProcessedException extends IllegalStateException {
		private static final long serialVersionUID = 1L;

		public PaymentNotProcessedException() {
			super("The paid event has not been processed yet.");
		}
	}
}
