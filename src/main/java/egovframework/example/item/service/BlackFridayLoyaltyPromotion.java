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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

/**
 * Calculates unrounded Black Friday loyalty points for items the caller has deemed eligible.
 * This policy does not determine eligibility or membership tier, and does not award points.
 * A future award caller must use its existing rounding rule when totaling item points.
 * This sample contains neither that rule nor an award path.
 *
 * @author Factory
 * @since 1.0
 * @version 1.0
 */
public final class BlackFridayLoyaltyPromotion {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final Instant START_INCLUSIVE = LocalDate.of(2026, 11, 27).atStartOfDay(SEOUL).toInstant();
	private static final Instant END_EXCLUSIVE = LocalDate.of(2026, 12, 8).atStartOfDay(SEOUL).toInstant();

	private BlackFridayLoyaltyPromotion() {
	}

	/**
	 * Caller-supplied loyalty tier for the order.
	 */
	public enum Tier {
		PLATINUM(new BigDecimal("1.5")),
		GOLD(new BigDecimal("1.3")),
		SILVER(new BigDecimal("1.2")),
		OTHER(BigDecimal.ONE);

		private final BigDecimal multiplier;

		Tier(BigDecimal multiplier) {
			this.multiplier = multiplier;
		}
	}

	/**
	 * Applies the tier multiplier from November 27, 2026 at midnight (inclusive) to
	 * December 8, 2026 at midnight (exclusive), Seoul time. Outside that window,
	 * base points are unchanged.
	 *
	 * @param placedAt the instant the order was placed
	 * @param tier the caller-supplied loyalty tier
	 * @param eligibleItemBasePoints base points for each eligible item
	 * @return an unmodifiable list of exact, unrounded item points in input order
	 * @throws NullPointerException if an argument or list element is null
	 */
	public static List<BigDecimal> unroundedItemPoints(Instant placedAt, Tier tier,
			List<BigDecimal> eligibleItemBasePoints) {
		Objects.requireNonNull(placedAt, "placedAt");
		Objects.requireNonNull(tier, "tier");
		BigDecimal multiplier = !placedAt.isBefore(START_INCLUSIVE) && placedAt.isBefore(END_EXCLUSIVE)
				? tier.multiplier : BigDecimal.ONE;
		return eligibleItemBasePoints.stream().map(points -> points.multiply(multiplier)).toList();
	}
}
