package org.apache.flink.cdc.connectors.jdbc.internal.data;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.utils.Preconditions;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Objects;

/** Immutable JDBC row with the target table schema and change kind. */
public final class JdbcRowData implements Serializable {
    private final TableId tableId;
    private final RowKind rowKind;
    private final Object[] rows;
    private final Schema schema;
    private final boolean hasPrimaryKey;

    private JdbcRowData(
            RowKind rowKind, TableId tableId, Schema schema, Object[] rows) {
        this.tableId = Preconditions.checkNotNull(tableId, "No Table Id provided for JdbcRowData.");
        this.rowKind = Preconditions.checkNotNull(rowKind, "No Row Kind provided for JdbcRowData.");
        this.schema = schema;
        this.rows = copyRows(rows);
        this.hasPrimaryKey = schema != null && !schema.primaryKeys().isEmpty();
    }

    /** Builder for rows whose schema may be absent for schema-change markers. */
    public static class Builder {
        private TableId tableId;
        private Schema schema;
        private RowKind rowKind;
        private Object[] rows;

        public Builder setTableId(TableId tableId) {
            this.tableId = tableId;
            return this;
        }

        public Builder setSchema(Schema schema) {
            this.schema = schema;
            return this;
        }

        public Builder setRowKind(RowKind rowKind) {
            this.rowKind = rowKind;
            return this;
        }

        public Builder setRows(Object[] rows) {
            this.rows = rows;
            return this;
        }

        public JdbcRowData build() {
            return new JdbcRowData(rowKind, tableId, schema, rows);
        }
    }

    public TableId getTableId() {
        return tableId;
    }

    public Schema getSchema() {
        return schema;
    }

    public RowKind getRowKind() {
        return rowKind;
    }

    /** Returns a defensive copy of schema-ordered JDBC values. */
    public Object[] getRows() {
        return copyRows(rows);
    }

    private static Object[] copyRows(Object[] values) {
        if (values == null) {
            return null;
        }
        Object[] copy = values.clone();
        for (int i = 0; i < copy.length; i++) {
            if (copy[i] instanceof byte[]) {
                copy[i] = ((byte[]) copy[i]).clone();
            }
        }
        return copy;
    }

    public boolean hasPrimaryKey() {
        return hasPrimaryKey;
    }

    @Override
    public String toString() {
        return "JdbcRowData{"
                + "tableId=" + tableId
                + ", schema=" + schema
                + ", rowKind=" + rowKind
                + ", columnCount=" + (rows == null ? 0 : rows.length)
                + ", hasPrimaryKey=" + hasPrimaryKey
                + '}';
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof JdbcRowData)) {
            return false;
        }
        JdbcRowData that = (JdbcRowData) other;
        return hasPrimaryKey == that.hasPrimaryKey
                && Objects.equals(tableId, that.tableId)
                && Objects.equals(schema, that.schema)
                && rowKind == that.rowKind
                && Arrays.deepEquals(rows, that.rows);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tableId, schema, rowKind, Arrays.deepHashCode(rows), hasPrimaryKey);
    }
}
