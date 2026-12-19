package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.definition.LegacySyncDefinition;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;
import io.yak.ops.plugin.task.datasync.definition.SyncSnapshot;
import io.yak.ops.plugin.task.datasync.planner.SyncPlanner;

import java.util.function.IntFunction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** The only entry for planning new intent or validating a previously compiled snapshot. */
public final class SyncCompiler {
    private final ConnectorRegistry registry;
    private final SyncPlanner planner;
    private final PipelineBuilder builder;
    private final PipelineValidator validator = new PipelineValidator();

    public SyncCompiler() {
        this(ConnectorRegistry.installed());
    }

    public SyncCompiler(ConnectorRegistry registry) {
        this.registry = registry;
        planner = new SyncPlanner(registry);
        builder = new PipelineBuilder(registry);
    }

    public Compiled compile(SyncDefinition request, IntFunction<DataSourceParameters> resolve) {
        if (request == null) throw new IllegalArgumentException("parameters");
        if (request.intent() == null) return restore(request.toParameters(), resolve);
        int sourceId = id(request.intent().source());
        int sinkId = id(request.intent().sink());
        return compile(request, resolve.apply(sourceId), resolve.apply(sinkId));
    }

    private Compiled compile(SyncDefinition request, DataSourceParameters source, DataSourceParameters sink) {
        JsonNode parameters = builder.build(planner.plan(request, source, sink));
        validate(parameters);
        return new Compiled(parameters, source, sink);
    }

    public Compiled restore(JsonNode parameters, IntFunction<DataSourceParameters> resolve) {
        validate(parameters);
        JsonNode definition = parameters.path("definition");
        return new Compiled(parameters,
                resolve.apply(PipelineValidator.datasourceId(definition.path("source"))),
                resolve.apply(PipelineValidator.datasourceId(definition.path("sink"))));
    }

    public String runtime(TaskExecutionContext context, DataSyncParameters task) {
        ObjectNode snapshot = JsonNodeFactory.instance.objectNode();
        snapshot.set("definition", task.getDefinition());
        snapshot.put("scope", task.getScope());
        Compiled compiled = restore(snapshot, id -> {
            DataSourceParameters resource = (DataSourceParameters) context.getResourceParametersHelper()
                    .getResourceParameters(ResourceType.DATASOURCE, id);
            if (resource == null) {
                throw new IllegalArgumentException("Datasource not available in task context: " + id);
            }
            return resource;
        });
        return builder.runtime(context, compiled.parameters.path("definition"), compiled.source, compiled.sink);
    }

    private void validate(JsonNode parameters) {
        if (parameters == null || !parameters.isObject()) throw new IllegalArgumentException("parameters");
        validator.validate(parameters.get("definition"), parameters.path("scope").asText(null));
    }

    private static int id(SyncDefinition.Endpoint endpoint) {
        if (endpoint == null || endpoint.datasourceId() == null || !endpoint.datasourceId().matches("[1-9][0-9]*")) {
            throw new IllegalArgumentException("请选择有效的数据源");
        }
        return Integer.parseInt(endpoint.datasourceId());
    }

    public final class Compiled {
        private final JsonNode parameters;
        private final SyncSnapshot snapshot;
        private final DataSourceParameters source;
        private final DataSourceParameters sink;

        private Compiled(JsonNode parameters, DataSourceParameters source, DataSourceParameters sink) {
            builder.validateTarget(parameters.path("definition"), source, sink);
            this.parameters = parameters.deepCopy();
            this.snapshot = new SyncSnapshot(this.parameters);
            this.source = source;
            this.sink = sink;
        }

        public SyncSnapshot snapshot() {
            return snapshot;
        }

        public TaskExecuteType taskExecuteType() {
            return snapshot.executionMode().taskType();
        }

        public JsonNode parameters() {
            return parameters.deepCopy();
        }

        public String preview() {
            return builder.preview(parameters.path("definition"), source, sink);
        }

        public JsonNode upgrade(SyncDefinition.Scope scope) {
            SyncDefinition candidate = LegacySyncDefinition.read(parameters, scope, registry, source);
            JsonNode rebuilt = compile(candidate, source, sink).parameters();
            if (parameters.path("definition").equals(rebuilt.path("definition"))) {
                return rebuilt;
            }
            return parameters();
        }
    }
}
