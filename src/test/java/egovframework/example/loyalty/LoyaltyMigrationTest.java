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
package egovframework.example.loyalty;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * Exercises the reversible loyalty migration on a separate embedded database.
 *
 * @author Factory
 * @since 2026.11.30
 * @version 1.0
 */
class LoyaltyMigrationTest {

	@Test
	void P1_A6_migration_runs_forward_and_backward() {
		var dataSource = new EmbeddedDatabaseBuilder().generateUniqueName(true)
				.setType(EmbeddedDatabaseType.HSQL)
				.addScripts("db/sampledb.sql", "db/itemdb.sql")
				.build();
		try {
			var jdbc = new JdbcTemplate(dataSource);
			var up = new ResourceDatabasePopulator(new ClassPathResource("db/loyalty-up.sql"));
			var down = new ResourceDatabasePopulator(new ClassPathResource("db/loyalty-down.sql"));
			var originalItems = jdbc.queryForList("SELECT * FROM ITEM ORDER BY ITEM_ID");
			var originalSamples = jdbc.queryForList("SELECT * FROM SAMPLE ORDER BY ID");
			var originalIds = jdbc.queryForList("SELECT * FROM IDS ORDER BY TABLE_NAME");
			var customerId = UUID.randomUUID();
			var otherCustomerId = UUID.randomUUID();
			var orderId = UUID.randomUUID();
			var eventId = UUID.randomUUID();

			up.execute(dataSource);
			assertTables(jdbc, 4);
			addCustomer(jdbc, customerId, "fixture-a");
			addCustomer(jdbc, otherCustomerId, "fixture-b");
			assertThatThrownBy(() -> addCustomer(jdbc, UUID.randomUUID(), "fixture-a"))
					.isInstanceOf(DuplicateKeyException.class);
			addOrder(jdbc, orderId, customerId);
			assertThatThrownBy(() -> addOrder(jdbc, UUID.randomUUID(), UUID.randomUUID()))
					.isInstanceOf(DataIntegrityViolationException.class);
			jdbc.update("""
					INSERT INTO COMMERCE_EVENTS (EVENT_ID, ORDER_ID, EVENT_TYPE, OCCURRED_AT)
					VALUES (?, ?, 'ORDER_PAID', CURRENT_TIMESTAMP)
					""", eventId, orderId);
			addEntry(jdbc, customerId, orderId, "EARN", 0);
			addEntry(jdbc, customerId, orderId, "REVERSAL", 8);
			addEntry(jdbc, customerId, orderId, "REVERSAL", -8);
			assertThatThrownBy(() -> addEntry(jdbc, customerId, orderId, "EARN", 1))
					.isInstanceOf(DuplicateKeyException.class);
			assertThatThrownBy(() -> addEntry(jdbc, otherCustomerId, orderId, "REVERSAL", 1))
					.isInstanceOf(DataIntegrityViolationException.class);
			assertThatThrownBy(() -> jdbc.update("UPDATE LOYALTY_LEDGER SET POINTS = 1"))
					.isInstanceOf(DataAccessException.class).hasStackTraceContaining("Loyalty ledger is append-only");
			assertThatThrownBy(() -> jdbc.update("DELETE FROM LOYALTY_LEDGER"))
					.isInstanceOf(DataAccessException.class).hasStackTraceContaining("Loyalty ledger is append-only");
			assertThat(jdbc.queryForList("SELECT POINTS FROM LOYALTY_LEDGER", Long.class))
					.containsExactlyInAnyOrder(0L, 8L, -8L);

			down.execute(dataSource);
			assertTables(jdbc, 0);

			up.execute(dataSource);
			assertTables(jdbc, 4);
			assertThat(jdbc.queryForList("SELECT * FROM ITEM ORDER BY ITEM_ID")).isEqualTo(originalItems);
			assertThat(jdbc.queryForList("SELECT * FROM SAMPLE ORDER BY ID")).isEqualTo(originalSamples);
			assertThat(jdbc.queryForList("SELECT * FROM IDS ORDER BY TABLE_NAME")).isEqualTo(originalIds);
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM LOYALTY_LEDGER", Integer.class)).isZero();
			addCustomer(jdbc, customerId, "fixture-a");
			addOrder(jdbc, orderId, customerId);
			addEntry(jdbc, customerId, orderId, "EARN", 2);
			assertThat(jdbc.queryForObject("SELECT POINTS FROM LOYALTY_LEDGER", Long.class)).isEqualTo(2);
		} finally {
			dataSource.shutdown();
		}
	}

	@Test
	void P1_A6_migration_rejects_padded_enum_values() {
		var dataSource = new EmbeddedDatabaseBuilder().generateUniqueName(true)
				.setType(EmbeddedDatabaseType.HSQL).addScript("db/loyalty-up.sql").build();
		try {
			var jdbc = new JdbcTemplate(dataSource);
			var customerId = UUID.randomUUID();
			var orderId = UUID.randomUUID();
			addCustomer(jdbc, customerId, "enum-fixture");
			addOrder(jdbc, orderId, customerId);
			assertAll(
					() -> assertThatThrownBy(() -> jdbc.update("UPDATE ORDERS SET STATE = 'PAID ' WHERE ORDER_ID = ?", orderId))
							.isInstanceOf(DataIntegrityViolationException.class),
					() -> assertThatThrownBy(() -> jdbc.update("""
							INSERT INTO COMMERCE_EVENTS (EVENT_ID, ORDER_ID, EVENT_TYPE, OCCURRED_AT)
							VALUES (?, ?, 'ORDER_PAID ', CURRENT_TIMESTAMP)
							""", UUID.randomUUID(), orderId)).isInstanceOf(DataIntegrityViolationException.class),
					() -> assertThatThrownBy(() -> addEntry(jdbc, customerId, orderId, "EARN ", 1))
							.isInstanceOf(DataIntegrityViolationException.class),
					() -> assertThatThrownBy(() -> addEntry(jdbc, customerId, orderId, "REVERSAL ", 1))
							.isInstanceOf(DataIntegrityViolationException.class));
		} finally {
			dataSource.shutdown();
		}
	}

	private static void assertTables(JdbcTemplate jdbc, int expected) {
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = 'PUBLIC'
				AND TABLE_NAME IN ('CUSTOMERS', 'ORDERS', 'COMMERCE_EVENTS', 'LOYALTY_LEDGER')
				""", Integer.class)).isEqualTo(expected);
	}

	private static void addCustomer(JdbcTemplate jdbc, UUID id, String authSubject) {
		jdbc.update("INSERT INTO CUSTOMERS (CUSTOMER_ID, AUTH_SUBJECT) VALUES (?, ?)", id, authSubject);
	}

	private static void addOrder(JdbcTemplate jdbc, UUID id, UUID customerId) {
		jdbc.update("""
				INSERT INTO ORDERS (ORDER_ID, CUSTOMER_ID, STATE, ITEM_AMOUNT, SHIPPING_FEE, POINTS_REDEEMED)
				VALUES (?, ?, 'CREATED', 250, 5, 0)
				""", id, customerId);
	}

	private static void addEntry(JdbcTemplate jdbc, UUID customerId, UUID orderId, String type, long points) {
		jdbc.update("""
				INSERT INTO LOYALTY_LEDGER (ENTRY_ID, CUSTOMER_ID, ORDER_ID, ENTRY_TYPE, POINTS, REASON, OCCURRED_AT)
				VALUES (?, ?, ?, ?, ?, 'test fixture', CURRENT_TIMESTAMP)
				""", UUID.randomUUID(), customerId, orderId, type, points);
	}
}
