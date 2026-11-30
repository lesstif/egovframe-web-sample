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
package egovframework.example.loyalty.service.impl;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * Maps Instants to HSQLDB timestamps with a UTC offset.
 *
 * @author Factory
 * @since 2026.11.30
 * @version 1.0
 */
public class HsqlUtcInstantTypeHandler extends BaseTypeHandler<Instant> {

	@Override
	public void setNonNullParameter(PreparedStatement ps, int index, Instant value, JdbcType jdbcType)
			throws SQLException {
		ps.setObject(index, value.atOffset(ZoneOffset.UTC));
	}

	@Override
	public Instant getNullableResult(ResultSet rs, String column) throws SQLException {
		return toInstant(rs.getObject(column, OffsetDateTime.class));
	}

	@Override
	public Instant getNullableResult(ResultSet rs, int index) throws SQLException {
		return toInstant(rs.getObject(index, OffsetDateTime.class));
	}

	@Override
	public Instant getNullableResult(CallableStatement cs, int index) throws SQLException {
		return toInstant(cs.getObject(index, OffsetDateTime.class));
	}

	private static Instant toInstant(OffsetDateTime value) {
		return value == null ? null : value.toInstant();
	}
}
