package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.plugin.task.datasync.pipeline.common.FlinkPipelineParser;
import io.yak.ops.plugin.task.datasync.pipeline.common.SourceType;

import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Validates the supported Data Sync source profiles. Flink CDC owns
 * the YAML grammar, while these rules describe which connectors and settings
 * can safely be executed by the installed runtime.
 */
public final class PipelineValidator {

    private final FlinkPipelineParser flinkPipelineParser = new FlinkPipelineParser();

    private static final Set<String> SCHEMA_CHANGE_BEHAVIORS =
            Set.of("ignore", "lenient", "try_evolve", "evolve", "exception");

    private static final Set<String> SCHEMA_CHANGE_EVENTS =
            Set.of(
                    "create.table",
                    "add.column",
                    "alter.column.type",
                    "rename.column",
                    "drop.column",
                    "truncate.table",
                    "drop.table",
                    "alter.table.comment");

    private static final Set<String> SUPPORTED_TRANSFORM_KEYS =
            Set.of("source-table", "projection", "filter", "primary-keys");

    public void validate(JsonNode definition) {
        validate(definition, null);
    }

    public void validate(JsonNode definition, String scope) {
        if (definition == null || !definition.isObject()) {
            throw new IllegalArgumentException("definition: object required");
        }
        String sourceType = definition.path("source").path("type").asText();
        SourceType profile = SourceType.fromConnectorType(sourceType);
        validateDefinition(definition, scope, profile);
    }

    public static int datasourceId(JsonNode endpoint) {
        JsonNode value = endpoint.path("datasource-id");
        if (!value.isTextual() || !value.asText().matches("[1-9][0-9]*")) {
            throw new IllegalArgumentException("datasource-id must be a positive integer string");
        }
        try {
            return Integer.parseInt(value.asText());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("datasource-id is out of range", e);
        }
    }

