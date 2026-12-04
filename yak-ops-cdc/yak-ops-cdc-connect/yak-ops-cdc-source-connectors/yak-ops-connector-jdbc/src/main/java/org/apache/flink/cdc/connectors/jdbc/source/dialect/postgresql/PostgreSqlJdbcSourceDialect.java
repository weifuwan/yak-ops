package org.apache.flink.cdc.connectors.jdbc.source.dialect.postgresql;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.AbstractJdbcSourceDialect;

import java.sql.Types;
import java.util.Locale;

/** PostgreSQL database/schema naming and PostgreSQL-specific type mapping. */
public final class PostgreSqlJdbcSourceDialect extends AbstractJdbcSourceDialect {

    private static final long serialVersionUID = 1L;

    public PostgreSqlJdbcSourceDialect() {
        super("postgresql", String.valueOf('"'), false, true);
    }

    @Override
    public String catalogForLookup(String namespace, String schemaName) {
        return namespace;
    }

    @Override
    public String schemaForLookup(String namespace, String schemaName) {
        return schemaName;
    }

    @Override
    public TableId toTableId(String catalog, String schema, String table) {
        if (catalog != null && !catalog.isEmpty() && schema != null && !schema.isEmpty()) {
            return TableId.tableId(catalog, schema, table);
        }
        if (schema != null && !schema.isEmpty()) {
            return TableId.tableId(schema, table);
        }
        return catalog == null || catalog.isEmpty()
                ? TableId.tableId(table)
                : TableId.tableId(catalog, table);
    }

    @Override
    public String qualifiedTable(TableId tableId, String currentCatalog, String currentSchema) {
        // PostgreSQL cannot qualify a table with a database name; the connection already selects it.
        String table = quoteIdentifier(tableId.getTableName());
        String schema = firstNonBlank(tableId.getSchemaName(), currentSchema, null);
        return schema == null ? table : quoteIdentifier(schema) + "." + table;
    }

    @Override
    public DataType toDataType(int jdbcType, String typeName, int precision, int scale) {
        String nativeType = typeName == null ? "" : typeName.toLowerCase(Locale.ROOT);
        if (nativeType.equals("uuid")
                || nativeType.equals("json")
                || nativeType.equals("jsonb")
                || nativeType.equals("inet")
                || nativeType.equals("cidr")
                || nativeType.equals("xml")
                || nativeType.equals("interval")
                || nativeType.equals("macaddr")
                || nativeType.startsWith("tsvector")
                || nativeType.startsWith("tsquery")) {
            return DataTypes.STRING();
        }
        if (jdbcType == Types.OTHER || jdbcType == Types.ARRAY
                || jdbcType == Types.TIMESTAMP_WITH_TIMEZONE
                || jdbcType == Types.TIME_WITH_TIMEZONE) {
            return DataTypes.STRING();
        }
        if ((jdbcType == Types.NUMERIC || jdbcType == Types.DECIMAL) && precision <= 0) {
            // PostgreSQL NUMERIC without declared precision is arbitrary precision.
            return DataTypes.STRING();
        }
        return genericDataType(jdbcType, typeName, precision, scale);
    }
}
