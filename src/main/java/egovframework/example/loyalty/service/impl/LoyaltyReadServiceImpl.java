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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.egovframe.rte.fdl.cmmn.EgovAbstractServiceImpl;
import org.springframework.stereotype.Service;

import egovframework.example.loyalty.service.CustomerVO;
import egovframework.example.loyalty.service.LoyaltyLedgerEntryVO;
import egovframework.example.loyalty.service.LoyaltyReadService;
import jakarta.annotation.Resource;

/**
 * Looks up the current customer's ledger using the verified token subject.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
@Service("loyaltyReadService")
public class LoyaltyReadServiceImpl extends EgovAbstractServiceImpl implements LoyaltyReadService {

	@Resource(name = "customerMapper")
	private CustomerMapper customers;
	@Resource(name = "loyaltyLedgerMapper")
	private LoyaltyLedgerMapper entries;

	@Override
	public Optional<BigInteger> balance(String verifiedSubject) {
		return customerId(verifiedSubject).map(entries::selectBalance);
	}

	@Override
	public Optional<List<LoyaltyLedgerEntryVO>> ledger(String verifiedSubject) {
		return customerId(verifiedSubject).map(entries::selectEntries);
	}

	private Optional<UUID> customerId(String verifiedSubject) {
		return Optional.ofNullable(customers.findByAuthSubject(verifiedSubject)).map(CustomerVO::customerId);
	}
}
