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

import java.math.BigInteger;
import java.util.List;
import java.util.Optional;

/**
 * Loyalty reads bound to a verified authentication subject.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
public interface LoyaltyReadService {

	Optional<BigInteger> balance(String verifiedSubject);

	Optional<List<LoyaltyLedgerEntryVO>> ledger(String verifiedSubject);
}
