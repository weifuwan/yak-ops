package org.apache.flink.cdc.connectors.jdbc.source.dialect;

import org.apache.flink.cdc.common.types.DataType;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;

/** JDBC-standard fallback dialect for drivers without a vendor-specific provider. */
public final class GenericJdbcSourceDialect extends AbstractJdbcSourceDialect {

    private static final long serialVersionUID = 1L;

    public GenericJdbcSourceDialect(DatabaseMetaData metadata) throws SQLException {
        super(
                "generic",
                metadata.getIdentifierQuoteString(),
                metadata.supportsCatalogsInTableDefinitions()
                        && !metadata.supportsSchemasInTableDefinitions(),
                false);
    }

    @Override
    public DataType toDataType(int jdbcType, String typeName, int precision, int scale) {
        return genericDataType(jdbcType, typeName, precision, scale);
    }
}
