package io.yak.ops.plugin.task.datasync;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorProvider.Direction;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.connector.sink.JdbcSinkProvider;
import io.yak.ops.spi.enums.DbType;

import org.apache.flink.cdc.common.factories.DataSinkFactory;
import org.apache.flink.cdc.composer.utils.FactoryDiscoveryUtils;

import java.util.List;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class ConnectorRegistryTest {
    private final ConnectorRegistry registry = new ConnectorRegistry();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void resolvesSourceAndSinkIndependentlyForTheSameConnector() {
        assertEquals(registry.source(DbType.MYSQL, "jdbc"),
                registry.provider(Direction.SOURCE, DbType.MYSQL, "jdbc"));
        assertEquals(registry.sink(DbType.MYSQL, "jdbc"),
                registry.provider(Direction.SINK, DbType.MYSQL, "jdbc"));
        assertTrue(registry.schemaTypes("jdbc", Direction.SOURCE).contains(DbType.POSTGRESQL.name()));
        assertFalse(registry.schemaTypes("jdbc", Direction.SOURCE).contains(DbType.MYSQL.name()));
    }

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
            Object expected = FactoryDiscoveryUtils.getFactoryByIdentifier("jdbc", DataSinkFactory.class)
                    .optionalOptions().stream().filter(option -> "write.batch.size".equals(option.key()))
                    .findFirst().orElseThrow().defaultValue();
            assertEquals(expected, registry.sink(type, "jdbc").getOptions().stream()
                    .filter(option -> "write.batch.size".equals(option.getKey()))
                    .findFirst().orElseThrow().getDefaultValue());
        }
    }

    @Test
    void advertisesOceanBaseOnlyAsRealtimeSource() {
        assertEquals(List.of("OCEANBASE"), registry.supportedSourceTypes("oceanbase"));
        assertEquals(registry.source(DbType.MYSQL, "mysql").getOptions().stream()
                        .map(option -> option.getOption()).collect(Collectors.toList()),
                registry.source(DbType.OCEANBASE, "oceanbase").getOptions().stream()
                        .map(option -> option.getOption()).collect(Collectors.toList()));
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

    @Test
    void acceptsDisabledSizeFlushAndRejectsNegativeOrOverflowingSizes() {
        ObjectNode definition = definition();
        ObjectNode sink = (ObjectNode) definition.path("sink");
        sink.put("type", "jdbc").put("write.batch.size", 0);
        assertDoesNotThrow(() -> registry.validateConnectorOptions(
                definition, datasource(DbType.MYSQL), datasource(DbType.MYSQL)));
        for (long invalid : List.of(-1L, 2147483648L)) {
            sink.put("write.batch.size", invalid);
            assertThrows(IllegalArgumentException.class, () -> registry.validateConnectorOptions(
                    definition, datasource(DbType.MYSQL), datasource(DbType.MYSQL)));
        }
    }

    @Test
    void everyExposedOptionResolvesAndAcceptsItsFactoryDefault() {
        registry.sourceProviders().forEach(provider -> provider.getOptions().forEach(option -> {
            assertFalse(option.getKey().isBlank());
            if (option.getDefaultValue() != null) {
                option.validate("source", mapper.valueToTree(option.getDefaultValue()));
            }
        }));
        registry.sinkProviders().forEach(provider -> provider.getOptions().forEach(option -> {
            assertFalse(option.getKey().isBlank());
            if (option.getDefaultValue() != null) {
                option.validate("sink", mapper.valueToTree(option.getDefaultValue()));
            }
        }));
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