    private void validateDefinition(JsonNode definition, String scope, SourceType profile) {
        object(definition, "definition");
        rejectCredentials(definition);
        JsonNode source = definition.path("source");
        JsonNode sink = definition.path("sink");
        JsonNode pipeline = definition.path("pipeline");
        object(source, "source");
        object(sink, "sink");
        object(pipeline, "pipeline");

        datasourceId(source);
        datasourceId(sink);
        String sourceType = text(source, "type").toLowerCase(Locale.ROOT);
        if (!profile.connectorType().equals(sourceType)) {
            throw new IllegalArgumentException("source.type: unsupported value");
        }
        boolean jdbcSource = profile.isJdbc();
        boolean postgresSource = profile == SourceType.POSTGRES_CDC;
        boolean mysqlSource = profile == SourceType.MYSQL_CDC || profile == SourceType.OCEANBASE_CDC;
        String sinkType = text(sink, "type").toLowerCase(Locale.ROOT);
        if (!Set.of("jdbc", "doris").contains(sinkType)) {
            throw new IllegalArgumentException("sink.type: unsupported value");
        }
        JsonNode runtimeModeNode = pipeline.path("execution.runtime-mode");
        String runtimeMode = (runtimeModeNode.isMissingNode()
                ? "STREAMING"
                : text(pipeline, "execution.runtime-mode")).toUpperCase(Locale.ROOT);
        if (jdbcSource) {
            if (!"BATCH".equals(runtimeMode)) {
                throw new IllegalArgumentException(
                        "JDBC source only supports pipeline.execution.runtime-mode=BATCH");
            }
            if (!source.path("scan.startup.mode").isMissingNode()) {
                throw new IllegalArgumentException(
                        "source.scan.startup.mode is only supported by CDC sources");
            }
            validatePositiveInteger(source, "scan.fetch-size");
            validatePositiveInteger(source, "scan.batch-size");
            validatePositiveInteger(source, "scan.split-size");
            validateNonNegativeInteger(source, "scan.query-timeout");
        } else {
            String startupMode = text(source, "scan.startup.mode").toLowerCase(Locale.ROOT);
            if (!Set.of("initial", "snapshot", "latest-offset").contains(startupMode)) {
                throw new IllegalArgumentException("source.scan.startup.mode: unsupported value");
            }
            if (("snapshot".equals(startupMode) && !"BATCH".equals(runtimeMode))
                    || (!"snapshot".equals(startupMode) && !"STREAMING".equals(runtimeMode))) {
                throw new IllegalArgumentException(
                        "pipeline.execution.runtime-mode does not match source.scan.startup.mode");
            }
        }

        String tables = text(source, "tables");
        List<String> sourceTables = Arrays.stream(tables.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toList());
        boolean databaseScope = sourceTables.size() == 1
                && (postgresSource
                        ? isPostgresDatabasePattern(sourceTables.get(0))
                        : isDatabasePattern(sourceTables.get(0)));
        validateScope(scope, jdbcSource, databaseScope, sourceTables);

        JsonNode excludedTablesNode = source.path("tables.exclude");
        if (!excludedTablesNode.isMissingNode()) {
            if (jdbcSource || !databaseScope) {
                throw new IllegalArgumentException(
                        "source.tables.exclude is only supported for MySQL / PostgreSQL / OceanBase database sync");
            }
            if (!excludedTablesNode.isTextual() || excludedTablesNode.asText().trim().isEmpty()) {
                throw new IllegalArgumentException(
                        "source.tables.exclude: non-empty comma-separated table paths required");
            }
            List<String> excludedTables = Arrays.stream(excludedTablesNode.asText().split(",", -1))
                    .map(String::trim)
                    .collect(Collectors.toList());
            String database = sourceDatabase(sourceTables.get(0));
            String schema = postgresSource ? fixedPostgresSchema(sourceTables.get(0)) : null;
            if (excludedTables.stream().anyMatch(value ->
                            value.isEmpty()
                                    || !isSourceTablePath(value, sourceType)
                                    || !database.equals(sourceDatabase(value))
                                    || (schema != null && !value.startsWith(database + "." + schema + ".")))
                    || new LinkedHashSet<>(excludedTables).size() != excludedTables.size()) {
                throw new IllegalArgumentException(
                        "source.tables.exclude: tables must be unique and within the selected database and schema");
            }
        }

        if (jdbcSource && databaseScope) {
            throw new IllegalArgumentException(
                    "JDBC source V1 requires explicit tables and does not support database-wide patterns");
        }
        if (!databaseScope
                && (sourceTables.isEmpty()
                        || sourceTables.stream().anyMatch(value -> !isSourceTablePath(value, sourceType))
                        || new LinkedHashSet<>(sourceTables).size() != sourceTables.size())) {
            throw new IllegalArgumentException(
                    "source.tables: expected unique database.table or database.schema.table values "
                            + "or one database-wide pattern");
        }
        if (postgresSource && sourceTables.stream()
                .map(PipelineValidator::sourceDatabase)
                .distinct()
                .count() > 1) {
            throw new IllegalArgumentException(
                    "source.tables: PostgreSQL CDC tables must belong to the same database");
        }

        JsonNode routes = definition.path("route");
        Set<String> sourceTableSet = new LinkedHashSet<>(sourceTables);
        if (databaseScope) {
            if (!routes.isArray() || routes.size() != 1) {
                throw new IllegalArgumentException("route: database sync requires one route");
            }
            JsonNode route = routes.get(0);
            object(route, "route[0]");
            String routeSource = text(route, "source-table");
            String routeSink = text(route, "sink-table");
            boolean validRoute = postgresSource && fixedPostgresSchema(sourceTables.get(0)) == null
                    ? isPostgresDatabaseRoute(sourceTables.get(0), routeSource, routeSink, text(sink, "type"), route)
                    : sourceTables.get(0).equals(routeSource)
                            && isDatabaseSinkPattern(routeSink, sinkType)
                            && "<>".equals(text(route, "replace-symbol"));
            if (!validRoute) {
                throw new IllegalArgumentException(
                        "route[0]: database sync must preserve source table identity");
            }
        } else {
            if (!routes.isArray() || routes.size() != sourceTables.size()) {
                throw new IllegalArgumentException(
                        "route: every source table must have exactly one target mapping");
            }
            Set<String> routedSources = new LinkedHashSet<>();
            Set<String> routedTargets = new LinkedHashSet<>();
            for (int index = 0; index < routes.size(); index++) {
                JsonNode route = routes.get(index);
                object(route, "route[" + index + "]");
                String routeSource = text(route, "source-table");
                String routeTarget = text(route, "sink-table");
                if (!isSourceTablePath(routeSource, sourceType)
                        || !sourceTableSet.contains(routeSource)
                        || !routedSources.add(routeSource)) {
                    throw new IllegalArgumentException(
                            "route[" + index + "].source-table must uniquely reference source.tables");
                }
                if (!isSinkTablePath(routeTarget, text(sink, "type"))) {
                    throw new IllegalArgumentException(
                            "route[" + index + "].sink-table: expected database.table or database.schema.table");
                }
                if (!routedTargets.add(routeTarget)) {
                    throw new IllegalArgumentException(
                            "route[" + index + "].sink-table: duplicate target mapping");
                }
            }
            if (!routedSources.equals(sourceTableSet)) {
                throw new IllegalArgumentException(
                        "route: every source table must have exactly one target mapping");
            }
        }

        JsonNode transforms = definition.path("transform");
        if (databaseScope && !transforms.isMissingNode() && transforms.size() > 0) {
            throw new IllegalArgumentException("transform: database sync does not support table-level transforms");
        }
        if (!transforms.isMissingNode()) {
            if (!transforms.isArray()) {
                throw new IllegalArgumentException("transform: array required");
            }
            Set<String> transformedSources = new LinkedHashSet<>();
            for (int index = 0; index < transforms.size(); index++) {
                JsonNode transform = transforms.get(index);
                object(transform, "transform[" + index + "]");
                String transformSource = text(transform, "source-table");
                if (!sourceTableSet.contains(transformSource)
                        || !transformedSources.add(transformSource)) {
                    throw new IllegalArgumentException(
                            "transform[" + index + "].source-table must uniquely reference source.tables");
                }
                Iterator<Map.Entry<String, JsonNode>> fields = transform.fields();
                while (fields.hasNext()) {
                    Map.Entry<String, JsonNode> field = fields.next();
                    if (!SUPPORTED_TRANSFORM_KEYS.contains(field.getKey())) {
                        throw new IllegalArgumentException(
                                "transform[" + index + "]." + field.getKey() + ": unsupported setting");
                    }
                    if (!"source-table".equals(field.getKey())
                            && (!field.getValue().isTextual()
                                    || field.getValue().asText().trim().isEmpty())) {
                        throw new IllegalArgumentException(
                                "transform[" + index + "]." + field.getKey()
                                        + ": non-empty string required");
                    }
                }
            }
        }

        JsonNode chunkKeyColumn =
                source.path("scan.incremental.snapshot.chunk.key-column");
        if (!mysqlSource && !chunkKeyColumn.isMissingNode()) {
            throw new IllegalArgumentException(
                    "source.scan.incremental.snapshot.chunk.key-column is only supported by MySQL / OceanBase CDC");
        }
        if (databaseScope && !chunkKeyColumn.isMissingNode()) {
            throw new IllegalArgumentException(
                    "source.scan.incremental.snapshot.chunk.key-column: unsupported for database sync");
        }
        if (!chunkKeyColumn.isMissingNode()) {
            if (!chunkKeyColumn.isTextual() || chunkKeyColumn.asText().trim().isEmpty()) {
                throw new IllegalArgumentException(
                        "source.scan.incremental.snapshot.chunk.key-column: non-empty string required");
            }
            Set<String> configuredTables = new LinkedHashSet<>();
            for (String item : chunkKeyColumn.asText().split(";")) {
                String entry = item.trim();
                if (entry.isEmpty()) {
                    continue;
                }
                int separator = entry.lastIndexOf(':');
                String sourceTable = separator > 0 ? entry.substring(0, separator) : "";
                String column = separator > 0 ? entry.substring(separator + 1).trim() : "";
                if (!sourceTableSet.contains(sourceTable)
                        || column.isEmpty()
                        || !configuredTables.add(sourceTable)) {
                    throw new IllegalArgumentException(
                            "source.scan.incremental.snapshot.chunk.key-column: invalid table mapping");
                }
            }
            if (configuredTables.isEmpty()) {
                throw new IllegalArgumentException(
                        "source.scan.incremental.snapshot.chunk.key-column: invalid table mapping");
            }
        }

        JsonNode parallelism = pipeline.path("parallelism");
        if (!parallelism.isMissingNode()) {
            try {
                int count = Integer.parseInt(parallelism.asText());
                if (count < 1 || count > 128) {
                    throw new IllegalArgumentException("pipeline.parallelism must be between 1 and 128");
                }
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("pipeline.parallelism must be an integer", e);
            }
        }
        if (profile.isRealtime()) {
            String evolution = pipeline.path("schema.change.behavior").asText("lenient")
                    .toLowerCase(Locale.ROOT);
            if (!SCHEMA_CHANGE_BEHAVIORS.contains(evolution)) {
                throw new IllegalArgumentException("pipeline.schema.change.behavior: unsupported setting");
            }
            JsonNode excludes = sink.path("exclude.schema.changes");
            if (!excludes.isMissingNode()) {
                if (!excludes.isArray()) {
                    throw new IllegalArgumentException("sink.exclude.schema.changes: array required");
                }
                for (JsonNode event : excludes) {
                    if (!event.isTextual() || !SCHEMA_CHANGE_EVENTS.contains(event.asText())) {
                        throw new IllegalArgumentException(
                                "sink.exclude.schema.changes: unsupported schema change type");
                    }
                }
            }
        }
        flinkPipelineParser.validate(definition);
    }

