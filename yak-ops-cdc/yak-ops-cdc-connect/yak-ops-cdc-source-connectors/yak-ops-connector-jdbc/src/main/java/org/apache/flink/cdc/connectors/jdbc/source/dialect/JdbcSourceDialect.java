package org.apache.flink.cdc.connectors.jdbc.source.dialect;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.types.DataType;

import java.io.Serializable;

/** Database-specific SQL identifier, metadata lookup and JDBC type rules for a bounded source. */
public interface JdbcSourceDialect extends Serializable {

    String identifier();

    boolean isCatalogBased();

    String quoteIdentifier(String identifier);

    String qualifiedTable(TableId tableId, String currentCatalog, String currentSchema);

    String catalogForLookup(String namespace, String schemaName);

    String schemaForLookup(String namespace, String schemaName);

    TableId toTableId(String catalog, String schema, String table);

    DataType toDataType(int jdbcType, String typeName, int precision, int scale);

    /** Whether the driver requires an explicit transaction to stream a forward-only cursor. */
    boolean useCursorTransaction();
}
