package io.yak.ops.plugin.task.datasync.pipeline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A configured source and sink table route, including database-wide CDC patterns. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TableMapping {

    private String sourceTable;

    private String sinkTable;

    @Builder.Default
    private boolean databaseScope = false;

    @Builder.Default
    private boolean schemaScope = false;

    public static List<TableMapping> fromDefinition(JsonNode definition) {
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

    public boolean matchesSourceTable(String actualTable) {
        if (schemaScope) {
            String[] parts = split(actualTable);
            return parts.length == 3
                    && normalize(parts[0]).equals(normalize(sourceDatabase(sourceTable)));
        }
        return databaseScope
                ? matchesDatabasePattern(actualTable, sourceTable, ".\\.*")
                : sameTable(actualTable, sourceTable);
    }

    public boolean matchesSinkTable(String actualTable) {
        if (schemaScope) {
            String[] parts = split(actualTable);
            return parts.length == 2
                    && normalize(parts[0]).startsWith(normalize(sinkDatabasePrefix(sinkTable)) + "_");
        }
        return databaseScope
                ? matchesDatabasePattern(actualTable, sinkTable, ".<>")
                : sameTable(actualTable, sinkTable);
    }

    public String resolveSinkTable(String actualSourceTable) {
        if (schemaScope) {
            String[] parts = split(actualSourceTable);
            if (parts.length != 3) {
                return sinkTable;
            }
            return sinkDatabasePrefix(sinkTable) + "_" + parts[1] + "." + parts[2];
        }
        if (!databaseScope) {
            return sinkTable;
        }
        return databaseName(sinkTable, ".<>") + "." + tableName(actualSourceTable);
    }

    public String resolveSourceTable(String actualSinkTable) {
        if (schemaScope) {
            String[] parts = split(actualSinkTable);
            String prefix = sinkDatabasePrefix(sinkTable);
            if (parts.length != 2 || !normalize(parts[0]).startsWith(normalize(prefix) + "_")) {
                return sourceTable;
            }
            String schema = parts[0].substring(prefix.length() + 1);
            if (schema.isEmpty()) {
                return sourceTable;
            }
            return sourceDatabase(sourceTable) + "." + schema + "." + parts[1];
        }
        if (!databaseScope) {
            return sourceTable;
        }
        return databaseName(sourceTable, ".\\.*") + "." + tableName(actualSinkTable);
    }

    private static boolean isPostgresDatabaseRoute(String source, String sink) {
        String[] sourceParts = split(source);
        return sourceParts.length == 3
                && sourceParts[1].equals("(.*)")
                && sourceParts[2].equals("(.*)")
                && sink.matches("[A-Za-z0-9_$-]+_\\$1\\.\\$2");
    }

    private static boolean matchesDatabasePattern(String actualTable, String pattern, String suffix) {
        if (actualTable == null || pattern == null || !pattern.endsWith(suffix)) {
            return false;
        }
        String database = normalize(databaseName(pattern, suffix));
        String actual = normalize(actualTable);
        return actual.startsWith(database + ".") || actual.contains("." + database + ".");
    }

    private static String databaseName(String pattern, String suffix) {
        return pattern.substring(0, pattern.length() - suffix.length());
    }

    private static String sourceDatabase(String pattern) {
        int separator = pattern.indexOf('.');
        return separator < 0 ? pattern : pattern.substring(0, separator);
    }

    private static String sinkDatabasePrefix(String pattern) {
        int separator = pattern.indexOf('.');
        String databasePattern = separator < 0 ? pattern : pattern.substring(0, separator);
        String capture = "_$1";
        return databasePattern.endsWith(capture)
                ? databasePattern.substring(0, databasePattern.length() - capture.length())
                : databasePattern;
    }

    private static String tableName(String tablePath) {
        if (tablePath == null) {
            return "";
        }
        int separator = tablePath.lastIndexOf('.');
        return separator < 0 ? tablePath : tablePath.substring(separator + 1);
    }

    private static String[] split(String value) {
        return value == null ? new String[0] : value.split("\\.", -1);
    }

    private static boolean sameTable(String actual, String configured) {
        if (actual == null || configured == null) {
            return false;
        }
        String normalizedActual = normalize(actual);
        String normalizedConfigured = normalize(configured);
        return normalizedActual.equals(normalizedConfigured)
                || normalizedActual.endsWith("." + normalizedConfigured);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
