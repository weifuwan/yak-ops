package io.yak.ops.plugin.task.datasync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.definition.LegacySyncDefinition;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineBuilder;
import io.yak.ops.plugin.task.datasync.planner.SyncPlanner;
import io.yak.ops.spi.enums.DbType;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class SyncPlannerTest {

    @Test
    void resolvesConfiguredSchemaAndUpgradesOnlyLosslessSnapshots() throws Exception {
        ConnectorRegistry registry = ConnectorRegistry.installed();
        SyncDefinition request = new ObjectMapper().readValue("""
                {"scope":"SINGLE_TABLE","definition":{"ignored":true},"intent":{
                  "version":2,"mode":"REALTIME","strategy":"FULL_INCREMENTAL",
                  "source":{"type":"postgres","datasourceId":"1","options":{}},
                  "sink":{"type":"jdbc","datasourceId":"2","options":{}},
                  "tables":[{"source":{"table":"orders"},"target":"orders_copy","primary-keys":"id"}],
                  "excludeTables":[],"schema":{},"execution":{"parallelism":8}}}
                """, SyncDefinition.class);
        DataSourceParameters from = new DataSourceParameters();
        from.setType(DbType.POSTGRESQL);
        from.setConnectionParams("{\"database\":\"sales\",\"schema\":\"biz\"}");
        DataSourceParameters to = new DataSourceParameters();
        to.setType(DbType.MYSQL);
        to.setConnectionParams("{\"database\":\"archive\"}");
        SyncPlanner planner = new SyncPlanner(registry);
        ObjectNode compiled = new PipelineBuilder(registry).build(planner.plan(request, from, to));
        assertEquals("sales.biz.orders", compiled.at("/definition/source/tables").asText());
        assertEquals("archive.orders_copy", compiled.at("/definition/route/0/sink-table").asText());
        assertEquals("id", compiled.at("/intent/tables/0/primary-keys").asText());
        assertEquals(8, compiled.at("/definition/pipeline/parallelism").asInt());
        assertFalse(compiled.path("definition").has("ignored"));
        compiled.remove("intent");
        assertEquals(2, LegacySyncDefinition.upgrade(compiled, request.scope(), registry, from, to)
                .at("/intent/version").asInt());
        ((ObjectNode) compiled.path("definition")).put("custom", true);
        assertFalse(LegacySyncDefinition.upgrade(compiled, request.scope(), registry, from, to).has("intent"));
        from.setConnectionParams("{\"database\":\"sales\"}");
        assertThrows(IllegalArgumentException.class, () -> planner.plan(request, from, to));
    }
}
