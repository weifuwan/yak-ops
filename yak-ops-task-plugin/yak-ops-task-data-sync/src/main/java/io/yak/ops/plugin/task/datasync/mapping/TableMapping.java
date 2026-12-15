package io.yak.ops.plugin.task.datasync.mapping;

import java.util.Locale;

import lombok.Builder;
import lombok.Value;

/** A configured source and sink table route, including database-wide CDC patterns. */
@Value
@Builder
public class TableMapping {

    private String sourceTable;

    private String sinkTable;

    @Builder.Default
    private boolean databaseScope = false;

    @Builder.Default
    private boolean schemaScope = false;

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
            if (preservesSinkSchema()) {
                return parts.length == 3
                        && normalize(parts[0]).equals(normalize(sinkDatabasePrefix(sinkTable)));
            }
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
            return preservesSinkSchema()
                    ? sinkDatabasePrefix(sinkTable) + "." + parts[1] + "." + parts[2]
                    : sinkDatabasePrefix(sinkTable) + "_" + parts[1] + "." + parts[2];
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
            if (preservesSinkSchema()) {
                if (parts.length != 3 || !normalize(parts[0]).equals(normalize(prefix))) {
                    return sourceTable;
                }
                return sourceDatabase(sourceTable) + "." + parts[1] + "." + parts[2];
            }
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

    private boolean preservesSinkSchema() {
        String[] parts = split(sinkTable);
        return parts.length == 3 && "$1".equals(parts[1]) && "$2".equals(parts[2]);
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
