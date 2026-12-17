package org.apache.flink.cdc.connectors.jdbc.mysql.converter;

import org.apache.flink.cdc.common.types.DataTypeRoot;
import org.apache.flink.cdc.connectors.jdbc.internal.converter.DefaultJdbcRowConverter;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import java.sql.Types;

/** MySQL drivers expose TIMESTAMP_LTZ as JDBC TIMESTAMP, not TIMESTAMP_WITH_TIMEZONE. */
public class MySqlRowConverter extends DefaultJdbcRowConverter {
    @Override
    protected int jdbcType(DataTypeRoot root) {
        if (root == DataTypeRoot.TIMESTAMP_WITH_LOCAL_TIME_ZONE
                || root == DataTypeRoot.TIMESTAMP_WITH_TIME_ZONE) {
            return Types.TIMESTAMP;
        }
        return super.jdbcType(root);
    }

    @Override
    protected void setJdbcParameter(
            PreparedStatement statement, int index, Object value,
            org.apache.flink.cdc.common.types.DataType dataType)
            throws SQLException {
        if (value != null && dataType != null
                && dataType.getTypeRoot() == DataTypeRoot.TIMESTAMP_WITH_TIME_ZONE) {
            if (value instanceof OffsetDateTime) {
                statement.setTimestamp(index,
                        Timestamp.from(((OffsetDateTime) value).toInstant()));
                return;
            }
            if (value instanceof ZonedDateTime) {
                statement.setTimestamp(index,
                        Timestamp.from(((ZonedDateTime) value).toInstant()));
                return;
            }
            if (value instanceof Instant) {
                statement.setTimestamp(index, Timestamp.from((Instant) value));
                return;
            }
        }
        super.setJdbcParameter(statement, index, value, dataType);
    }
}
