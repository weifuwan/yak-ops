package io.yak.ops.plugin.task.datasync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;
import io.yak.ops.plugin.task.datasync.pipeline.SyncCompiler;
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
        SyncCompiler compiler = new SyncCompiler(registry);
        java.util.function.IntFunction<DataSourceParameters> resolve = id -> {
            if (id == 1) return from;
            return to;
        };
        ObjectNode compiled = (ObjectNode) compiler.compile(request, resolve).parameters();
        assertEquals("sales.biz.orders", compiled.at("/definition/source/tables").asText());
        assertEquals("archive.orders_copy", compiled.at("/definition/route/0/sink-table").asText());
        assertEquals("id", compiled.at("/intent/tables/0/primary-keys").asText());
        assertEquals(8, compiled.at("/definition/pipeline/parallelism").asInt());
        assertFalse(compiled.path("definition").has("ignored"));
        compiled.remove("intent");
        assertEquals(2, compiler.restore(compiled, resolve).upgrade(request.scope())
                .at("/intent/version").asInt());
        ((ObjectNode) compiled.at("/definition/pipeline")).put("name", "legacy-pipeline");
        assertFalse(compiler.restore(compiled, resolve).upgrade(request.scope()).has("intent"));
        ((ObjectNode) compiled.path("definition")).put("custom", true);
        assertThrows(IllegalArgumentException.class, () -> compiler.restore(compiled, resolve));
        from.setConnectionParams("{\"database\":\"sales\"}");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(request, resolve));
    }
}
