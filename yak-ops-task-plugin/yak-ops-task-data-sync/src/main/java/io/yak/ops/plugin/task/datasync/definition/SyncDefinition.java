package io.yak.ops.plugin.task.datasync.definition;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Request contract. The optional definition field is only consumed by pre-v2 clients. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SyncDefinition(Scope scope, Intent intent, JsonNode definition) {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public ObjectNode toParameters() {
        return MAPPER.valueToTree(this);
    }

    public enum Scope { SINGLE_TABLE, MULTI_TABLE, DATABASE }

    public enum Mode { OFFLINE, REALTIME }

    public enum Strategy { FULL, INCREMENTAL, FULL_INCREMENTAL }

    public record Intent(Integer version, Mode mode, Strategy strategy, Endpoint source, Endpoint sink,
                         List<Table> tables, List<String> excludeTables, SchemaPolicy schema, Execution execution) {
    }

    public record Endpoint(String type, String datasourceId, Map<String, JsonNode> options) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Table(TableRef source, String target, String chunkKey, List<Column> columns,
                        String projection, String filter, @JsonProperty("primary-keys") String primaryKeys) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TableRef(String database, String schema, String table) {
    }

    public record Column(String source, String target) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SchemaPolicy(String behavior, List<String> exclude) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Execution(Integer parallelism, String timeZone, Settings settings) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Settings(String checkpointInterval, Integer retainedCheckpoints, String checkpointDirectory,
                           Integer restartAttempts, String restartDelay) {
    }
}
