/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.flink.cdc.connectors.jdbc.postgres.converter;

import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypeRoot;
import org.apache.flink.cdc.connectors.jdbc.internal.converter.DefaultJdbcRowConverter;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/** Uses JDBC OffsetDateTime binding for PostgreSQL TIMESTAMP WITH TIME ZONE columns. */
public final class PostgreSqlRowConverter extends DefaultJdbcRowConverter {

    @Override
    protected void setJdbcParameter(
            PreparedStatement statement, int index, Object value, DataType dataType)
            throws SQLException {
        if (value != null && dataType != null && isTimestampWithTimeZone(dataType.getTypeRoot())) {
            if (value instanceof Instant) {
                statement.setObject(index, ((Instant) value).atOffset(ZoneOffset.UTC));
                return;
            }
            if (value instanceof ZonedDateTime) {
                statement.setObject(index, ((ZonedDateTime) value).toOffsetDateTime());
                return;
            }
            if (value instanceof OffsetDateTime) {
                statement.setObject(index, value);
                return;
            }
            if (value instanceof Timestamp) {
                statement.setObject(index, ((Timestamp) value).toInstant().atOffset(ZoneOffset.UTC));
                return;
            }
        }
        super.setJdbcParameter(statement, index, value, dataType);
    }

    private static boolean isTimestampWithTimeZone(DataTypeRoot root) {
        return root == DataTypeRoot.TIMESTAMP_WITH_LOCAL_TIME_ZONE
                || root == DataTypeRoot.TIMESTAMP_WITH_TIME_ZONE;
    }
}
