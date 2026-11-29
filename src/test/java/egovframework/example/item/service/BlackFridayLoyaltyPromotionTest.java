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
package egovframework.example.item.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import egovframework.example.item.service.BlackFridayLoyaltyPromotion.Tier;

/**
 * Unit tests for the Black Friday item-points calculation.
 *
 * @author Factory
 * @since 1.0
 * @version 1.0
 */
class BlackFridayLoyaltyPromotionTest {

	private static final Instant DURING_EVENT = Instant.parse("2026-12-01T00:00:00Z");
	private static final List<BigDecimal> HUNDRED_BASE_POINTS = List.of(new BigDecimal("100"));

	@Test
	void leavesPointsUnchangedJustBeforeNovember27MidnightInKorea() {
		assertHundredBasePoints(Instant.parse("2026-11-26T14:59:59.999999999Z"), Tier.PLATINUM, "100");
	}

	@Test
	void boostsPointsAtNovember27MidnightInKorea() {
		assertHundredBasePoints(Instant.parse("2026-11-26T15:00:00Z"), Tier.PLATINUM, "150");
	}

	@Test
	void boostsPointsJustBeforeDecember8MidnightInKorea() {
		assertHundredBasePoints(Instant.parse("2026-12-07T14:59:59.999999999Z"), Tier.PLATINUM, "150");
	}

	@Test
	void leavesPointsUnchangedAtDecember8MidnightInKorea() {
		assertHundredBasePoints(Instant.parse("2026-12-07T15:00:00Z"), Tier.PLATINUM, "100");
	}

	@Test
	void appliesEachTierRateDuringTheEvent() {
		assertAll(
				() -> assertHundredBasePoints(DURING_EVENT, Tier.PLATINUM, "150"),
				() -> assertHundredBasePoints(DURING_EVENT, Tier.GOLD, "130"),
				() -> assertHundredBasePoints(DURING_EVENT, Tier.SILVER, "120"),
				() -> assertHundredBasePoints(DURING_EVENT, Tier.OTHER, "100"));
	}

	@Test
	void preservesItemOrderAndZeroAndAllowsAnExactWholeNumberSum() {
		List<BigDecimal> basePoints = List.of(new BigDecimal("100"), BigDecimal.ZERO, new BigDecimal("50"));

		List<BigDecimal> itemPoints = BlackFridayLoyaltyPromotion.unroundedItemPoints(
				DURING_EVENT, Tier.GOLD, basePoints);

		assertThat(itemPoints).usingElementComparator(BigDecimal::compareTo)
				.containsExactly(new BigDecimal("130"), BigDecimal.ZERO, new BigDecimal("65"));
		assertThat(itemPoints.stream().reduce(BigDecimal.ZERO, BigDecimal::add))
				.isEqualByComparingTo(new BigDecimal("195"));
	}

	@Test
	void preservesExactFractionalItemPointsWithoutChoosingAnAwardRoundingRule() {
		List<BigDecimal> basePoints = List.of(BigDecimal.ONE, new BigDecimal("2.45"));

		List<BigDecimal> itemPoints = BlackFridayLoyaltyPromotion.unroundedItemPoints(
				DURING_EVENT, Tier.GOLD, basePoints);

		assertThat(itemPoints).usingElementComparator(BigDecimal::compareTo)
				.containsExactly(new BigDecimal("1.3"), new BigDecimal("3.185"));
	}

	private static void assertHundredBasePoints(Instant placedAt, Tier tier, String expectedPoints) {
		assertThat(BlackFridayLoyaltyPromotion.unroundedItemPoints(placedAt, tier, HUNDRED_BASE_POINTS))
				.as("%s at %s", tier, placedAt)
				.usingElementComparator(BigDecimal::compareTo)
				.containsExactly(new BigDecimal(expectedPoints));
	}
}
