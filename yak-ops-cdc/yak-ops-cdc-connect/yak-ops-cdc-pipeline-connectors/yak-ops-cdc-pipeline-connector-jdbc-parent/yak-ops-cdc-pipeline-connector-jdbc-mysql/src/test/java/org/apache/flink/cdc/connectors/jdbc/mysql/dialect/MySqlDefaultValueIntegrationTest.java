package org.apache.flink.cdc.connectors.jdbc.mysql.dialect;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Column;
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

@Testcontainers(disabledWithoutDocker = true)
class MySqlDefaultValueIntegrationTest {

    @Container
    private static final MySQLContainer<?> MYSQL =
            new MySQLContainer<>("mysql:8.0.36")
                    .withDatabaseName("default_value_test")
                    .withUsername("test")
                    .withPassword("test");

    @Test
    void generatedDefaultsAreAcceptedAndAppliedByMysql() throws Exception {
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
                                "created_at", DataTypes.TIMESTAMP(3), null, "CURRENT_TIMESTAMP(3)")
                        .primaryKey("id")
                        .build();

        String ddl = new MySqlDialect().buildCreateTableSql(tableId, schema, true);
        try (Connection connection =
                        DriverManager.getConnection(
                                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute(ddl);
            statement.executeUpdate(
                    "INSERT INTO default_expression_test (id) VALUES (1)");

            try (ResultSet result =
                    statement.executeQuery(
                            "SELECT name, amount, active, created_at FROM default_expression_test WHERE id = 1")) {
                result.next();
                assertEquals("O'Reilly", result.getString("name"));
                assertEquals("-12.50", result.getBigDecimal("amount").toPlainString());
                assertEquals(1, result.getInt("active"));
                org.junit.jupiter.api.Assertions.assertNotNull(result.getTimestamp("created_at"));
            }
        }
    }
}
