package io.yak.ops.plugin.task.datasync;

import io.yak.ops.plugin.task.datasync.pipeline.PipelineValidator;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.enums.ResourceType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

class DataSyncParametersTest {

    @Test
    void acceptsNativePipelineYamlTreeAndExtractsResources() {
        DataSyncParameters parameters = valid();
        assertTrue(parameters.checkParameters());
        assertTrue(parameters.getResources().getResourceMap(ResourceType.DATASOURCE).containsKey(1));
        assertTrue(parameters.getResources().getResourceMap(ResourceType.DATASOURCE).containsKey(2));
    }

    @Test
    void resolvesDatasourceResourcesWithoutValidatingUnrelatedPipelineSettings() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("source")).put("tables", "invalid-table-path");

        assertTrue(parameters.getResources().getResourceMap(ResourceType.DATASOURCE).containsKey(1));
        assertTrue(parameters.getResources().getResourceMap(ResourceType.DATASOURCE).containsKey(2));
    }

    @Test
    void defaultsMissingRuntimeModeToFlinkStreaming() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("pipeline")).remove("execution.runtime-mode");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void validatesOfflineJdbcWithoutRealtimeSchemaEvolutionSettings() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "jdbc");
        source.remove("scan.startup.mode");
        source.put("scan.fetch-size", 1000);
        source.put("scan.split-size", 100000);

        ObjectNode sink = (ObjectNode) definition.path("sink");
        sink.putArray("exclude.schema.changes").add("not-a-cdc-event");
        ((ObjectNode) definition.path("pipeline"))
                .put("execution.runtime-mode", "BATCH")
                .put("schema.change.behavior", "not-a-cdc-strategy");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void rejectsUnsupportedConnectorsAndRuntimeModes() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("source")).put("type", "oracle");
        assertFalse(parameters.checkParameters());

        parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("pipeline")).put("execution.runtime-mode", "BATCH");
        assertFalse(parameters.checkParameters());
    }

    @Test
    void acceptsPostgresRealtimeSourceWithDatabaseSchemaTablePaths() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "postgres");
        source.put("tables", "src_db.public.orders");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.public.orders")
                .put("sink-table", "dst_db.orders");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void acceptsSchemaQualifiedPostgresSinkRoute() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ((ObjectNode) definition.path("sink")).put("type", "jdbc");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("sink-table", "dst_db.sales.orders");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void acceptsPostgresDatabaseScopeAndMapsSchemaIntoTargetTableName() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "postgres");
        source.put("tables", "src_db.\\.*.\\.*");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.(.*).(.*)")
                .put("sink-table", "dst_db_$1.$2");
        parameters.setScope("DATABASE");

        assertTrue(parameters.checkParameters());
        List<TableMapping> mappings = parameters.getTableMappings();
        assertEquals(1, mappings.size());
        TableMapping mapping = mappings.get(0);
        assertTrue(mapping.isDatabaseScope());
        assertTrue(mapping.isSchemaScope());
        assertTrue(mapping.matchesSourceTable("src_db.public.orders"));
        assertEquals("dst_db_public.orders", mapping.resolveSinkTable("src_db.public.orders"));
        assertTrue(mapping.matchesSinkTable("dst_db_public.orders"));
        assertEquals("src_db.public.orders", mapping.resolveSourceTable("dst_db_public.orders"));
    }

    @Test
    void routesOnlyTheSelectedPostgresSchemaIntoOneDatabase() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "postgres");
        source.put("tables", "src_db.public.\\.*");
        source.put("tables.exclude", "src_db.public.employee");
        ObjectNode route = definition.putArray("route").addObject()
                .put("source-table", "src_db.public.\\.*")
                .put("sink-table", "dst_db.<>")
                .put("replace-symbol", "<>");
        parameters.setScope("DATABASE");

        assertTrue(parameters.checkParameters());
        TableMapping mapping = parameters.getTableMappings().get(0);
        assertTrue(mapping.isDatabaseScope());
        assertTrue(mapping.matchesSourceTable("src_db.public.orders"));
        assertFalse(mapping.matchesSourceTable("src_db.audit.orders"));
        assertEquals("dst_db.orders", mapping.resolveSinkTable("src_db.public.orders"));
        assertEquals("src_db.public.orders", mapping.resolveSourceTable("dst_db.orders"));
        route.put("sink-table", "dst_db.reporting.<>");
        assertTrue(parameters.checkParameters());
        TableMapping target = parameters.getTableMappings().get(0);
        assertEquals("dst_db.reporting.orders", target.resolveSinkTable("src_db.public.orders"));
        assertEquals("src_db.public.orders", target.resolveSourceTable("dst_db.reporting.orders"));
        ((ObjectNode) definition.path("sink")).put("type", "doris");
        assertFalse(parameters.checkParameters());
        ((ObjectNode) definition.path("sink")).put("type", "jdbc");
        route.put("sink-table", "dst_db.<>");

        source.put("tables.exclude", "src_db.audit.employee");
        assertFalse(parameters.checkParameters());
        source.remove("tables.exclude");
        route.put("source-table", "src_db.audit.\\.*");
        assertFalse(parameters.checkParameters());
        source.put("tables", "src_db.\\.*.\\.*");
        route.put("source-table", "src_db.(.*).(.*)").put("sink-table", "dst_db.$2");
        route.remove("replace-symbol");
        assertFalse(parameters.checkParameters());
    }

    @Test
    void preservesSourceSchemaWhenPostgresIsTheSink() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ((ObjectNode) definition.path("source"))
                .put("type", "postgres")
                .put("tables", "src_db.\\.*.\\.*");
        ((ObjectNode) definition.path("sink")).put("type", "jdbc");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.(.*).(.*)")
                .put("sink-table", "dst_db.$1.$2");
        parameters.setScope("DATABASE");

        assertTrue(parameters.checkParameters());
        TableMapping mapping = parameters.getTableMappings().get(0);
        assertTrue(mapping.isSchemaScope());
        assertEquals("dst_db.sales.orders", mapping.resolveSinkTable("src_db.sales.orders"));
        assertTrue(mapping.matchesSinkTable("dst_db.sales.orders"));
        assertEquals("src_db.sales.orders", mapping.resolveSourceTable("dst_db.sales.orders"));
    }

    @Test
    void acceptsExcludedTablesForMysqlDatabaseScope() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("tables", "src_db.\\.*");
        source.put("tables.exclude", "src_db.sys_log,src_db.temp_data");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.\\.*")
                .put("sink-table", "dst_db.<>")
                .put("replace-symbol", "<>");
        parameters.setScope("DATABASE");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void acceptsExcludedTablesForPostgresDatabaseScope() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "postgres");
        source.put("tables", "src_db.\\.*.\\.*");
        source.put("tables.exclude", "src_db.public.sys_log,src_db.audit.temp_data");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.(.*).(.*)")
                .put("sink-table", "dst_db_$1.$2");
        parameters.setScope("DATABASE");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void rejectsExcludedTablesOutsideTheRealtimeDatabaseScope() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("source"))
                .put("tables.exclude", "src_db.sys_log");
        assertFalse(parameters.checkParameters());

        parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("tables", "src_db.\\.*");
        source.put("tables.exclude", "other_db.sys_log");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.\\.*")
                .put("sink-table", "dst_db.<>")
                .put("replace-symbol", "<>");
        parameters.setScope("DATABASE");
        assertFalse(parameters.checkParameters());
    }

    @Test
    void rejectsDuplicateExcludedTables() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("tables", "src_db.\\.*");
        source.put("tables.exclude", "src_db.sys_log,src_db.sys_log");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.\\.*")
                .put("sink-table", "dst_db.<>")
                .put("replace-symbol", "<>");
        parameters.setScope("DATABASE");

        assertFalse(parameters.checkParameters());
    }

    @Test
    void rejectsPostgresTablesFromDifferentDatabases() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "postgres");
        source.put("tables", "src_db.public.orders,other_db.sales.customers");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.public.orders")
                .put("sink-table", "dst_db.orders");
        definition.withArray("route")
                .addObject()
                .put("source-table", "other_db.sales.customers")
                .put("sink-table", "dst_db.customers");

        assertFalse(parameters.checkParameters());
    }

    @Test
    void acceptsOfflinePostgresJdbcSourceWithSchemaQualifiedTables() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "jdbc");
        source.remove("scan.startup.mode");
        source.put("tables", "src_db.public.orders");
        source.put("scan.fetch-size", 1000);
        source.put("scan.split-size", 100000);
        ((ObjectNode) definition.path("pipeline")).put("execution.runtime-mode", "BATCH");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.public.orders")
                .put("sink-table", "dst_db.orders");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void acceptsDorisSinkForRealtimeAndOfflinePipelines() {
        DataSyncParameters realtime = valid();
        ((ObjectNode) realtime.getDefinition().path("sink")).put("type", "doris");
        assertTrue(realtime.checkParameters());

        DataSyncParameters offline = valid();
        ObjectNode source = (ObjectNode) offline.getDefinition().path("source");
        source.put("type", "jdbc");
        source.remove("scan.startup.mode");
        source.put("scan.fetch-size", 1000);
        source.put("scan.split-size", 100000);
        ((ObjectNode) offline.getDefinition().path("sink")).put("type", "doris");
        ((ObjectNode) offline.getDefinition().path("pipeline"))
                .put("execution.runtime-mode", "BATCH");
        assertTrue(offline.checkParameters());
    }

    @Test
    void acceptsBoundedJdbcSourceAndReusesPipelineTransforms() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "jdbc");
        source.remove("scan.startup.mode");
        source.put("scan.fetch-size", 500);
        source.put("scan.split-size", 50000);
        ((ObjectNode) definition.path("pipeline")).put("execution.runtime-mode", "BATCH");
        definition.putArray("transform")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("projection", "id,amount")
                .put("filter", "id > 0")
                .put("primary-keys", "id");

        assertTrue(parameters.checkParameters());

        ((ObjectNode) definition.path("pipeline")).put("execution.runtime-mode", "STREAMING");
        assertFalse(parameters.checkParameters());
    }

    @Test
    void jdbcSourceRejectsDatabasePatternsAndCdcOnlyOptions() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "jdbc");
        source.remove("scan.startup.mode");
        source.put("tables", "src_db.\\.*");
        ((ObjectNode) definition.path("pipeline")).put("execution.runtime-mode", "BATCH");
        ((com.fasterxml.jackson.databind.node.ArrayNode) definition.path("route")).removeAll()
                .addObject()
                .put("source-table", "src_db.\\.*")
                .put("sink-table", "dst_db.<>")
                .put("replace-symbol", "<>");

        assertFalse(parameters.checkParameters());

        source.put("tables", "src_db.orders");
        source.put("scan.incremental.snapshot.chunk.key-column", "src_db.orders:id");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("sink-table", "dst_db.orders");
        assertFalse(parameters.checkParameters());
    }

    @Test
    void acceptsAdditionalFlinkConnectorOptions() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("source"))
                .put("scan.incremental.snapshot.chunk.size", 4096);
        assertTrue(parameters.checkParameters());
    }

    @Test
    void validationDoesNotMutatePipelineDefinition() {
        DataSyncParameters parameters = valid();
        JsonNode definitionBeforeValidation = parameters.getDefinition().deepCopy();

        parameters.validate();

        assertTrue(parameters.getDefinition().equals(definitionBeforeValidation));
        assertTrue(parameters.getDefinition().path("sink").has("exclude.schema.changes"));
    }

    @Test
    void rejectsInlineCredentials() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("source")).put("password", "do-not-save");
        assertFalse(parameters.checkParameters());
        assertThrows(IllegalArgumentException.class, parameters::validate);
    }

    @Test
    void acceptsSchemaChangeConfigurationAndRejectsUnknownTypes() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("pipeline"))
                .put("schema.change.behavior", "try_evolve");
        ((ObjectNode) parameters.getDefinition().path("sink"))
                .putArray("exclude.schema.changes")
                .add("drop.column")
                .add("drop.table")
                .add("truncate.table");
        assertTrue(parameters.checkParameters());

        parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("sink"))
                .putArray("exclude.schema.changes")
                .add("unknown.change");
        assertFalse(parameters.checkParameters());

        parameters = valid();
        ((ObjectNode) parameters.getDefinition()).putArray("transform")
                .addObject().put("projection", "*");
        assertFalse(parameters.checkParameters());
    }

    @Test
    void acceptsNativeTransformAndChunkKeyConfiguration() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ((ObjectNode) definition.path("source"))
                .put("scan.incremental.snapshot.chunk.key-column", "src_db.orders:id");
        definition.putArray("transform")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("primary-keys", "tenant_id,id")
                .put("projection", "*,name AS user_name")
                .put("filter", "id > 0");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void rejectsUnsupportedTransformSettingsAndUnknownChunkKeyTables() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition()).putArray("transform")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("partition-keys", "tenant_id");
        assertFalse(parameters.checkParameters());

        parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("source"))
                .put("scan.incremental.snapshot.chunk.key-column", "src_db.other:id");
        assertFalse(parameters.checkParameters());
    }

    @Test
    void rejectsRouteMismatches() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("route").get(0)).put("source-table", "src_db.other");
        assertFalse(parameters.checkParameters());
    }

    @Test
    void rejectsIncompleteRoutesWhenResolvingMappings() {
        DataSyncParameters parameters = valid();
        ((ObjectNode) parameters.getDefinition().path("route").get(0)).remove("source-table");

        assertThrows(IllegalArgumentException.class, parameters::getTableMappings);
    }

    @Test
    void exposesValidatedSourceAndSinkTableMappings() {
        DataSyncParameters parameters = valid();

        List<TableMapping> mappings = parameters.getTableMappings();

        assertEquals(1, mappings.size());
        assertEquals("src_db.orders", mappings.get(0).getSourceTable());
        assertEquals("dst_db.orders", mappings.get(0).getSinkTable());
        assertFalse(mappings.get(0).isDatabaseScope());
    }

    @Test
    void exposesDatabaseScopeMappingPattern() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ((ObjectNode) definition.path("source")).put("tables", "src_db.\\.*");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.\\.*")
                .put("sink-table", "dst_db.<>")
                .put("replace-symbol", "<>");

        List<TableMapping> mappings = parameters.getTableMappings();

        assertEquals(1, mappings.size());
        assertEquals("src_db.\\.*", mappings.get(0).getSourceTable());
        assertEquals("dst_db.<>", mappings.get(0).getSinkTable());
        assertTrue(mappings.get(0).isDatabaseScope());
    }

    @Test
    void acceptsMultipleOneToOneTableMappings() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ((ObjectNode) definition.path("source")).put(
                "tables", "src_db.orders,src_db.customers");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("sink-table", "dst_db.orders");
        ((com.fasterxml.jackson.databind.node.ArrayNode) definition.path("route"))
                .addObject()
                .put("source-table", "src_db.customers")
                .put("sink-table", "dst_db.customers");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void rejectsDuplicateTargetTableMappings() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ((ObjectNode) definition.path("source")).put(
                "tables", "src_db.orders,src_db.customers");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("sink-table", "dst_db.orders");
        ((com.fasterxml.jackson.databind.node.ArrayNode) definition.path("route"))
                .addObject()
                .put("source-table", "src_db.customers")
                .put("sink-table", "dst_db.orders");

        assertFalse(parameters.checkParameters());
    }

    @Test
    void acceptsOfflineDatabaseScopeWithFixedExplicitTableList() {
        DataSyncParameters parameters = valid();
        ObjectNode definition = (ObjectNode) parameters.getDefinition();
        ObjectNode source = (ObjectNode) definition.path("source");
        source.put("type", "jdbc");
        source.remove("scan.startup.mode");
        source.put("tables", "src_db.orders,src_db.customers");
        ((ObjectNode) definition.path("pipeline")).put("execution.runtime-mode", "BATCH");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("sink-table", "dst_db.orders");
        ((com.fasterxml.jackson.databind.node.ArrayNode) definition.path("route"))
                .addObject()
                .put("source-table", "src_db.customers")
                .put("sink-table", "dst_db.customers");
        parameters.setScope("DATABASE");

        assertTrue(parameters.checkParameters());
    }

    @Test
    void rejectsExplicitScopeThatDoesNotMatchSelectedTables() {
        DataSyncParameters parameters = valid();
        parameters.setScope("MULTI_TABLE");

        assertFalse(parameters.checkParameters());
    }

    static DataSyncParameters valid() {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("type", "mysql");
        source.put("datasource-id", "1");
        source.put("tables", "src_db.orders");
        source.put("scan.startup.mode", "initial");
        Map<String, Object> sink = new LinkedHashMap<>();
        sink.put("type", "jdbc");
        sink.put("datasource-id", "2");
        sink.put("exclude.schema.changes", List.of("drop.column", "truncate.table", "drop.table"));
        Map<String, Object> route = Map.of("source-table", "src_db.orders",
                "sink-table", "dst_db.orders");
        Map<String, Object> flinkConf = new LinkedHashMap<>();
        flinkConf.put("execution.checkpointing.interval", "30s");
        flinkConf.put("execution.checkpointing.num-retained", 3);
        flinkConf.put("execution.checkpointing.externalized-checkpoint-retention", "RETAIN_ON_CANCELLATION");
        flinkConf.put("execution.checkpointing.storage", "filesystem");
        Map<String, Object> pipeline = new LinkedHashMap<>();
        pipeline.put("execution.runtime-mode", "STREAMING");
        pipeline.put("parallelism", 1);
        pipeline.put("schema.change.behavior", "evolve");
        pipeline.put("flink-conf", flinkConf);
        Map<String, Object> definition = new LinkedHashMap<>();
        definition.put("source", source);
        definition.put("sink", sink);
        definition.put("route", List.of(route));
        definition.put("pipeline", pipeline);
        return JSONUtils.parseObject(
                JSONUtils.toJsonString(Map.of("definition", definition)), DataSyncParameters.class);
    }
}
