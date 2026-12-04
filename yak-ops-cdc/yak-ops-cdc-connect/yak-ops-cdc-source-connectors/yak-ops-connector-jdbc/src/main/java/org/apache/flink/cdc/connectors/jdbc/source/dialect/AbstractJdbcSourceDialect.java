package org.apache.flink.cdc.connectors.jdbc.source.dialect;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypes;

import java.sql.Types;

/** Shared JDBC metadata and identifier behavior for source dialect implementations. */
public abstract class AbstractJdbcSourceDialect implements JdbcSourceDialect {

    private static final long serialVersionUID = 1L;

    private final String identifier;
    private final String quoteString;
    private final boolean catalogBased;
    private final boolean cursorTransaction;

    protected AbstractJdbcSourceDialect(
            String identifier, String quoteString, boolean catalogBased, boolean cursorTransaction) {
        this.identifier = identifier;
        this.quoteString = quoteString == null ? "" : quoteString.trim();
        this.catalogBased = catalogBased;
        this.cursorTransaction = cursorTransaction;
    }

    @Override
    public String identifier() {
        return identifier;
    }

    @Override
    public boolean isCatalogBased() {
        return catalogBased;
    }

    @Override
    public boolean useCursorTransaction() {
        return cursorTransaction;
    }

    @Override
    public String quoteIdentifier(String identifier) {
        if (identifier == null || identifier.isEmpty() || quoteString.isEmpty()) {
            return identifier;
        }
        return quoteString
                + identifier.replace(quoteString, quoteString + quoteString)
                + quoteString;
    }

    @Override
    public String catalogForLookup(String namespace, String schemaName) {
        return catalogBased
                ? (schemaName == null || schemaName.isEmpty() ? namespace : schemaName)
                : namespace;
    }

    @Override
    public String schemaForLookup(String namespace, String schemaName) {
        return catalogBased ? null : schemaName;
    }

    @Override
    public TableId toTableId(String catalog, String schema, String table) {
        if (catalogBased) {
            String database = catalog == null || catalog.isEmpty() ? schema : catalog;
            return database == null || database.isEmpty()
                    ? TableId.tableId(table)
                    : TableId.tableId(database, table);
        }
        if (schema != null && !schema.isEmpty()) {
            return TableId.tableId(schema, table);
        }
        if (catalog != null && !catalog.isEmpty()) {
            return TableId.tableId(catalog, table);
        }
        return TableId.tableId(table);
    }

    @Override
    public String qualifiedTable(TableId tableId, String currentCatalog, String currentSchema) {
        String table = quoteIdentifier(tableId.getTableName());
        if (catalogBased) {
            String catalog =
                    firstNonBlank(tableId.getNamespace(), tableId.getSchemaName(), currentCatalog);
            return catalog == null ? table : quoteIdentifier(catalog) + "." + table;
        }

        String namespace = tableId.getNamespace();
        String schema = tableId.getSchemaName();
        if (namespace != null && !namespace.isEmpty() && schema != null && !schema.isEmpty()) {
            return quoteIdentifier(namespace) + "." + quoteIdentifier(schema) + "." + table;
        }
        String effectiveSchema = firstNonBlank(schema, currentSchema, null);
        if (effectiveSchema != null) {
            return quoteIdentifier(effectiveSchema) + "." + table;
        }
        String catalog = firstNonBlank(namespace, currentCatalog, null);
        return catalog == null ? table : quoteIdentifier(catalog) + "." + table;
    }

    protected DataType genericDataType(int jdbcType, String typeName, int precision, int scale) {
        int p = Math.max(1, Math.min(38, precision <= 0 ? 38 : precision));
        int s = Math.max(0, Math.min(p, scale));
        switch (jdbcType) {
            case Types.BOOLEAN:
                return DataTypes.BOOLEAN();
            case Types.BIT:
                return precision <= 1 ? DataTypes.BOOLEAN() : DataTypes.BYTES();
            case Types.TINYINT:
                return DataTypes.TINYINT();
            case Types.SMALLINT:
                return DataTypes.SMALLINT();
            case Types.INTEGER:
                return DataTypes.INT();
            case Types.BIGINT:
                return DataTypes.BIGINT();
            case Types.FLOAT:
            case Types.REAL:
                return DataTypes.FLOAT();
            case Types.DOUBLE:
                return DataTypes.DOUBLE();
            case Types.NUMERIC:
            case Types.DECIMAL:
                return precision > 38 ? DataTypes.STRING() : DataTypes.DECIMAL(p, s);
            case Types.DATE:
                return DataTypes.DATE();
            case Types.TIME:
                return scale > 3
                        ? DataTypes.STRING()
                        : DataTypes.TIME(Math.max(0, Math.min(3, scale)));
            case Types.TIMESTAMP:
                return DataTypes.TIMESTAMP(Math.max(0, Math.min(9, scale)));
            case Types.TIME_WITH_TIMEZONE:
            case Types.TIMESTAMP_WITH_TIMEZONE:
                // Keep offset-aware values lossless until the source has an offset-aware logical type.
                return DataTypes.STRING();
            case Types.BINARY:
            case Types.VARBINARY:
            case Types.LONGVARBINARY:
            case Types.BLOB:
                return DataTypes.BYTES();
            case Types.CHAR:
            case Types.NCHAR:
            case Types.VARCHAR:
            case Types.NVARCHAR:
            case Types.LONGVARCHAR:
            case Types.LONGNVARCHAR:
            case Types.CLOB:
            case Types.NCLOB:
            case Types.SQLXML:
                return DataTypes.STRING();
            default:
                return DataTypes.STRING();
        }
    }

    protected static String firstNonBlank(String first, String second, String third) {
        if (first != null && !first.isEmpty()) return first;
        if (second != null && !second.isEmpty()) return second;
        if (third != null && !third.isEmpty()) return third;
        return null;
    }

    protected static int decimalPrecision(int precision) {
        return Math.max(1, Math.min(38, precision <= 0 ? 38 : precision));
    }

    protected static int decimalScale(int precision, int scale) {
        return Math.max(0, Math.min(decimalPrecision(precision), scale));
    }

    protected static int temporalPrecision(int precision, int scale, int baseWidth) {
        int resolved = scale > 0 ? scale : Math.max(0, precision - baseWidth - 1);
        return Math.max(0, Math.min(9, resolved));
    }
}
