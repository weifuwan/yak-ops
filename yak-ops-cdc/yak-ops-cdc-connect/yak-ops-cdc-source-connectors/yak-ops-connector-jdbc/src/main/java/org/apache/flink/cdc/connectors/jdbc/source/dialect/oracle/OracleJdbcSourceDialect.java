package org.apache.flink.cdc.connectors.jdbc.source.dialect.oracle;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.AbstractJdbcSourceDialect;

import java.sql.Types;
import java.util.Locale;

/** Oracle schema naming and Oracle-specific JDBC type mapping. */
public final class OracleJdbcSourceDialect extends AbstractJdbcSourceDialect {

    private static final long serialVersionUID = 1L;

    public OracleJdbcSourceDialect() {
        super("oracle", String.valueOf('"'), false, false);
    }

    @Override
    public String catalogForLookup(String namespace, String schemaName) {
        // Oracle has no JDBC catalog level; database/service selection belongs to the URL.
        return null;
    }

    @Override
    public String schemaForLookup(String namespace, String schemaName) {
        return firstNonBlank(schemaName, namespace, null);
    }

    @Override
    public TableId toTableId(String catalog, String schema, String table) {
        return schema == null || schema.isEmpty()
                ? TableId.tableId(table)
                : TableId.tableId(schema, table);
    }

    @Override
    public String qualifiedTable(TableId tableId, String currentCatalog, String currentSchema) {
        String schema = firstNonBlank(tableId.getSchemaName(), tableId.getNamespace(), currentSchema);
        String table = quoteIdentifier(tableId.getTableName());
        return schema == null ? table : quoteIdentifier(schema) + "." + table;
    }

    @Override
    public DataType toDataType(int jdbcType, String typeName, int precision, int scale) {
        String nativeType = typeName == null ? "" : typeName.toUpperCase(Locale.ROOT);
        if ("DATE".equals(nativeType)) {
            // Oracle DATE stores both calendar date and time-of-day.
            return DataTypes.TIMESTAMP(0);
        }
        if (nativeType.startsWith("TIMESTAMP") && nativeType.contains("TIME ZONE")) {
            // Preserve the offset-bearing representation rather than silently dropping its zone.
            return DataTypes.STRING();
        }
        if ("NUMBER".equals(nativeType) || jdbcType == Types.NUMERIC || jdbcType == Types.DECIMAL) {
            int decimalPrecision = precision <= 0 ? 38 : precision;
            int decimalScale = scale;
            if (decimalScale < 0) {
                decimalPrecision -= decimalScale;
                decimalScale = 0;
            } else if (decimalScale > decimalPrecision) {
                decimalPrecision = decimalScale;
            }
            if (decimalPrecision > 38) {
                return DataTypes.STRING();
            }
            return DataTypes.DECIMAL(
                    Math.max(1, decimalPrecision), Math.max(0, decimalScale));
        }
        if ("BINARY_FLOAT".equals(nativeType)) {
            return DataTypes.FLOAT();
        }
        if ("BINARY_DOUBLE".equals(nativeType)) {
            return DataTypes.DOUBLE();
        }
        if (nativeType.contains("CLOB") || "LONG".equals(nativeType)) {
            return DataTypes.STRING();
        }
        if (nativeType.contains("BLOB") || nativeType.startsWith("RAW") || "LONG RAW".equals(nativeType)) {
            return DataTypes.BYTES();
        }
        if (nativeType.contains("ROWID")) {
            return DataTypes.STRING();
        }
        return genericDataType(jdbcType, typeName, precision, scale);
    }
}
