package io.yak.ops.plugin.task.datasync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.common.utils.PropertyUtils;
import io.yak.ops.plugin.datasource.api.constants.DataSourceConstants;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.api.parameters.resource.ResourceParametersHelper;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.pipeline.SyncCompiler;
import io.yak.ops.spi.enums.DbType;

import org.apache.flink.cdc.cli.parser.YamlPipelineDefinitionParser;
import org.apache.flink.cdc.common.configuration.Configuration;
import org.apache.flink.shaded.jackson2.com.fasterxml.jackson.databind.JsonNode;
import org.apache.flink.shaded.jackson2.com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.flink.shaded.jackson2.com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class DataSyncPipelineBuilderTest {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    @Test
    void buildsNativeFlinkCdcYamlUsingDatasourcePlugin() throws Exception {
        String yaml = new SyncCompiler().runtime(context(), DataSyncParametersTest.valid());
        new YamlPipelineDefinitionParser().parse(yaml, new Configuration());
        JsonNode pipeline = YAML.readTree(yaml);
        assertEquals("mysql", pipeline.path("source").path("type").asText());
        assertEquals("127.0.0.1", pipeline.path("source").path("hostname").asText());
        assertEquals(3306, pipeline.path("source").path("port").asInt());
        assertEquals("cdc_reader", pipeline.path("source").path("username").asText());
        assertEquals("secret_source", pipeline.path("source").path("password").asText());
        assertEquals("jdbc:mysql://127.0.0.1:3307/dst_db", pipeline.path("sink").path("url").asText());
        assertEquals("src_db.orders", pipeline.path("source").path("tables").asText());
        assertEquals("dst_db.orders", pipeline.path("route").get(0).path("sink-table").asText());
        assertEquals("evolve", pipeline.path("pipeline").path("schema.change.behavior").asText());
        assertEquals("30s", pipeline.path("pipeline").path("flink-conf")
                .path("execution.checkpointing.interval").asText());
        assertEquals(3, pipeline.path("pipeline").path("flink-conf")
                .path("execution.checkpointing.num-retained").asInt());
        assertEquals("RETAIN_ON_CANCELLATION", pipeline.path("pipeline").path("flink-conf")
                .path("execution.checkpointing.externalized-checkpoint-retention").asText());
        assertEquals("filesystem", pipeline.path("pipeline").path("flink-conf")
                .path("execution.checkpointing.storage").asText());
        assertEquals("fixed-delay", pipeline.path("pipeline").path("flink-conf")
                .path("restart-strategy.type").asText());
        assertEquals(3, pipeline.path("pipeline").path("flink-conf")
                .path("restart-strategy.fixed-delay.attempts").asInt());
        assertEquals("10s", pipeline.path("pipeline").path("flink-conf")
                .path("restart-strategy.fixed-delay.delay").asText());
        assertTrue(pipeline.path("pipeline").path("flink-conf")
                .path("execution.checkpointing.dir").asText().startsWith("file:"));
        assertEquals("drop.column", pipeline.path("sink").path("exclude.schema.changes").get(0).asText());
        assertFalse(yaml.contains("datasource-id"));
    }

    @Test
    void normalizesRuntimeModeForFlinkWithoutChangingTheStoredSnapshot() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        com.fasterxml.jackson.databind.node.ObjectNode pipeline =
                (com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("pipeline");
        pipeline.put("execution.runtime-mode", " streaming ");
        JsonNode runtime = YAML.readTree(new SyncCompiler().runtime(context(), parameters));
        assertEquals("STREAMING", runtime.path("pipeline").path("execution.runtime-mode").asText());
        assertEquals(" streaming ", pipeline.path("execution.runtime-mode").asText());
    }

    @Test
    void buildsOceanBasePipelineAndRejectsOracleMode() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        ((com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("source"))
                .put("type", "oceanbase");

        String yaml = new SyncCompiler().runtime(oceanBaseContext("mysql"), parameters);
        new YamlPipelineDefinitionParser().parse(yaml, new Configuration());
        JsonNode pipeline = YAML.readTree(yaml);
        assertEquals("oceanbase", pipeline.path("source").path("type").asText());
        assertEquals("127.0.0.1", pipeline.path("source").path("hostname").asText());
        assertEquals(2881, pipeline.path("source").path("port").asInt());
        assertEquals("src_db.orders", pipeline.path("source").path("tables").asText());
        assertEquals("cdc_reader", pipeline.path("source").path("username").asText());
        var factories = java.util.ServiceLoader.load(org.apache.flink.cdc.common.factories.Factory.class)
                .stream().map(java.util.ServiceLoader.Provider::get).toList();
        assertEquals(1L, factories.stream().filter(factory ->
                "oceanbase".equals(factory.identifier())
                        && factory instanceof org.apache.flink.cdc.common.factories.DataSourceFactory).count());
        assertEquals(1L, factories.stream().filter(factory ->
                "oceanbase".equals(factory.identifier())
                        && factory instanceof org.apache.flink.cdc.common.factories.DataSinkFactory).count());
        assertThrows(IllegalArgumentException.class,
                () -> new SyncCompiler().runtime(oceanBaseContext("oracle"), parameters));
    }

    @Test
    void buildsPostgresPipelineWithStableLogicalReplicationSlot() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        com.fasterxml.jackson.databind.node.ObjectNode definition =
                (com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition();
        com.fasterxml.jackson.databind.node.ObjectNode source =
                (com.fasterxml.jackson.databind.node.ObjectNode) definition.path("source");
        source.put("type", "postgres");
        source.put("tables", "src_db.public.orders");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.public.orders")
                .put("sink-table", "dst_db.orders");

        JsonNode pipeline = YAML.readTree(new SyncCompiler().runtime(postgresContext(), parameters));
        new YamlPipelineDefinitionParser().parse(
                new SyncCompiler().runtime(postgresContext(), parameters), new Configuration());

        assertEquals("postgres", pipeline.path("source").path("type").asText());
        assertEquals("127.0.0.1", pipeline.path("source").path("hostname").asText());
        assertEquals(5432, pipeline.path("source").path("port").asInt());
        assertEquals("cdc_reader", pipeline.path("source").path("username").asText());
        assertEquals("secret_source", pipeline.path("source").path("password").asText());
        assertEquals("pgoutput", pipeline.path("source").path("decoding.plugin.name").asText());
        assertEquals("yak_ops_9001_n3aaj8", pipeline.path("source").path("slot.name").asText());
        assertEquals("true", pipeline.path("source").path("table-id.include-database").asText());
        assertEquals("src_db.public.orders", pipeline.path("source").path("tables").asText());
    }

    @Test
    void rejectsDisabledCheckpointingInterval() {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        checkpointConfig(parameters)
                .put("execution.checkpointing.interval", "0s");

        assertThrows(IllegalArgumentException.class,
                () -> new SyncCompiler().runtime(context(), parameters));
    }

    @Test
    void requiresFilesystemBackedCheckpointStorage() {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        checkpointConfig(parameters)
                .put("execution.checkpointing.storage", "jobmanager");

        assertThrows(IllegalArgumentException.class,
                () -> new SyncCompiler().runtime(context(), parameters));
    }

    @Test
    void requiresExternalizedCheckpointRetentionOnCancellation() {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        checkpointConfig(parameters)
                .put("execution.checkpointing.externalized-checkpoint-retention", "DELETE_ON_CANCELLATION");

        assertThrows(IllegalArgumentException.class,
                () -> new SyncCompiler().runtime(context(), parameters));
    }

    @Test
    void migratesLegacyCheckpointDirectoryToTheCurrentFlinkOption() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        checkpointConfig(parameters)
                .put("state.checkpoints.dir", "hdfs://namenode/yak/legacy-checkpoints");

        JsonNode pipeline = YAML.readTree(new SyncCompiler().runtime(context(), parameters));

        assertEquals("hdfs://namenode/yak/legacy-checkpoints", pipeline.path("pipeline").path("flink-conf")
                .path("execution.checkpointing.dir").asText());
        assertTrue(pipeline.path("pipeline").path("flink-conf").get("state.checkpoints.dir") == null);
    }

    @Test
    void raisesCheckpointRetentionBelowTheRecoveryWindow() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        checkpointConfig(parameters)
                .put("execution.checkpointing.num-retained", 1);

        JsonNode pipeline = YAML.readTree(new SyncCompiler().runtime(context(), parameters));

        assertEquals(3, pipeline.path("pipeline").path("flink-conf")
                .path("execution.checkpointing.num-retained").asInt());
    }

    @Test
    void preservesUserCheckpointSettings() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        checkpointConfig(parameters)
                .put("execution.checkpointing.interval", "2min")
                .put("execution.checkpointing.dir", "hdfs://namenode/yak/checkpoints");

        JsonNode pipeline = YAML.readTree(new SyncCompiler().runtime(context(), parameters));

        assertEquals("2min", pipeline.path("pipeline").path("flink-conf")
                .path("execution.checkpointing.interval").asText());
        assertEquals("hdfs://namenode/yak/checkpoints", pipeline.path("pipeline").path("flink-conf")
                .path("execution.checkpointing.dir").asText());
    }

    @Test
    void preservesConfiguredRestartAttemptsAndDelay() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        checkpointConfig(parameters)
                .put("restart-strategy.fixed-delay.attempts", 5)
                .put("restart-strategy.fixed-delay.delay", "20s");

        JsonNode pipeline = YAML.readTree(new SyncCompiler().runtime(context(), parameters));
        JsonNode flinkConf = pipeline.path("pipeline").path("flink-conf");

        assertEquals("fixed-delay", flinkConf.path("restart-strategy.type").asText());
        assertEquals(5, flinkConf.path("restart-strategy.fixed-delay.attempts").asInt());
        assertEquals("20s", flinkConf.path("restart-strategy.fixed-delay.delay").asText());
    }

    @Test
    void rejectsRestartAttemptsOutsideSupportedRange() {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        checkpointConfig(parameters).put("restart-strategy.fixed-delay.attempts", 101);

        assertThrows(IllegalArgumentException.class,
                () -> new SyncCompiler().runtime(context(), parameters));
    }

    @Test
    void rejectsInvalidRestartDelay() {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        checkpointConfig(parameters).put("restart-strategy.fixed-delay.delay", "0s");

        assertThrows(IllegalArgumentException.class,
                () -> new SyncCompiler().runtime(context(), parameters));
    }

    @Test
    void preservesTransformAndChunkKeyInRuntimeYaml() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        com.fasterxml.jackson.databind.node.ObjectNode definition =
                (com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition();
        ((com.fasterxml.jackson.databind.node.ObjectNode) definition.path("source"))
                .put("scan.incremental.snapshot.chunk.key-column", "src_db.orders:id");
        definition.putArray("transform")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("primary-keys", "tenant_id,id")
                .put("projection", "*,name AS user_name")
                .put("filter", "id > 0");

        String yaml = new SyncCompiler().runtime(context(), parameters);
        new YamlPipelineDefinitionParser().parse(yaml, new Configuration());
        JsonNode pipeline = YAML.readTree(yaml);

        assertEquals("src_db.orders:id",
                pipeline.path("source")
                        .path("scan.incremental.snapshot.chunk.key-column")
                        .asText());
        assertEquals("tenant_id,id",
                pipeline.path("transform").get(0).path("primary-keys").asText());
        assertEquals("*,name AS user_name",
                pipeline.path("transform").get(0).path("projection").asText());
        assertEquals("id > 0",
                pipeline.path("transform").get(0).path("filter").asText());
    }

    @Test
    void preservesMultipleTableMappingsInRuntimeYaml() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        com.fasterxml.jackson.databind.node.ObjectNode definition =
                (com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition();
        ((com.fasterxml.jackson.databind.node.ObjectNode) definition.path("source"))
                .put("tables", "src_db.orders,src_db.customers");
        definition.putArray("route")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("sink-table", "dst_db.orders");
        ((com.fasterxml.jackson.databind.node.ArrayNode) definition.path("route"))
                .addObject()
                .put("source-table", "src_db.customers")
                .put("sink-table", "dst_db.customers");

        String yaml = new SyncCompiler().runtime(context(), parameters);
        new YamlPipelineDefinitionParser().parse(yaml, new Configuration());
        JsonNode pipeline = YAML.readTree(yaml);

        assertEquals("src_db.orders,src_db.customers",
                pipeline.path("source").path("tables").asText());
        assertEquals(2, pipeline.path("route").size());
        assertEquals("dst_db.customers",
                pipeline.path("route").get(1).path("sink-table").asText());
    }

    @Test
    void datasourceUrlPropertiesComeFromRegisteredProcessor() throws Exception {
        TaskExecutionContext ctx = context();
        DataSourceParameters target = (DataSourceParameters) ctx.getResourceParametersHelper()
                .getResourceParameters(ResourceType.DATASOURCE, 2);
        target.setConnectionParams(JSONUtils.toJsonString(java.util.Map.of(
                "jdbcUrl", "jdbc:mysql://127.0.0.1:3307/dst_db",
                "user", "writer", "password", "secret_target",
                "other", java.util.Map.of("useUnicode", "true"))));
        JsonNode pipeline = YAML.readTree(new SyncCompiler().runtime(ctx, DataSyncParametersTest.valid()));
        assertTrue(pipeline.path("sink").path("url").asText().contains("useUnicode=true"));
    }

    @Test
    void buildsPostgresJdbcSinkWithPostgresDriverFromDatasourceConfiguration() throws Exception {
        TaskExecutionContext ctx = context();
        DataSourceParameters target = (DataSourceParameters) ctx.getResourceParametersHelper()
                .getResourceParameters(ResourceType.DATASOURCE, 2);
        target.setType(DbType.POSTGRESQL);
        target.setConnectionParams(JSONUtils.toJsonString(java.util.Map.of(
                "jdbcUrl", "jdbc:postgresql://127.0.0.1:5432/dst_db",
                "database", "dst_db",
                "user", "writer",
                "password", "secret_target")));
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        ((com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition())
                .putArray("route")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("sink-table", "dst_db.sales.orders");

        String yaml = new SyncCompiler().runtime(ctx, parameters);
        new YamlPipelineDefinitionParser().parse(yaml, new Configuration());
        JsonNode sink = YAML.readTree(yaml).path("sink");

        assertEquals("jdbc:postgresql://127.0.0.1:5432/dst_db", sink.path("url").asText());
        assertEquals("org.postgresql.Driver", sink.path("driver-class-name").asText());
        assertEquals("dst_db.sales.orders", YAML.readTree(yaml)
                .path("route").get(0).path("sink-table").asText());
    }

    @Test
    void rejectsSchemaQualifiedRouteForNonPostgresJdbcTarget() {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        ((com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition())
                .putArray("route")
                .addObject()
                .put("source-table", "src_db.orders")
                .put("sink-table", "dst_db.sales.orders");

        assertThrows(
                IllegalArgumentException.class,
                () -> new SyncCompiler().runtime(context(), parameters));
    }

    @Test
    void buildsDorisStreamingSinkFromDatasourceConfiguration() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        ((com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("sink"))
                .put("type", "doris");

        JsonNode pipeline = YAML.readTree(
                new SyncCompiler().runtime(dorisContext(), parameters));
        new YamlPipelineDefinitionParser().parse(
                new SyncCompiler().runtime(dorisContext(), parameters), new Configuration());

        JsonNode sink = pipeline.path("sink");
        assertEquals("doris", sink.path("type").asText());
        assertEquals("doris-fe:8030,doris-fe-2:8030", sink.path("fenodes").asText());
        assertEquals("writer", sink.path("username").asText());
        assertEquals("secret_target", sink.path("password").asText());
        assertEquals("jdbc:mysql:loadbalance://doris-fe:9030,doris-fe-2:9030/dst_db",
                sink.path("jdbc-url").asText());
        assertFalse(sink.path("auto-redirect").asBoolean());
        assertEquals("UTF-8", sink.path("charset-encoding").asText());
        assertEquals(1, sink.path("table.create.properties.replication_num").asInt());
        assertFalse(sink.path("sink.enable.batch-mode").asBoolean());
        assertFalse(pipeline.toString().contains("datasource-id"));
    }

    @Test
    void preservesExplicitDorisSinkOptions() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        com.fasterxml.jackson.databind.node.ObjectNode sink =
                (com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("sink");
        sink.put("type", "doris");
        sink.put("auto-redirect", true);
        sink.put("charset-encoding", "GB18030");

        JsonNode pipeline = YAML.readTree(new SyncCompiler().runtime(dorisContext(), parameters));
        JsonNode configuredSink = pipeline.path("sink");
        assertTrue(configuredSink.path("auto-redirect").asBoolean());
        assertEquals("GB18030", configuredSink.path("charset-encoding").asText());
        assertEquals("writer", configuredSink.path("username").asText());
    }

    @Test
    void forwardsDorisReplicationNumberToAutomaticTableCreation() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        com.fasterxml.jackson.databind.node.ObjectNode sink =
                (com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("sink");
        sink.put("type", "doris");
        sink.put("table.create.properties.replication_num", 1);

        String definition = new SyncCompiler().runtime(dorisContext(), parameters);
        new YamlPipelineDefinitionParser().parse(definition, new Configuration());
        JsonNode pipeline = YAML.readTree(definition);
        assertEquals(1, pipeline.path("sink")
                .path("table.create.properties.replication_num").asInt());
    }

    @Test
    void usesConfiguredDorisFeHttpPort() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        ((com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("sink"))
                .put("type", "doris");

        JsonNode pipeline = YAML.readTree(
                new SyncCompiler().runtime(dorisContext(18030), parameters));
        assertEquals("doris-fe:18030,doris-fe-2:18030",
                pipeline.path("sink").path("fenodes").asText());
    }

    @Test
    void selectsDorisBatchSinkForOfflinePipelines() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        com.fasterxml.jackson.databind.node.ObjectNode source =
                (com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("source");
        source.put("type", "jdbc");
        source.remove("scan.startup.mode");
        source.put("scan.fetch-size", 1000);
        source.put("scan.split-size", 100000);
        ((com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("sink"))
                .put("type", "doris");
        ((com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("pipeline"))
                .put("execution.runtime-mode", "BATCH");

        String yaml = new SyncCompiler().runtime(dorisContext(), parameters);
        new YamlPipelineDefinitionParser().parse(yaml, new Configuration());
        JsonNode pipeline = YAML.readTree(yaml);
        assertTrue(pipeline.path("sink").path("sink.enable.batch-mode").asBoolean());
        assertEquals("ignore", pipeline.path("pipeline").path("schema.change.behavior").asText());
        assertTrue(pipeline.path("sink").path("exclude.schema.changes").isMissingNode());
        assertTrue(pipeline.path("pipeline").get("flink-conf") == null);
    }

    @Test
    void advertisesDorisWhenItsSinkProviderIsInstalled() {
        assertTrue(new ConnectorRegistry().supportedSinkTypes().contains("DORIS"));
    }

    @Test
    void decryptsCredentialsThroughDatasourceFacility() throws Exception {
        try (MockedStatic<PropertyUtils> properties = Mockito.mockStatic(PropertyUtils.class)) {
            properties.when(() -> PropertyUtils.getBoolean(
                    DataSourceConstants.DATASOURCE_ENCRYPTION_ENABLE, false)).thenReturn(true);
            properties.when(() -> PropertyUtils.getString(
                    DataSourceConstants.DATASOURCE_ENCRYPTION_SALT,
                    DataSourceConstants.DATASOURCE_ENCRYPTION_SALT_DEFAULT)).thenReturn("test-salt");
            TaskExecutionContext ctx = context(PasswordUtils.encodePassword("secret_source"),
                    PasswordUtils.encodePassword("secret_target"));
            JsonNode pipeline = YAML.readTree(
                    new SyncCompiler().runtime(ctx, DataSyncParametersTest.valid()));
            assertEquals("secret_source", pipeline.path("source").path("password").asText());
            assertEquals("secret_target", pipeline.path("sink").path("password").asText());
        }
    }

    @Test
    void rangeChangesForDifferentTaskInstances() throws Exception {
        TaskExecutionContext firstContext = context();
        TaskExecutionContext nextContext = context();
        nextContext.setTaskInstanceId(42);
        String first = YAML.readTree(new SyncCompiler().runtime(
                firstContext, DataSyncParametersTest.valid())).path("source").path("server-id").asText();
        String next = YAML.readTree(new SyncCompiler().runtime(
                nextContext, DataSyncParametersTest.valid())).path("source").path("server-id").asText();
        assertFalse(first.equals(next));
    }

    @Test
    void serverIdRangeReservesReaderAndBinlogSlots() throws Exception {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        ((com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("pipeline"))
                .put("parallelism", 2);
        JsonNode tree = YAML.readTree(new SyncCompiler().runtime(context(), parameters));
        String[] range = tree.path("source").path("server-id").asText().split("-");
        assertEquals(2, range.length);
        assertEquals(Long.parseLong(range[0]) + 2, Long.parseLong(range[1]));
    }

    private static com.fasterxml.jackson.databind.node.ObjectNode checkpointConfig(
            DataSyncParameters parameters) {
        com.fasterxml.jackson.databind.node.ObjectNode config =
                ((com.fasterxml.jackson.databind.node.ObjectNode) parameters.getDefinition().path("pipeline"))
                        .putObject("flink-conf");
        config.put("execution.checkpointing.interval", "30s");
        config.put("execution.checkpointing.num-retained", 3);
        config.put("execution.checkpointing.externalized-checkpoint-retention", "RETAIN_ON_CANCELLATION");
        config.put("execution.checkpointing.storage", "filesystem");
        return config;
    }

    private static TaskExecutionContext context() {
        return context("secret_source", "secret_target");
    }

    private static TaskExecutionContext dorisContext() {
        return dorisContext(null);
    }

    private static TaskExecutionContext dorisContext(Integer httpPort) {
        TaskExecutionContext context = context();
        DataSourceParameters target = (DataSourceParameters) context.getResourceParametersHelper()
                .getResourceParameters(ResourceType.DATASOURCE, 2);
        target.setType(DbType.DORIS);
        java.util.Map<String, Object> connectionParams = new java.util.LinkedHashMap<>();
        connectionParams.put("address", "jdbc:mysql:loadbalance://doris-fe:9030,doris-fe-2:9030");
        connectionParams.put("jdbcUrl", "jdbc:mysql:loadbalance://doris-fe:9030,doris-fe-2:9030/dst_db");
        connectionParams.put("database", "dst_db");
        connectionParams.put("user", "writer");
        connectionParams.put("password", "secret_target");
        if (httpPort != null) {
            connectionParams.put("httpPort", httpPort);
        }
        target.setConnectionParams(JSONUtils.toJsonString(connectionParams));
        return context;
    }


    private static TaskExecutionContext oceanBaseContext(String mode) {
        ResourceParametersHelper helper = new ResourceParametersHelper();
        DataSourceParameters source = new DataSourceParameters();
        source.setType(DbType.OCEANBASE);
        source.setConnectionParams(JSONUtils.toJsonString(java.util.Map.of(
                "jdbcUrl", "jdbc:oceanbase://127.0.0.1:2881/src_db",
                "user", "cdc_reader",
                "password", "secret_source",
                "database", "src_db",
                "compatibleMode", mode)));
        helper.put(ResourceType.DATASOURCE, 1, source);
        helper.put(ResourceType.DATASOURCE, 2,
                datasource("jdbc:mysql://127.0.0.1:3307/dst_db", "writer", "secret_target"));
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskName("oceanbase_sync");
        context.setTaskInstanceId(41);
        context.setResourceParametersHelper(helper);
        return context;
    }

    private static TaskExecutionContext postgresContext() {
        ResourceParametersHelper helper = new ResourceParametersHelper();
        DataSourceParameters source = new DataSourceParameters();
        source.setType(DbType.POSTGRESQL);
        source.setConnectionParams(JSONUtils.toJsonString(java.util.Map.of(
                "jdbcUrl", "jdbc:postgresql://127.0.0.1:5432/src_db",
                "user", "cdc_reader",
                "password", "secret_source",
                "database", "src_db")));
        helper.put(ResourceType.DATASOURCE, 1, source);
        helper.put(ResourceType.DATASOURCE, 2,
                datasource("jdbc:mysql://127.0.0.1:3307/dst_db", "writer", "secret_target"));
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskName("postgres_sync");
        context.setTaskInstanceId(41);
        context.setWorkflowDefinitionCode(9001L);
        context.setResourceParametersHelper(helper);
        return context;
    }

    private static TaskExecutionContext context(String sourcePassword, String targetPassword) {
        ResourceParametersHelper helper = new ResourceParametersHelper();
        helper.put(ResourceType.DATASOURCE, 1,
                datasource("jdbc:mysql://127.0.0.1:3306/src_db", "cdc_reader", sourcePassword));
        helper.put(ResourceType.DATASOURCE, 2,
                datasource("jdbc:mysql://127.0.0.1:3307/dst_db", "writer", targetPassword));
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskName("order_sync");
        context.setTaskInstanceId(41);
        context.setResourceParametersHelper(helper);
        return context;
    }

    private static DataSourceParameters datasource(String url, String user, String password) {
        DataSourceParameters parameters = new DataSourceParameters();
        parameters.setType(DbType.MYSQL);
        parameters.setConnectionParams(JSONUtils.toJsonString(java.util.Map.of(
                "jdbcUrl", url, "user", user, "password", password)));
        return parameters;
    }
}
