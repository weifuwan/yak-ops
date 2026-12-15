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
