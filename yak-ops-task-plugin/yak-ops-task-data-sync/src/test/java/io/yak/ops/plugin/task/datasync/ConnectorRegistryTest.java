package io.yak.ops.plugin.task.datasync;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.connector.sink.JdbcSinkProvider;
import io.yak.ops.spi.enums.DbType;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class ConnectorRegistryTest {
    private final ConnectorRegistry registry = new ConnectorRegistry();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void exposesConnectorSpecificSchemasAndCustomPrefixes() {
        assertTrue(registry.source(DbType.MYSQL, "mysql").getOptions().stream()
                .anyMatch(option -> "treat-tinyint1-as-boolean.enabled".equals(option.getKey())));
        assertTrue(registry.source(DbType.MYSQL, "mysql").getCustomOptionPrefixes()
                .contains("debezium."));
        assertTrue(registry.source(DbType.POSTGRESQL, "postgres").getCustomOptionPrefixes()
                .contains("jdbc.properties."));
        assertFalse(registry.source(DbType.POSTGRESQL, "postgres").getOptions().stream()
                .anyMatch(option -> "treat-tinyint1-as-boolean.enabled".equals(option.getKey())));
        assertTrue(registry.sink(DbType.DORIS, "doris").getOptions().stream()
                .anyMatch(option -> "table.create.properties.replication_num".equals(option.getKey())));
        assertTrue(registry.sink(DbType.DORIS, "doris").getOptions().stream()
                .anyMatch(option -> "auto-redirect".equals(option.getKey())
                        && Boolean.FALSE.equals(option.getDefaultValue())));
        assertTrue(registry.sink(DbType.DORIS, "doris").getOptions().stream()
                .anyMatch(option -> "charset-encoding".equals(option.getKey())
                        && "UTF-8".equals(option.getDefaultValue())));
        assertTrue(registry.sink(DbType.DORIS, "doris").getCustomOptionPrefixes()
                .contains("table.create.properties."));
        assertTrue(registry.sink(DbType.MYSQL, "jdbc").getCustomOptionPrefixes()
                .contains("jdbc.properties."));
    }

    @Test
    void exposesJdbcBatchSizeDefault() {
        for (DbType type : List.of(DbType.MYSQL, DbType.POSTGRESQL)) {
            assertEquals(5000, registry.sink(type, "jdbc").getOptions().stream()
                    .filter(option -> "write.batch.size".equals(option.getKey()))
                    .findFirst().orElseThrow().getDefaultValue());
        }
    }

    @Test
    void advertisesOceanBaseOnlyAsRealtimeSource() {
        assertEquals(List.of("OCEANBASE"), registry.supportedSourceTypes("oceanbase"));
        assertEquals(registry.source(DbType.MYSQL, "mysql").getOptions(),
                registry.source(DbType.OCEANBASE, "oceanbase").getOptions());
        assertThrows(IllegalArgumentException.class, () -> registry.source(DbType.OCEANBASE, "jdbc"));
    }

    @Test
    void advertisesOnlyDatabasesWithImplementedOfflineJdbcDialects() {
        assertEquals(
                List.of("MYSQL", "ORACLE", "POSTGRESQL"),
                registry.supportedSourceTypes("jdbc"));
    }

    @Test
    void rejectsOfflineJdbcSourcesWithoutImplementedDialects() {
        for (DbType type : List.of(
                DbType.SQLSERVER,
                DbType.DB2,
                DbType.DAMENG,
                DbType.OCEANBASE,
                DbType.CLICKHOUSE,
                DbType.STARROCKS,
                DbType.DORIS)) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> registry.source(type, "jdbc"),
                    () -> "Expected offline JDBC source to be unavailable for " + type);
        }
    }

    @Test
    void acceptsDeclaredSourceCustomProperties() {
        ObjectNode definition = definition();
        ((ObjectNode) definition.path("source"))
                .put("debezium.snapshot.mode", "initial")
                .put("jdbc.properties.requireSSL", "true");

        assertDoesNotThrow(() -> registry.validateConnectorOptions(
                definition, datasource(DbType.MYSQL), datasource(DbType.DORIS)));
    }

    @Test
    void acceptsSingleBackendReplicationConfiguration() {
        ObjectNode definition = definition();
        ((ObjectNode) definition.path("sink")).put("table.create.properties.replication_num", 1);
        assertDoesNotThrow(() -> registry.validateConnectorOptions(
                definition, datasource(DbType.MYSQL), datasource(DbType.DORIS)));
    }

    @Test
    void rejectsInvalidDorisReplicationConfiguration() {
        ObjectNode definition = definition();
        ((ObjectNode) definition.path("sink")).put("table.create.properties.replication_num", 0);
        assertThrows(IllegalArgumentException.class, () -> registry.validateConnectorOptions(
                definition, datasource(DbType.MYSQL), datasource(DbType.DORIS)));
    }

    @Test
    void rejectsCustomPropertiesOwnedByAnotherConnector() {
        ObjectNode definition = definition();
        ((ObjectNode) definition.path("sink")).put("jdbc.properties.useSSL", "true");
        assertThrows(IllegalArgumentException.class, () -> registry.validateConnectorOptions(
                definition, datasource(DbType.MYSQL), datasource(DbType.DORIS)));
    }

    @Test
    void rejectsCredentialsInsideCustomConnectorProperties() {
        ObjectNode definition = mapper.createObjectNode();
        definition.putObject("source").put("type", "mysql");
        definition.putObject("sink").put("type", "jdbc")
                .put("jdbc.properties.trustStorePassword", "do-not-store-here");

        assertThrows(IllegalArgumentException.class, () -> registry.validateConnectorOptions(
                definition, datasource(DbType.MYSQL), datasource(DbType.MYSQL)));
    }

    private ObjectNode definition() {
        ObjectNode definition = mapper.createObjectNode();
        definition.putObject("source").put("type", "mysql");
        definition.putObject("sink").put("type", "doris");
        return definition;
    }

    private DataSourceParameters datasource(DbType type) {
        DataSourceParameters parameters = new DataSourceParameters();
        parameters.setType(type);
        return parameters;
    }

    @Test
    void advertisesPostgresAsAJdbcSink() {
        assertTrue(registry.supportedSinkTypes().contains("POSTGRESQL"));
        assertTrue(registry.sink(DbType.POSTGRESQL, "jdbc") instanceof JdbcSinkProvider);
    }
}
