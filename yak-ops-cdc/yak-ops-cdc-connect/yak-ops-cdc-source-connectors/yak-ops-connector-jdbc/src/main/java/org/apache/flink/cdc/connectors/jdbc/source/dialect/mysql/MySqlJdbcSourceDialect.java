package org.apache.flink.cdc.connectors.jdbc.source.dialect.mysql;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.AbstractJdbcSourceDialect;

import java.sql.Types;
import java.util.Locale;

/** MySQL and MariaDB JDBC metadata, identifier and cursor rules. */
public final class MySqlJdbcSourceDialect extends AbstractJdbcSourceDialect {

    private static final long serialVersionUID = 1L;

    public MySqlJdbcSourceDialect() {
        super("mysql", "`", true, true);
    }

    @Override
    public String catalogForLookup(String namespace, String schemaName) {
        return schemaName == null || schemaName.isEmpty() ? namespace : schemaName;
    }

    @Override
    public String schemaForLookup(String namespace, String schemaName) {
        return null;
    }

    @Override
    public TableId toTableId(String catalog, String schema, String table) {
        String database = catalog == null || catalog.isEmpty() ? schema : catalog;
        return database == null || database.isEmpty()
                ? TableId.tableId(table)
                : TableId.tableId(database, table);
    }

    @Override
    public String qualifiedTable(TableId tableId, String currentCatalog, String currentSchema) {
        String database =
                firstNonBlank(tableId.getNamespace(), tableId.getSchemaName(), currentCatalog);
        String table = quoteIdentifier(tableId.getTableName());
        return database == null ? table : quoteIdentifier(database) + "." + table;
    }

    @Override
    public DataType toDataType(int jdbcType, String typeName, int precision, int scale) {
        String nativeType = typeName == null ? "" : typeName.toUpperCase(Locale.ROOT);
        boolean unsigned = nativeType.contains("UNSIGNED");
        if (nativeType.equals("JSON")
                || nativeType.endsWith("TEXT")
                || nativeType.startsWith("ENUM")
                || nativeType.startsWith("SET")) {
            return DataTypes.STRING();
        }
        if (nativeType.startsWith("DATETIME") || nativeType.startsWith("TIMESTAMP")) {
            return DataTypes.TIMESTAMP(temporalPrecision(precision, scale, 19));
        }
        if (nativeType.startsWith("BIT")) {
            return precision <= 1 ? DataTypes.BOOLEAN() : DataTypes.BYTES();
        }
        switch (jdbcType) {
            case Types.TINYINT:
                return unsigned ? DataTypes.SMALLINT() : DataTypes.TINYINT();
            case Types.SMALLINT:
                return unsigned ? DataTypes.INT() : DataTypes.SMALLINT();
            case Types.INTEGER:
                return unsigned ? DataTypes.BIGINT() : DataTypes.INT();
            case Types.BIGINT:
                return unsigned ? DataTypes.DECIMAL(20, 0) : DataTypes.BIGINT();
            case Types.DECIMAL:
            case Types.NUMERIC:
                return precision > 38
                        ? DataTypes.STRING()
                        : DataTypes.DECIMAL(decimalPrecision(precision), decimalScale(precision, scale));
            case Types.TIME:
                return scale > 3
                        ? DataTypes.STRING()
                        : DataTypes.TIME(Math.max(0, Math.min(3, scale)));
            case Types.BINARY:
            case Types.VARBINARY:
            case Types.LONGVARBINARY:
            case Types.BLOB:
                return DataTypes.BYTES();
            default:
                return genericDataType(jdbcType, typeName, precision, scale);
        }
    }
}
