package io.yak.ops.plugin.task.datasync.mapping;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/** Resolves table route definitions into reusable source-to-sink mappings. */
public final class TableMappingResolver {

        public List<TableMapping> resolve(JsonNode definition) {
            JsonNode routes = definition == null ? null : definition.path("route");
            if (routes == null || !routes.isArray()) {
                return Collections.emptyList();
            }
    
            List<TableMapping> mappings = new ArrayList<>();
            for (JsonNode route : routes) {
                String source = route.path("source-table").asText();
                String sink = route.path("sink-table").asText();
                if (source.trim().isEmpty() || sink.trim().isEmpty()) {
                    continue;
                }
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
}
