package io.yak.ops.plugin.task.datasync.planner;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Table;

import java.util.List;
import java.util.Map;

/** Resolved names and policies only. No live database resources or engine configuration. */
public final class SyncPlan {
    private final SyncDefinition request;
    private final String sourceNamespace;
    private final String targetNamespace;
    private final boolean dynamicTables;
    private final List<Mapping> mappings;
    private final List<String> exclusions;
    private final boolean schemaEvolution;
    private final Map<String, Object> sourceDefaults;

    public SyncPlan(SyncDefinition request, String sourceNamespace, String targetNamespace,
                    boolean dynamicTables, List<Mapping> mappings, List<String> exclusions,
                    boolean schemaEvolution, Map<String, Object> sourceDefaults) {
        this.request = request;
        this.sourceNamespace = sourceNamespace;
        this.targetNamespace = targetNamespace;
        this.dynamicTables = dynamicTables;
        this.mappings = mappings == null ? java.util.Collections.emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(mappings));
        this.exclusions = exclusions == null ? java.util.Collections.emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exclusions));
        this.schemaEvolution = schemaEvolution;
        this.sourceDefaults = sourceDefaults == null ? java.util.Collections.emptyMap()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(sourceDefaults));
    }

    public SyncDefinition request() { return request; }
    public String sourceNamespace() { return sourceNamespace; }
    public String targetNamespace() { return targetNamespace; }
    public boolean dynamicTables() { return dynamicTables; }
    public List<Mapping> mappings() { return mappings; }
    public List<String> exclusions() { return exclusions; }
    public boolean schemaEvolution() { return schemaEvolution; }
    public Map<String, Object> sourceDefaults() { return sourceDefaults; }

    public static final class Mapping {
        private final String source;
        private final String target;
        private final Table rule;

        public Mapping(String source, String target, Table rule) {
            this.source = source;
            this.target = target;
            this.rule = rule;
        }

        public String source() { return source; }
        public String target() { return target; }
        public Table rule() { return rule; }
    }
}
