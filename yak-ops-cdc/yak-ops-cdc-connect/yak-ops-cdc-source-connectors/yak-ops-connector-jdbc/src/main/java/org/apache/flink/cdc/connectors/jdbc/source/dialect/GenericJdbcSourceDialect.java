package org.apache.flink.cdc.connectors.jdbc.source.dialect;

import org.apache.flink.cdc.common.types.DataType;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;

/** JDBC-standard fallback dialect for drivers without a vendor-specific provider. */
public final class GenericJdbcSourceDialect extends AbstractJdbcSourceDialect {

    private static final long serialVersionUID = 1L;

    public GenericJdbcSourceDialect(DatabaseMetaData metadata) {
        super("generic", identifierQuote(metadata), catalogBased(metadata), false);
    }

    private static String identifierQuote(DatabaseMetaData metadata) {
        try {
            return metadata.getIdentifierQuoteString();
        } catch (SQLException ignored) {
            return "";
        }
    }

    private static boolean catalogBased(DatabaseMetaData metadata) {
        try {
            return metadata.supportsCatalogsInTableDefinitions()
                    && !metadata.supportsSchemasInTableDefinitions();
        } catch (SQLException ignored) {
            return false;
        }
    }

    @Override
    public DataType toDataType(int jdbcType, String typeName, int precision, int scale) {
        return genericDataType(jdbcType, typeName, precision, scale);
    }
}
