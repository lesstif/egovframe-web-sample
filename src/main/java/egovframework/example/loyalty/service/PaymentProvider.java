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

import java.util.UUID;

/**
 * Payment boundary. This sample does not ship a payment provider.
 * Implementations must apply each operation at most once per {@code (operation, orderId)}
 * and treat a retry of the same amount as the original operation. They must reject a
 * different amount for an already applied operation without another payment effect.
 * Charge and refund are separate operations; cancellation uses the same refund operation.
 *
 * <p>The payment call is not atomic with the order database. A provider call can succeed
 * before that transaction rolls back, so its idempotency record must survive the order
 * transaction and its retry. Idempotency prevents duplicate payment effects but does not
 * reconcile a successful provider operation when the order never commits.</p>
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
public interface PaymentProvider {

	void charge(UUID orderId, long amount);

	void refund(UUID orderId, long amount);
}