    private static void validateScope(
            String scope,
            boolean jdbcSource,
            boolean databasePattern,
            List<String> sourceTables) {
        if (scope == null || scope.trim().isEmpty()) {
            return;
        }
        boolean valid;
        switch (scope) {
            case "SINGLE_TABLE":
                valid = !databasePattern && sourceTables.size() == 1;
                break;
            case "MULTI_TABLE":
                valid = !databasePattern && sourceTables.size() >= 2;
                break;
            case "DATABASE":
                // CDC uses a live database pattern; JDBC stores the fixed table list.
                valid = jdbcSource
                        ? !databasePattern && !sourceTables.isEmpty()
                        : databasePattern;
                break;
            default:
                throw new IllegalArgumentException("scope: unsupported value");
        }
        if (!valid) {
            throw new IllegalArgumentException(
                    "scope does not match the source table selection: " + scope);
        }
    }

    private static void validatePositiveInteger(JsonNode object, String key) {
        JsonNode value = object.path(key);
        if (value.isMissingNode()) {
            return;
        }
        try {
            if (value.isNumber() && !value.isIntegralNumber()) {
                throw new IllegalArgumentException("source." + key + " must be an integer");
            }
            int parsed = value.isNumber() ? value.asInt() : Integer.parseInt(value.asText());
            int maximum = "scan.split-size".equals(key) ? 10000000 : 100000;
            if (parsed < 1 || parsed > maximum) {
                throw new IllegalArgumentException(
                        "source." + key + " must be between 1 and " + maximum);
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("source." + key + " must be a positive integer", e);
        }
    }

    private static void validateNonNegativeInteger(JsonNode object, String key) {
        JsonNode value = object.path(key);
        if (value.isMissingNode()) {
            return;
        }
        try {
            if (value.isNumber() && !value.isIntegralNumber()) {
                throw new IllegalArgumentException("source." + key + " must be an integer");
            }
            int parsed = value.isNumber() ? value.asInt() : Integer.parseInt(value.asText());
            if (parsed < 0 || parsed > 86400) {
                throw new IllegalArgumentException(
                        "source." + key + " must be between 0 and 86400");
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "source." + key + " must be a non-negative integer", e);
        }
    }

    private static String sourceDatabase(String tablePath) {
        int separator = tablePath.indexOf('.');
        return separator < 0 ? tablePath : tablePath.substring(0, separator);
    }

    private static boolean isSourceTablePath(String value, String sourceType) {
        if ("postgres".equals(sourceType)) {
            return isThreePartTablePath(value);
        }
        if ("jdbc".equals(sourceType)) {
            return isTwoPartTablePath(value) || isThreePartTablePath(value);
        }
        return isTwoPartTablePath(value);
    }

    private static boolean isSinkTablePath(String value, String sinkConnector) {
        return isTwoPartTablePath(value)
                || ("jdbc".equalsIgnoreCase(sinkConnector) && isThreePartTablePath(value));
    }

    private static boolean isTwoPartTablePath(String value) {
        return value.matches("[A-Za-z0-9_$-]+\\.[A-Za-z0-9_$-]+");
    }

    private static boolean isThreePartTablePath(String value) {
        return value.matches("[A-Za-z0-9_$-]+\\.[A-Za-z0-9_$-]+\\.[A-Za-z0-9_$-]+");
    }

    private static String fixedPostgresSchema(String pattern) {
        int separator = pattern.indexOf('.');
        if (separator <= 0 || !pattern.substring(0, separator).matches("[A-Za-z0-9_$-]+")) {
            return null;
        }
        String remainder = pattern.substring(separator + 1);
        return isDatabasePattern(remainder) && !remainder.contains("$")
                ? sourceDatabase(remainder)
                : null;
    }

    private static boolean isPostgresDatabasePattern(String value) {
        if (fixedPostgresSchema(value) != null) {
            return true;
        }
        int separator = value.indexOf('.');
        return separator > 0
                && value.substring(0, separator).matches("[A-Za-z0-9_$-]+")
                && "\\.*.\\.*".equals(value.substring(separator + 1));
    }

    private static boolean isPostgresDatabaseRoute(
            String sourcePattern,
            String routeSource,
            String routeSink,
            String sinkConnector,
            JsonNode route) {
        int separator = sourcePattern.indexOf('.');
        if (separator <= 0 || !isPostgresDatabasePattern(sourcePattern)) {
            return false;
        }
        String expectedSource = sourcePattern.substring(0, separator) + ".(.*).(.*)";
        boolean databaseEncodedSink = routeSink.matches("[A-Za-z0-9_$-]+_\\$1\\.\\$2");
        boolean schemaPreservingSink = routeSink.matches("[A-Za-z0-9_$-]+\\.\\$1\\.\\$2");
        return expectedSource.equals(routeSource)
                && (databaseEncodedSink
                        || ("jdbc".equalsIgnoreCase(sinkConnector) && schemaPreservingSink))
                && route.path("replace-symbol").isMissingNode();
    }

    private static boolean isDatabasePattern(String value) {
        int separator = value.indexOf('.');
        return separator > 0
                && value.substring(0, separator).matches("[A-Za-z0-9_$-]+")
                && "\\.*".equals(value.substring(separator + 1));
    }

    private static boolean isDatabaseSinkPattern(String value, String connector) {
        if (!value.endsWith(".<>")) {
            return false;
        }
        String namespace = value.substring(0, value.length() - ".<>".length());
        return namespace.matches("[A-Za-z0-9_$-]+")
                || ("jdbc".equals(connector) && isTwoPartTablePath(namespace));
    }

    private static String text(JsonNode object, String key) {
        JsonNode value = object.path(key);
        if (!value.isTextual() || value.asText().trim().isEmpty()) {
            throw new IllegalArgumentException(key + ": non-empty string required");
        }
        return value.asText();
    }

    private static void object(JsonNode value, String label) {
        if (!value.isObject()) {
            throw new IllegalArgumentException(label + ": object required");
        }
    }

    private static void rejectCredentials(JsonNode value) {
        if (value.isArray()) {
            value.forEach(PipelineValidator::rejectCredentials);
            return;
        }
        if (!value.isObject()) {
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = value.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            String key = field.getKey().replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
            if ("password".equals(key) || "passwd".equals(key) || "token".equals(key)
                    || "secret".equals(key) || "secretkey".equals(key)
                    || "accesskey".equals(key) || "apikey".equals(key)
                    || "privatekey".equals(key) || "credentials".equals(key)) {
                throw new IllegalArgumentException(
                        "Pipeline must reference Yak Ops datasources, not inline credentials");
            }
            rejectCredentials(field.getValue());
        }
    }

}
