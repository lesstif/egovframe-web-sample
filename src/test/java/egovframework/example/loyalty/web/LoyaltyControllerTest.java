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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import egovframework.example.loyalty.service.CustomerTokenVerifier;
import egovframework.example.loyalty.service.LedgerEntryType;
import egovframework.example.loyalty.service.LoyaltyLedgerEntryVO;
import egovframework.example.loyalty.service.LoyaltyReadService;

/**
 * Focused checks for the customer identity boundary on loyalty reads.
 *
 * @author Factory Droid
 * @since 2026.11.30
 * @version 1.0
 */
class LoyaltyControllerTest {

	private static final UUID ORDER = UUID.fromString("9dc5a06c-4bf6-4a08-89d0-b5176634deae");

	private final MockMvc mvc = mvc(token -> switch (token) {
		case "verified-test-token" -> Optional.of("trusted-subject");
		case "large-balance-token" -> Optional.of("large-balance-subject");
		case "unmapped-token" -> Optional.of("unmapped-subject");
		default -> Optional.empty();
	});

	@Test
	void P1_A5_reads_only_the_customer_linked_to_the_verified_subject() throws Exception {
		mvc.perform(get("/loyalty/balance.do").header("Authorization", "Bearer verified-test-token"))
				.andExpect(status().isOk())
				.andExpect(result -> {
					assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
					assertThat(result.getResponse().getContentAsString()).isEqualTo("{\"balance\":459}");
				});

		mvc.perform(get("/loyalty/ledger.do").header("Authorization", "Bearer verified-test-token"))
				.andExpect(status().isOk())
				.andExpect(result -> assertThat(result.getResponse().getContentAsString())
						.isEqualTo("{\"entries\":[{\"orderId\":\"" + ORDER
						+ "\",\"type\":\"EARN\",\"points\":459,\"reason\":\"ORDER_PAID\","
						+ "\"occurredAt\":\"2026-11-30T06:00:00Z\"}]}"));
	}

	@Test
	void P1_A2_large_balance_is_an_exact_whole_json_number() throws Exception {
		mvc.perform(get("/loyalty/balance.do").header("Authorization", "Bearer large-balance-token"))
				.andExpect(status().isOk())
				.andExpect(result -> assertThat(result.getResponse().getContentAsString())
						.isEqualTo("{\"balance\":9223372036854775808}"));
	}

	@Test
	void P1_A5_rejects_explicit_customer_selectors_on_both_reads() throws Exception {
		for (String path : List.of("/loyalty/balance.do", "/loyalty/ledger.do")) {
			mvc.perform(get(path).header("Authorization", "Bearer verified-test-token")
					.param("customer_id", UUID.randomUUID().toString()))
					.andExpect(status().isForbidden());
			mvc.perform(get(path).header("Authorization", "Bearer verified-test-token")
					.contentType("application/json").content("{\"customerId\":\"other\"}"))
					.andExpect(status().isForbidden());
		}
	}

	@Test
	void P1_A5_missing_invalid_or_unconfigured_authentication_fails_closed() throws Exception {
		mvc.perform(get("/loyalty/balance.do"))
				.andExpect(status().isUnauthorized())
				.andExpect(result -> assertThat(result.getResponse().getHeader("WWW-Authenticate"))
						.isEqualTo("Bearer"));
		mvc.perform(get("/loyalty/balance.do").header("Authorization", "Bearer trusted-subject"))
				.andExpect(status().isUnauthorized());
		mvc.perform(get("/loyalty/balance.do").header("Authorization", "Bearer verified-test-token",
				"Bearer unmapped-token"))
				.andExpect(status().isUnauthorized());
		mvc.perform(get("/loyalty/ledger.do").header("Authorization", "Bearer unmapped-token"))
				.andExpect(status().isForbidden());
		mvc(null).perform(get("/loyalty/balance.do").header("Authorization", "Bearer verified-test-token"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void P1_A3_no_public_route_accepts_a_commerce_event() throws Exception {
		mvc.perform(post("/loyalty/events.do").header("Authorization", "Bearer verified-test-token")
				.contentType("application/json").content("{\"event_type\":\"order.paid\"}"))
				.andExpect(status().isNotFound());
		mvc.perform(post("/loyalty/balance.do").header("Authorization", "Bearer verified-test-token")
				.contentType("application/json").content("{\"event_type\":\"order.paid\"}"))
				.andExpect(status().isMethodNotAllowed());
	}

	private MockMvc mvc(CustomerTokenVerifier verifier) {
		DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
		if (verifier != null) {
			beans.registerSingleton("testVerifier", verifier);
		}
		return MockMvcBuilders.standaloneSetup(new LoyaltyController(new FixtureReads(),
				beans.getBeanProvider(CustomerTokenVerifier.class))).build();
	}

	private static class FixtureReads implements LoyaltyReadService {
		@Override
		public Optional<BigInteger> balance(String subject) {
			return switch (subject) {
				case "trusted-subject" -> Optional.of(BigInteger.valueOf(459));
				case "large-balance-subject" -> Optional.of(new BigInteger("9223372036854775808"));
				default -> Optional.empty();
			};
		}

		@Override
		public Optional<List<LoyaltyLedgerEntryVO>> ledger(String subject) {
			return "trusted-subject".equals(subject)
					? Optional.of(List.of(new LoyaltyLedgerEntryVO(UUID.randomUUID(), UUID.randomUUID(),
							ORDER, LedgerEntryType.EARN, 459, "ORDER_PAID", Instant.parse("2026-11-30T06:00:00Z"))))
					: Optional.empty();
		}
	}
}
