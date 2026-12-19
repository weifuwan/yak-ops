package io.yak.ops.plugin.task.datasync.definition;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Scope;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineValidator;

import java.util.Arrays;

import com.fasterxml.jackson.databind.JsonNode;

/** Reads persisted pipeline metadata without resolving live datasource connections. */
public final class SyncSnapshot {

    private final JsonNode parameters;
    private final JsonNode source;

    public SyncSnapshot(JsonNode parameters) {
        if (parameters == null || !parameters.isObject()) {
            throw new IllegalArgumentException("parameters");
        }
        this.parameters = parameters;
        this.source = parameters.path("definition").path("source");
    }

    public ExecutionMode executionMode() {
        return ExecutionMode.fromPipeline(parameters.path("definition").path("pipeline"));
    }

    public Scope scope() {
        JsonNode explicit = parameters.get("scope");
        if (explicit != null && !explicit.isNull()) {
            return Scope.valueOf(explicit.asText());
        }
        String[] tables = Arrays.stream(source.path("tables").asText().split(","))
                .map(String::trim).filter(value -> !value.isEmpty()).toArray(String[]::new);
        if (tables.length == 0) {
            throw new IllegalArgumentException("source.tables");
        }
        if (tables.length > 1) {
            return Scope.MULTI_TABLE;
        }
        if (tables[0].endsWith(".\\.*")) {
            return Scope.DATABASE;
        }
        return Scope.SINGLE_TABLE;
    }

    public String sourceType() {
        return source.path("type").asText();
    }

    public int sourceId() {
        return PipelineValidator.datasourceId(source);
    }

    public String sourceDatabase() {
        return sourceDatabase(source);
    }

    public static String sourceDatabase(JsonNode source) {
        String tables = source.path("tables").asText().trim();
        int separator = tables.indexOf('.');
        if (separator <= 0) {
            return "";
        }
        return tables.substring(0, separator);
    }

    public boolean sameSource(SyncSnapshot other) {
        return sourceType().equalsIgnoreCase(other.sourceType())
                && source.path("datasource-id").equals(other.source.path("datasource-id"))
                && sourceDatabase().equals(other.sourceDatabase());
    }
}
