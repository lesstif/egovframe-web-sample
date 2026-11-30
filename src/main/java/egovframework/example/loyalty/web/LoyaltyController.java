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
package egovframework.example.loyalty.web;

import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import egovframework.example.loyalty.service.CustomerTokenVerifier;
import egovframework.example.loyalty.service.LoyaltyLedgerEntryVO;
import egovframework.example.loyalty.service.LoyaltyReadService;
import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Read-only JSON endpoints for the loyalty account of the verified customer.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
@Controller
public class LoyaltyController {

	private static final Pattern BEARER = Pattern.compile("Bearer +([A-Za-z0-9._~+/-]+=*)", Pattern.CASE_INSENSITIVE);

	private final LoyaltyReadService reads;
	private final ObjectProvider<CustomerTokenVerifier> verifiers;

	public LoyaltyController(LoyaltyReadService reads, ObjectProvider<CustomerTokenVerifier> verifiers) {
		this.reads = reads;
		this.verifiers = verifiers;
	}

	@GetMapping(value = "/loyalty/balance.do", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<String> balance(HttpServletRequest request) {
		return read(request, subject -> reads.balance(subject)
				.map(balance -> Json.createObjectBuilder().add("balance", balance).build().toString()));
	}

	@GetMapping(value = "/loyalty/ledger.do", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<String> ledger(HttpServletRequest request) {
		return read(request, subject -> reads.ledger(subject).map(LoyaltyController::history));
	}

	private ResponseEntity<String> read(HttpServletRequest request, Function<String, Optional<String>> lookup) {
		Optional<String> subject = authenticatedSubject(request);
		if (subject.isEmpty()) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
					.header(HttpHeaders.CACHE_CONTROL, "no-store").build();
		}
		if (request.getContentLengthLong() > 0 || request.getHeader(HttpHeaders.TRANSFER_ENCODING) != null
				|| request.getParameterMap().keySet().stream().anyMatch(LoyaltyController::isCustomerSelector)) {
			return forbidden();
		}
		return lookup.apply(subject.get()).map(body -> ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.CACHE_CONTROL, "no-store").body(body)).orElseGet(LoyaltyController::forbidden);
	}

	private Optional<String> authenticatedSubject(HttpServletRequest request) {
		Enumeration<String> authorization = request.getHeaders(HttpHeaders.AUTHORIZATION);
		if (!authorization.hasMoreElements()) {
			return Optional.empty();
		}
		Matcher bearer = BEARER.matcher(authorization.nextElement());
		if (authorization.hasMoreElements() || !bearer.matches()) {
			return Optional.empty();
		}
		CustomerTokenVerifier verifier = verifiers.getIfUnique();
		return verifier == null ? Optional.empty() : verifier.verify(bearer.group(1));
	}

	private static boolean isCustomerSelector(String name) {
		String field = name.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
		return "customerid".equals(field) || "customer".equals(field) || "authsubject".equals(field);
	}

	private static ResponseEntity<String> forbidden() {
		return ResponseEntity.status(HttpStatus.FORBIDDEN).header(HttpHeaders.CACHE_CONTROL, "no-store").build();
	}

	private static String history(List<LoyaltyLedgerEntryVO> entries) {
		JsonArrayBuilder history = Json.createArrayBuilder();
		for (LoyaltyLedgerEntryVO entry : entries) {
			history.add(Json.createObjectBuilder().add("orderId", entry.orderId().toString())
					.add("type", entry.type().name()).add("points", entry.points()).add("reason", entry.reason())
					.add("occurredAt", entry.occurredAt().toString()));
		}
		return Json.createObjectBuilder().add("entries", history).build().toString();
	}
}
