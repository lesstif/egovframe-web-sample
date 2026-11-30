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

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * Tests the configured runtime verifier without deploying an identity provider.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
class RuntimeCustomerTokenVerifierTest {

	private static final Instant NOW = Instant.parse("2026-11-30T06:00:00Z");
	private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private final byte[] secret = randomKey();
	private final RuntimeCustomerTokenVerifier verifier = new RuntimeCustomerTokenVerifier(
			new MockEnvironment().withProperty("LOYALTY_JWT_HS256_KEY", Base64.getEncoder().encodeToString(secret))
					.withProperty("LOYALTY_JWT_ISSUER", "issuer.example")
					.withProperty("LOYALTY_JWT_AUDIENCE", "loyalty.example"),
			CLOCK);

	@Test
	void P1_A5_configured_runtime_verifier_returns_only_a_verified_subject() throws Exception {
		assertThat(verifier.verify(token(secret, claims()))).contains("trusted-subject");
		assertThat(verifier.verify(token(randomKey(), claims()))).isEmpty();
		assertThat(verifier.verify("trusted-subject")).isEmpty();
	}

	@Test
	void P1_A5_configured_runtime_verifier_requires_expected_identity_scope_and_live_claims() throws Exception {
		assertThat(verifier.verify(token(secret, claims().issuer("another-issuer")))).isEmpty();
		assertThat(verifier.verify(token(secret, claims().audience("another-audience")))).isEmpty();
		assertThat(verifier.verify(token(secret, claims().expirationTime(Date.from(NOW))))).isEmpty();
		assertThat(verifier.verify(token(secret, claims().notBeforeTime(Date.from(NOW.plusSeconds(1)))))).isEmpty();
		assertThat(verifier.verify(token(secret, claims().expirationTime(null)))).isEmpty();
		assertThat(verifier.verify(token(secret, claims().subject(null)))).isEmpty();
	}

	@Test
	void P1_A5_unconfigured_runtime_verifier_does_not_accept_a_token() throws Exception {
		var unconfigured = new RuntimeCustomerTokenVerifier(new MockEnvironment(), CLOCK);
		assertThat(unconfigured.verify(token(secret, claims()))).isEmpty();
	}

	private JWTClaimsSet.Builder claims() {
		return new JWTClaimsSet.Builder().issuer("issuer.example").audience("loyalty.example")
				.subject("trusted-subject").expirationTime(Date.from(NOW.plusSeconds(60)));
	}

	private static byte[] randomKey() {
		byte[] key = new byte[32];
		new SecureRandom().nextBytes(key);
		return key;
	}

	private static String token(byte[] key, JWTClaimsSet.Builder claims) throws Exception {
		SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims.build());
		jwt.sign(new MACSigner(key));
		return jwt.serialize();
	}
}
