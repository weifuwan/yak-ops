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

package org.apache.flink.cdc.connectors.jdbc.postgres.catalog;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.common.types.DecimalType;
import org.apache.flink.cdc.connectors.jdbc.catalog.AbstractJdbcCatalog;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.cdc.connectors.jdbc.connection.JdbcConnectionFactory;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialect;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Locale;

/** PostgreSQL target catalog with PostgreSQL JDBC metadata and logical type mapping. */
public final class PostgreSqlCatalog extends AbstractJdbcCatalog {

    public PostgreSqlCatalog(JdbcDialect dialect, JdbcSinkConfig config) {
        super(dialect, config);
    }

    PostgreSqlCatalog(JdbcDialect dialect, JdbcConnectionFactory connectionFactory) {
        super(dialect, connectionFactory);
    }

    @Override
    protected String jdbcCatalog(DatabaseMetaData metadata, TableId tableId) throws SQLException {
        // PostgreSQL JDBC connections are scoped to one database.
        return metadata.getConnection().getCatalog();
    }

    @Override
    protected String jdbcSchema(DatabaseMetaData metadata, TableId tableId) {
        // Current UI routes are database.table and therefore use the default public schema.
        // A three-part database.schema.table route preserves an explicit target schema.
        return tableId.getNamespace() == null ? "public" : tableId.getSchemaName();
    }

    @Override
    protected DataType fromJdbcColumn(
            int jdbcType, String nativeType, int precision, int scale) {
        String sqlType = nativeType == null ? "" : nativeType.toLowerCase(Locale.ROOT);
        if (sqlType.equals("text")
                || sqlType.equals("uuid")
                || sqlType.equals("json")
                || sqlType.equals("jsonb")
                || sqlType.equals("xml")
                || sqlType.equals("inet")
                || sqlType.equals("cidr")
                || sqlType.equals("macaddr")
                || sqlType.equals("interval")
                || sqlType.startsWith("tsvector")
                || sqlType.startsWith("tsquery")) {
            return DataTypes.STRING();
        }
        if ("bytea".equals(sqlType)) {
            return DataTypes.BYTES();
        }
        if ((jdbcType == Types.NUMERIC || jdbcType == Types.DECIMAL)
                && (precision <= 0 || precision > DecimalType.MAX_PRECISION)) {
            // Keep the same bounded decimal fallback used by the PostgreSQL CDC source.
            return DataTypes.DECIMAL(DecimalType.MAX_PRECISION, 18);
        }

        int length = Math.max(1, precision);
        switch (jdbcType) {
            case Types.BOOLEAN:
                return DataTypes.BOOLEAN();
            case Types.BIT:
                return length <= 1 ? DataTypes.BOOLEAN() : DataTypes.BYTES();
            case Types.TINYINT:
            case Types.SMALLINT:
                return DataTypes.SMALLINT();
            case Types.INTEGER:
                return DataTypes.INT();
            case Types.BIGINT:
                return DataTypes.BIGINT();
            case Types.DECIMAL:
            case Types.NUMERIC:
                if (precision < DecimalType.MIN_PRECISION
                        || scale < DecimalType.MIN_SCALE
                        || scale > precision) {
                    throw new IllegalArgumentException(
                            String.format("Invalid PostgreSQL NUMERIC(%d,%d) metadata.", precision, scale));
                }
                return DataTypes.DECIMAL(precision, scale);
            case Types.FLOAT:
            case Types.REAL:
                return DataTypes.FLOAT();
            case Types.DOUBLE:
                return DataTypes.DOUBLE();
            case Types.CHAR:
            case Types.NCHAR:
                return DataTypes.CHAR(length);
            case Types.VARCHAR:
            case Types.NVARCHAR:
                return length > 10_485_760 ? DataTypes.STRING() : DataTypes.VARCHAR(length);
            case Types.LONGVARCHAR:
            case Types.LONGNVARCHAR:
            case Types.CLOB:
            case Types.NCLOB:
            case Types.SQLXML:
            case Types.OTHER:
            case Types.ARRAY:
            case Types.TIME_WITH_TIMEZONE:
                return DataTypes.STRING();
            case Types.BINARY:
            case Types.VARBINARY:
            case Types.LONGVARBINARY:
            case Types.BLOB:
                return DataTypes.BYTES();
            case Types.DATE:
                return DataTypes.DATE();
            case Types.TIME:
                return DataTypes.TIME(temporalPrecision(precision, scale, 8));
            case Types.TIMESTAMP:
                return DataTypes.TIMESTAMP(temporalPrecision(precision, scale, 19));
            case Types.TIMESTAMP_WITH_TIMEZONE:
                return DataTypes.TIMESTAMP_LTZ(temporalPrecision(precision, scale, 19));
            default:
                throw new IllegalArgumentException(
                        "Unsupported PostgreSQL JDBC metadata type: " + nativeType + " (" + jdbcType + ")");
        }
    }

    private static int temporalPrecision(int columnSize, int scale, int wholeSecondsWidth) {
        return scale > 0 ? Math.min(6, scale)
                : Math.max(0, Math.min(6, columnSize - wholeSecondsWidth - 1));
    }
}
