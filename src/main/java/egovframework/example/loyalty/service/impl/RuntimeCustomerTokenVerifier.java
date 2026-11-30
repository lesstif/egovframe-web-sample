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

import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Fallback;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import egovframework.example.loyalty.service.CustomerTokenVerifier;

/**
 * Verifies locally configured HS256 bearer tokens without any default credentials.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
@Service("runtimeCustomerTokenVerifier")
@Fallback
public class RuntimeCustomerTokenVerifier implements CustomerTokenVerifier {

	private final MACVerifier signatureVerifier;
	private final String issuer;
	private final String audience;
	private final Clock clock;

	@Autowired
	public RuntimeCustomerTokenVerifier(Environment environment) {
		this(environment, Clock.systemUTC());
	}

	RuntimeCustomerTokenVerifier(Environment environment, Clock clock) {
		this.issuer = environment.getProperty("LOYALTY_JWT_ISSUER", "");
		this.audience = environment.getProperty("LOYALTY_JWT_AUDIENCE", "");
		this.clock = clock;
		this.signatureVerifier = issuer.isBlank() || audience.isBlank() ? null
				: signatureVerifier(environment.getProperty("LOYALTY_JWT_HS256_KEY", ""));
	}

	@Override
	public Optional<String> verify(String bearerToken) {
		if (signatureVerifier == null || bearerToken.length() > 8_192) {
			return Optional.empty();
		}
		try {
			SignedJWT jwt = SignedJWT.parse(bearerToken);
			if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(signatureVerifier)) {
				return Optional.empty();
			}
			JWTClaimsSet claims = jwt.getJWTClaimsSet();
			Instant now = clock.instant();
			Date expires = claims.getExpirationTime();
			Date notBefore = claims.getNotBeforeTime();
			if (!issuer.equals(claims.getIssuer()) || !claims.getAudience().contains(audience)
					|| expires == null || !now.isBefore(expires.toInstant())
					|| (notBefore != null && now.isBefore(notBefore.toInstant()))) {
				return Optional.empty();
			}
			return Optional.ofNullable(claims.getSubject()).filter(subject -> !subject.isBlank());
		} catch (ParseException | JOSEException | IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	private static MACVerifier signatureVerifier(String encodedKey) {
		try {
			byte[] key = Base64.getDecoder().decode(encodedKey);
			return key.length >= 32 ? new MACVerifier(key) : null;
		} catch (IllegalArgumentException | JOSEException e) {
			return null;
		}
	}
}
