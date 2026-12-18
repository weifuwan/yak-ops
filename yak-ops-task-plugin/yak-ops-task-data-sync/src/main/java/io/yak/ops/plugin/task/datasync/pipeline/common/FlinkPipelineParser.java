package io.yak.ops.plugin.task.datasync.pipeline.common;

import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.common.utils.JSONUtils;

import org.apache.flink.cdc.cli.parser.YamlPipelineDefinitionParser;
import org.apache.flink.cdc.common.configuration.Configuration;
import org.apache.flink.cdc.composer.definition.PipelineDef;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Owns parsing of the native Flink CDC Pipeline definition. */
public final class FlinkPipelineParser {

    public PipelineDef parse(String pipelineDefinition) throws Exception {
        return new YamlPipelineDefinitionParser().parse(pipelineDefinition, new Configuration());
    }

    public ObjectNode normalize(ObjectNode definition) {
        if (!ConnectorRegistry.installed().sourceProfile(
                definition.path("source").path("type").asText()).supportsSchemaEvolution()) {
            ((ObjectNode) definition.path("pipeline")).put("schema.change.behavior", "ignore");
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
