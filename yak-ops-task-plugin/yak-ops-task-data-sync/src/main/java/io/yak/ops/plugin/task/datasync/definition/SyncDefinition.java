package io.yak.ops.plugin.task.datasync.definition;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Request contract. The optional definition field is only consumed by pre-v2 clients. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class SyncDefinition {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Scope scope;
    private final Intent intent;
    private final JsonNode definition;

    @JsonCreator
    public SyncDefinition(@JsonProperty("scope") Scope scope, @JsonProperty("intent") Intent intent,
                          @JsonProperty("definition") JsonNode definition) {
        this.scope = scope;
        this.intent = intent;
        this.definition = definition;
    }

    public Scope scope() { return scope; }
    public Intent intent() { return intent; }
    public JsonNode definition() { return definition; }
    public Scope getScope() { return scope; }
    public Intent getIntent() { return intent; }
    public JsonNode getDefinition() { return definition; }

    public ObjectNode toParameters() {
        return MAPPER.valueToTree(this);
    }

    public enum Scope { SINGLE_TABLE, MULTI_TABLE, DATABASE }
    public enum Mode { OFFLINE, REALTIME }
    public enum Strategy { FULL, INCREMENTAL, FULL_INCREMENTAL }

    public static final class Intent {
        private final Integer version;
        private final Mode mode;
        private final Strategy strategy;
        private final Endpoint source;
        private final Endpoint sink;
        private final List<Table> tables;
        private final List<String> excludeTables;
        private final SchemaPolicy schema;
        private final Execution execution;

        @JsonCreator
    public Intent(@JsonProperty("version") Integer version, @JsonProperty("mode") Mode mode,
                      @JsonProperty("strategy") Strategy strategy, @JsonProperty("source") Endpoint source,
                      @JsonProperty("sink") Endpoint sink, @JsonProperty("tables") List<Table> tables,
                      @JsonProperty("excludeTables") List<String> excludeTables,
                      @JsonProperty("schema") SchemaPolicy schema, @JsonProperty("execution") Execution execution) {
            this.version = version; this.mode = mode; this.strategy = strategy; this.source = source;
            this.sink = sink; this.tables = tables; this.excludeTables = excludeTables;
            this.schema = schema; this.execution = execution;
        }
        public Integer version() { return version; }
        public Mode mode() { return mode; }
        public Strategy strategy() { return strategy; }
        public Endpoint source() { return source; }
        public Endpoint sink() { return sink; }
        public List<Table> tables() { return tables; }
        public List<String> excludeTables() { return excludeTables; }
        public SchemaPolicy schema() { return schema; }
        public Execution execution() { return execution; }
        public Integer getVersion() { return version; }
        public Mode getMode() { return mode; }
        public Strategy getStrategy() { return strategy; }
        public Endpoint getSource() { return source; }
        public Endpoint getSink() { return sink; }
        public List<Table> getTables() { return tables; }
        public List<String> getExcludeTables() { return excludeTables; }
        public SchemaPolicy getSchema() { return schema; }
        public Execution getExecution() { return execution; }
    }

    public static final class Endpoint {
        private final String type;
        private final String datasourceId;
        private final Map<String, JsonNode> options;
        @JsonCreator
        public Endpoint(@JsonProperty("type") String type, @JsonProperty("datasourceId") String datasourceId,
                        @JsonProperty("options") Map<String, JsonNode> options) {
            this.type = type; this.datasourceId = datasourceId; this.options = options;
        }
        public String type() { return type; }
        public String datasourceId() { return datasourceId; }
        public Map<String, JsonNode> options() { return options; }
        public String getType() { return type; }
        public String getDatasourceId() { return datasourceId; }
        public Map<String, JsonNode> getOptions() { return options; }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class Table {
        private final TableRef source;
        private final String target;
        private final String chunkKey;
        private final List<Column> columns;
        private final String projection;
        private final String filter;
        @JsonProperty("primary-keys")
        private final String primaryKeys;
        @JsonCreator
        public Table(@JsonProperty("source") TableRef source, @JsonProperty("target") String target,
                     @JsonProperty("chunkKey") String chunkKey, @JsonProperty("columns") List<Column> columns,
                     @JsonProperty("projection") String projection, @JsonProperty("filter") String filter,
                     @JsonProperty("primary-keys") String primaryKeys) {
            this.source = source; this.target = target; this.chunkKey = chunkKey; this.columns = columns;
            this.projection = projection; this.filter = filter; this.primaryKeys = primaryKeys;
        }
        public TableRef source() { return source; }
        public String target() { return target; }
        public String chunkKey() { return chunkKey; }
        public List<Column> columns() { return columns; }
        public String projection() { return projection; }
        public String filter() { return filter; }
        public String primaryKeys() { return primaryKeys; }
        public TableRef getSource() { return source; }
        public String getTarget() { return target; }
        public String getChunkKey() { return chunkKey; }
        public List<Column> getColumns() { return columns; }
        public String getProjection() { return projection; }
        public String getFilter() { return filter; }
        public String getPrimaryKeys() { return primaryKeys; }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class TableRef {
        private final String database;
        private final String schema;
        private final String table;
        @JsonCreator
        public TableRef(@JsonProperty("database") String database, @JsonProperty("schema") String schema,
                        @JsonProperty("table") String table) {
            this.database = database; this.schema = schema; this.table = table;
        }
        public String database() { return database; }
        public String schema() { return schema; }
        public String table() { return table; }
        public String getDatabase() { return database; }
        public String getSchema() { return schema; }
        public String getTable() { return table; }
    }

    public static final class Column {
        private final String source;
        private final String target;
        @JsonCreator
        public Column(@JsonProperty("source") String source, @JsonProperty("target") String target) { this.source = source; this.target = target; }
        public String source() { return source; }
        public String target() { return target; }
        public String getSource() { return source; }
        public String getTarget() { return target; }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class SchemaPolicy {
        private final String behavior;
        private final List<String> exclude;
        @JsonCreator
        public SchemaPolicy(@JsonProperty("behavior") String behavior, @JsonProperty("exclude") List<String> exclude) { this.behavior = behavior; this.exclude = exclude; }
        public String behavior() { return behavior; }
        public List<String> exclude() { return exclude; }
        public String getBehavior() { return behavior; }
        public List<String> getExclude() { return exclude; }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class Execution {
        private final Integer parallelism;
        private final String timeZone;
        private final Settings settings;
        @JsonCreator
        public Execution(@JsonProperty("parallelism") Integer parallelism, @JsonProperty("timeZone") String timeZone,
                          @JsonProperty("settings") Settings settings) {
            this.parallelism = parallelism; this.timeZone = timeZone; this.settings = settings;
        }
        public Integer parallelism() { return parallelism; }
        public String timeZone() { return timeZone; }
        public Settings settings() { return settings; }
        public Integer getParallelism() { return parallelism; }
        public String getTimeZone() { return timeZone; }
        public Settings getSettings() { return settings; }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class Settings {
        private final String checkpointInterval;
        private final Integer retainedCheckpoints;
        private final String checkpointDirectory;
        private final Integer restartAttempts;
        private final String restartDelay;
        @JsonCreator
        public Settings(@JsonProperty("checkpointInterval") String checkpointInterval,
                        @JsonProperty("retainedCheckpoints") Integer retainedCheckpoints,
                        @JsonProperty("checkpointDirectory") String checkpointDirectory,
                        @JsonProperty("restartAttempts") Integer restartAttempts,
                        @JsonProperty("restartDelay") String restartDelay) {
            this.checkpointInterval = checkpointInterval; this.retainedCheckpoints = retainedCheckpoints;
            this.checkpointDirectory = checkpointDirectory; this.restartAttempts = restartAttempts;
            this.restartDelay = restartDelay;
        }
        public String checkpointInterval() { return checkpointInterval; }
        public Integer retainedCheckpoints() { return retainedCheckpoints; }
        public String checkpointDirectory() { return checkpointDirectory; }
        public Integer restartAttempts() { return restartAttempts; }
        public String restartDelay() { return restartDelay; }
        public String getCheckpointInterval() { return checkpointInterval; }
        public Integer getRetainedCheckpoints() { return retainedCheckpoints; }
        public String getCheckpointDirectory() { return checkpointDirectory; }
        public Integer getRestartAttempts() { return restartAttempts; }
        public String getRestartDelay() { return restartDelay; }
    }
}
