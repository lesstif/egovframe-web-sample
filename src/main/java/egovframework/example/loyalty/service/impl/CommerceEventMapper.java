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

import egovframework.example.loyalty.service.CommerceEventType;
import egovframework.example.loyalty.service.CommerceEventVO;

/**
 * Stores and looks up receipts for internal commerce events.
 *
 * @author Factory
 * @since 2026.11.30
 * @version 1.0
 */
@EgovMapper("commerceEventMapper")
public interface CommerceEventMapper {

	int insertEvent(CommerceEventVO event);

	CommerceEventVO findEvent(@Param("eventId") UUID eventId);

	CommerceEventVO findEventByOrderAndType(@Param("orderId") UUID orderId, @Param("type") CommerceEventType type);
}
