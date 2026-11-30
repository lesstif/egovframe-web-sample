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
package egovframework.example.loyalty.service.impl;

import java.util.UUID;

import org.apache.ibatis.annotations.Param;
import org.egovframe.rte.psl.dataaccess.mapper.EgovMapper;

import egovframework.example.loyalty.service.OrderState;
import egovframework.example.loyalty.service.OrderVO;

/**
 * Order lookup, transaction lock, and guarded state transitions.
 *
 * @author Factory
 * @since 2026.11.30
 * @version 1.0
 */
@EgovMapper("orderMapper")
public interface OrderMapper {

	int insertOrder(OrderVO order);

	OrderVO findOrder(@Param("orderId") UUID orderId);

	/** Acquires a database write lock in the caller's transaction. */
	int lockOrder(@Param("orderId") UUID orderId);

	int markPaid(@Param("orderId") UUID orderId);

	int markTerminal(@Param("orderId") UUID orderId, @Param("state") OrderState state,
			@Param("pointsShortfall") long pointsShortfall, @Param("refundAmount") long refundAmount);
}
