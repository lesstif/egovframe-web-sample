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
import java.util.UUID;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * Maps Java UUIDs to the native HSQLDB UUID type.
 *
 * @author Factory
 * @since 2026.11.30
 * @version 1.0
 */
public class HsqlUuidTypeHandler extends BaseTypeHandler<UUID> {

	@Override
	public void setNonNullParameter(PreparedStatement ps, int index, UUID value, JdbcType jdbcType)
			throws SQLException {
		ps.setObject(index, value);
	}

	@Override
	public UUID getNullableResult(ResultSet rs, String column) throws SQLException {
		return rs.getObject(column, UUID.class);
	}

	@Override
	public UUID getNullableResult(ResultSet rs, int index) throws SQLException {
		return rs.getObject(index, UUID.class);
	}

	@Override
	public UUID getNullableResult(CallableStatement cs, int index) throws SQLException {
		return cs.getObject(index, UUID.class);
	}
}
