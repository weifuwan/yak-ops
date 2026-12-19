package io.yak.ops.plugin.task.datasync.pipeline.common;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;

import org.apache.flink.cdc.cli.parser.YamlPipelineDefinitionParser;
import org.apache.flink.cdc.common.configuration.Configuration;
import org.apache.flink.cdc.common.pipeline.PipelineOptions;
import org.apache.flink.cdc.common.pipeline.SchemaChangeBehavior;
import org.apache.flink.cdc.composer.definition.PipelineDef;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Owns parsing of the native Flink CDC Pipeline definition. */
public final class FlinkPipelineParser {

    public PipelineDef parse(String pipelineDefinition) throws Exception {
        return new YamlPipelineDefinitionParser().parse(pipelineDefinition, new Configuration());
    }

    public ObjectNode normalize(ObjectNode definition) {
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");
        pipeline.put(PipelineOptions.PIPELINE_EXECUTION_RUNTIME_MODE.key(), ExecutionMode.fromPipeline(pipeline).name());
        if (!ConnectorRegistry.installed().sourceProfile(
                definition.path("source").path("type").asText()).supportsSchemaEvolution()) {
            pipeline.put(PipelineOptions.PIPELINE_SCHEMA_CHANGE_BEHAVIOR.key(),
                    SchemaChangeBehavior.IGNORE.name().toLowerCase(java.util.Locale.ROOT));
            ((ObjectNode) definition.path("sink")).remove("exclude.schema.changes");
        }
        return definition;
    }

    public void validate(JsonNode definition) {
        try {
            if (definition == null || !definition.isObject()) {
                throw new IllegalArgumentException("definition: object required");
            }
            ObjectNode flinkDefinition = (ObjectNode) definition.deepCopy();
            normalize(flinkDefinition);
            parse(JSONUtils.toJsonString(flinkDefinition));
        } catch (Exception exception) {
            String reason = exception.getMessage();
            if (reason == null || reason.trim().isEmpty()) {
                throw new IllegalArgumentException("Invalid Flink CDC Pipeline YAML", exception);
            }
            throw new IllegalArgumentException("Invalid Flink CDC Pipeline YAML: " + reason, exception);
        }
    }
}
