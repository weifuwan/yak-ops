package org.apache.flink.cdc.connectors.jdbc.source.dialect;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.types.DataTypeRoot;
import org.apache.flink.cdc.common.types.DecimalType;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.mysql.MySqlJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.oracle.OracleJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.postgresql.PostgreSqlJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.mysql.MySqlJdbcSourceDialect;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.postgresql.PostgreSqlJdbcSourceDialect;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.oracle.OracleJdbcSourceDialect;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.DatabaseMetaData;
import java.sql.Types;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcSourceDialectResolverTest {

    private final JdbcSourceConfig config =
            new JdbcSourceConfig(
                    "jdbc:unknown://localhost/test",
                    "example.Driver",
                    "user",
                    "password",
                    Collections.singletonList("test_table"),
                    1000,
                    100000,
                    1);

    @Test
    void resolvesMySqlPostgreSqlOracleAndGenericProviders() throws Exception {
        assertEquals("mysql", JdbcSourceDialectResolver.resolveFactory(metadata("MySQL")).identifier());
        assertEquals(
                "postgresql",
                JdbcSourceDialectResolver.resolveFactory(metadata("PostgreSQL")).identifier());
        assertEquals("oracle", JdbcSourceDialectResolver.resolveFactory(metadata("Oracle")).identifier());
        assertEquals("generic", JdbcSourceDialectResolver.resolveFactory(metadata("ExampleDB")).identifier());
    }

    @Test
    void createsVendorSpecificCatalogs() throws Exception {
        JdbcSourceDialectFactory mysqlFactory =
                JdbcSourceDialectResolver.resolveFactory(metadata("MySQL"));
        JdbcSourceDialect mysql = mysqlFactory.createDialect(metadata("MySQL"));
        assertTrue(mysqlFactory.createCatalog(config, mysql) instanceof MySqlJdbcSourceCatalog);

        JdbcSourceDialectFactory postgresFactory =
                JdbcSourceDialectResolver.resolveFactory(metadata("PostgreSQL"));
        JdbcSourceDialect postgres = postgresFactory.createDialect(metadata("PostgreSQL"));
        assertTrue(
                postgresFactory.createCatalog(config, postgres)
                        instanceof PostgreSqlJdbcSourceCatalog);

        JdbcSourceDialectFactory oracleFactory =
                JdbcSourceDialectResolver.resolveFactory(metadata("Oracle"));
        JdbcSourceDialect oracle = oracleFactory.createDialect(metadata("Oracle"));
        assertTrue(oracleFactory.createCatalog(config, oracle) instanceof OracleJdbcSourceCatalog);
    }

    @Test
    void appliesVendorIdentifierAndTypeRules() {
        JdbcSourceDialect mysql = new MySqlJdbcSourceDialect();
        assertEquals("`order`", mysql.quoteIdentifier("order"));
        assertEquals(
                DataTypeRoot.VARCHAR,
                mysql.toDataType(Types.OTHER, "JSON", 0, 0).getTypeRoot());
        assertTrue(mysql.useCursorTransaction());
        assertEquals(
                DataTypeRoot.VARCHAR,
                mysql.toDataType(Types.DECIMAL, "DECIMAL", 65, 30).getTypeRoot());
        assertEquals(
                "`appdb`.`orders`",
                mysql.qualifiedTable(TableId.tableId("appdb", "orders"), null, null));

        JdbcSourceDialect postgres = new PostgreSqlJdbcSourceDialect();
        assertEquals("\"order\"", postgres.quoteIdentifier("order"));
        assertEquals(
                DataTypeRoot.VARCHAR,
                postgres.toDataType(Types.OTHER, "uuid", 0, 0).getTypeRoot());
        assertEquals(
                DataTypeRoot.VARCHAR,
                postgres.toDataType(Types.NUMERIC, "numeric", 0, 0).getTypeRoot());
        assertTrue(postgres.useCursorTransaction());
        TableId postgresTable = postgres.toTableId("appdb", "public", "orders");
        assertEquals("appdb.public.orders", postgresTable.identifier());
        assertEquals(
                "\"public\".\"orders\"",
                postgres.qualifiedTable(postgresTable, "appdb", "public"));

        JdbcSourceDialect oracle = new OracleJdbcSourceDialect();
        assertEquals("\"order\"", oracle.quoteIdentifier("order"));
        assertEquals(
                DataTypeRoot.TIMESTAMP_WITHOUT_TIME_ZONE,
                oracle.toDataType(Types.DATE, "DATE", 7, 0).getTypeRoot());
        assertFalse(oracle.useCursorTransaction());
        DecimalType negativeScaleNumber =
                (DecimalType) oracle.toDataType(Types.NUMERIC, "NUMBER", 5, -2);
        assertEquals(7, negativeScaleNumber.getPrecision());
        assertEquals(0, negativeScaleNumber.getScale());
        assertEquals(
                "\"HR\".\"EMP\"",
                oracle.qualifiedTable(TableId.tableId("HR", "EMP"), null, "HR"));
    }

    private static DatabaseMetaData metadata(String product) {
        return (DatabaseMetaData)
                Proxy.newProxyInstance(
                        JdbcSourceDialectResolverTest.class.getClassLoader(),
                        new Class<?>[] {DatabaseMetaData.class},
                        (proxy, method, args) -> {
                            switch (method.getName()) {
                                case "getDatabaseProductName":
                                    return product;
                                case "getIdentifierQuoteString":
                                    return "\"";
                                case "getURL":
                                    return "jdbc:test://localhost/test";
                                case "supportsCatalogsInTableDefinitions":
                                case "supportsSchemasInTableDefinitions":
                                    return true;
                                default:
                                    Class<?> type = method.getReturnType();
                                    if (type == boolean.class) return false;
                                    if (type == int.class) return 0;
                                    if (type == long.class) return 0L;
                                    return null;
                            }
                        });
    }
}
