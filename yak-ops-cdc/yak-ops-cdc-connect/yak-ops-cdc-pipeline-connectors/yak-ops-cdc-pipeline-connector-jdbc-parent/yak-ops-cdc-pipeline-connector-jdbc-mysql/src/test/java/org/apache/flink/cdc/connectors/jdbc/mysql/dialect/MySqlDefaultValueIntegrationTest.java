package org.apache.flink.cdc.connectors.jdbc.mysql.dialect;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataTypes;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
class MySqlDefaultValueIntegrationTest {

    @Container
    private static final MySQLContainer<?> MYSQL =
            new MySQLContainer<>("mysql:8.0.36")
                    .withDatabaseName("default_value_test")
                    .withUsername("test")
                    .withPassword("test");

    @Test
    void mysqlStoresExplicitSourceValuesWithoutInstallingSourceDefaults() throws Exception {
        TableId tableId = TableId.tableId("default_value_test", "default_expression_test");
        Schema schema =
                Schema.newBuilder()
                        .physicalColumn("id", DataTypes.BIGINT().notNull())
                        .physicalColumn(
                                "name", DataTypes.VARCHAR(80), null, "'O''Reilly'")
                        .physicalColumn(
                                "amount", DataTypes.DECIMAL(8, 2), null, "-12.50")
                        .physicalColumn(
                                "active", DataTypes.BOOLEAN(), null, "TRUE")
                        .physicalColumn(
                                "created_at", DataTypes.TIMESTAMP(3).notNull(), null, "LOCALTIMESTAMP")
                        .primaryKey("id")
                        .build();

        String ddl = new MySqlDialect().buildCreateTableSql(tableId, schema, true);
        try (Connection connection =
                        DriverManager.getConnection(
                                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute(ddl);
            statement.executeUpdate(
                    "INSERT INTO default_expression_test (id, created_at) "
                            + "VALUES (1, '2026-12-18 18:26:13.128')");

            try (ResultSet result =
                    statement.executeQuery(
                            "SELECT name, amount, active, created_at FROM default_expression_test WHERE id = 1")) {
                assertTrue(result.next());
                assertNull(result.getString("name"));
                assertNull(result.getBigDecimal("amount"));
                assertNull(result.getObject("active"));
                assertEquals("2026-12-18 18:26:13.128", result.getString("created_at"));
            }
        }
    }
}
