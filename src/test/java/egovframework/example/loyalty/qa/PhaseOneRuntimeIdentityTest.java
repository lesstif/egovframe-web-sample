/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package egovframework.example.loyalty.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import egovframework.example.loyalty.service.CustomerVO;
import egovframework.example.loyalty.service.impl.CustomerMapper;
import egovframework.test.EgovTestAbstractSpringMvc;

/**
 * Verifies the configured runtime bearer verifier is wired to the HTTP reads.
 *
 * @author Factory Droid
 * @since 2026-11-30
 * @version 1.0
 */
@ContextConfiguration(initializers = PhaseOneLoyaltyIntegrationTest.IsolatedDatabase.class)
@TestPropertySource(properties = {
		"LOYALTY_JWT_HS256_KEY=" + PhaseOneRuntimeIdentityTest.TEST_KEY,
		"LOYALTY_JWT_ISSUER=qa-issuer",
		"LOYALTY_JWT_AUDIENCE=qa-loyalty"
})
class PhaseOneRuntimeIdentityTest extends EgovTestAbstractSpringMvc {

	// Public test fixture, not a configured application credential.
	static final String TEST_KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
	private static final String BALANCE = "/loyalty/balance.do";

	@Autowired
	private CustomerMapper customers;

	@Test
	void P1_A5_runtime_verifier_requires_a_valid_signed_token_and_mapped_subject() throws Exception {
		String subject = "qa-runtime-subject";
		customers.insertCustomer(new CustomerVO(UUID.randomUUID(), subject));
		byte[] key = Base64.getDecoder().decode(TEST_KEY);
		String accepted = token(subject, key);
		String response = mockMvc.perform(get(BALANCE).header(HttpHeaders.AUTHORIZATION, "Bearer " + accepted))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(response).isEqualTo("{\"balance\":0}");

		String unmapped = token("qa-unmapped", key);
		mockMvc.perform(get(BALANCE).header(HttpHeaders.AUTHORIZATION, "Bearer " + unmapped))
				.andExpect(status().isForbidden());
	}

	private static String token(String subject, byte[] key) throws JOSEException {
		SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder()
				.subject(subject)
				.issuer("qa-issuer")
				.audience("qa-loyalty")
				.expirationTime(Date.from(Instant.now().plusSeconds(600)))
				.build());
		jwt.sign(new MACSigner(key));
		return jwt.serialize();
	}
}
