package io.yak.ops.plugin.task.datasync.mapping;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/** Resolves validated table routes into immutable source-to-sink mappings. */
public final class TableMappingResolver {

    public List<TableMapping> resolve(JsonNode definition) {
        if (definition == null || !definition.isObject()) {
            throw new IllegalArgumentException("definition: object required");
        }
        JsonNode routes = definition.path("route");
        if (!routes.isArray()) {
            throw new IllegalArgumentException("route: array required");
        }

        List<TableMapping> mappings = new ArrayList<>(routes.size());
        for (int index = 0; index < routes.size(); index++) {
            JsonNode route = routes.path(index);
            if (!route.isObject()) {
                throw new IllegalArgumentException("route[" + index + "]: object required");
            }
            JsonNode sourceNode = route.path("source-table");
            JsonNode sinkNode = route.path("sink-table");
            if (!sourceNode.isTextual() || sourceNode.asText().trim().isEmpty()
                    || !sinkNode.isTextual() || sinkNode.asText().trim().isEmpty()) {
                throw new IllegalArgumentException(
                        "route[" + index + "]: non-empty source-table and sink-table are required");
            }

            String source = sourceNode.asText();
            String sink = sinkNode.asText();
            boolean schemaScope = isPostgresDatabaseRoute(source, sink);
            boolean databaseScope = schemaScope
                    || (source.endsWith(".\\.*") && sink.endsWith(".<>"));
            mappings.add(TableMapping.builder()
                    .sourceTable(source)
                    .sinkTable(sink)
                    .databaseScope(databaseScope)
                    .schemaScope(schemaScope)
                    .build());
        }
        return mappings;
    }

    private static boolean isPostgresDatabaseRoute(String source, String sink) {
        String[] sourceParts = source.split("\\.", -1);
        return sourceParts.length == 3
                && sourceParts[1].equals("(.*)")
                && sourceParts[2].equals("(.*)")
                && (sink.matches("[A-Za-z0-9_$-]+_\\$1\\.\\$2")
                        || sink.matches("[A-Za-z0-9_$-]+\\.\\$1\\.\\$2"));
    }
}
