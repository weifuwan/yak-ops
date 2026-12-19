package io.yak.ops.api.vo;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Mode;

import java.util.List;
import java.util.Map;

import lombok.Builder;
import lombok.Data;

/** Connector capabilities available in the current Yak Ops runtime. */
@Data
@Builder
public class DataSyncCapabilitiesVO {

    private Map<String, Object> engineDefaults;
    private List<Source> sources;
    private List<Sink> sinks;

    @Data
    @Builder
    public static class Source {
        private String connectorType;
        private String label;
        private List<String> dbTypes;
        private List<String> schemaTypes;
        private Mode mode;
        private String schema;
        private Map<String, Object> defaults;
        private boolean chunkKeyColumn;
        private boolean excludeTables;
        private boolean schemaEvolution;
    }

    @Data
    @Builder
    public static class Sink {
        private String connectorType;
        private List<String> dbTypes;
        private List<String> schemaTypes;
        private boolean schemaPath;
    }

    private List<String> realtimeSourceTypes;
    private List<String> offlineSourceTypes;
    private List<String> sinkTypes;
}
