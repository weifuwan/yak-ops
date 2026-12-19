package io.yak.ops.plugin.task.datasync.planner;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Table;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Mode;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Scope;

import java.util.List;

/** Resolved names and policies only. No live database resources or engine configuration. */
public final class SyncPlan {
    private final SyncDefinition request;
    private final String sourceNamespace;
    private final String targetNamespace;
    private final boolean dynamicTables;
    private final List<Mapping> mappings;
    private final List<String> exclusions;
    private final boolean schemaEvolution;

    public SyncPlan(SyncDefinition request, String sourceNamespace, String targetNamespace,
                    boolean dynamicTables, List<Mapping> mappings, List<String> exclusions,
                    boolean schemaEvolution) {
        this.request = request;
        this.sourceNamespace = sourceNamespace;
        this.targetNamespace = targetNamespace;
        this.dynamicTables = dynamicTables;
        this.mappings = mappings == null ? java.util.Collections.emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(mappings));
        this.exclusions = exclusions == null ? java.util.Collections.emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exclusions));
        this.schemaEvolution = schemaEvolution;
    }

    public static void validateScope(Scope scope, Mode mode, boolean dynamic, int count) {
        if (scope == Scope.DATABASE && mode == Mode.REALTIME) {
            if (dynamic) return;
        } else if (!dynamic && count > 0) {
            if (scope == Scope.DATABASE || (scope == Scope.SINGLE_TABLE && count == 1)
                    || (scope == Scope.MULTI_TABLE && count >= 2)) return;
        }
        throw new IllegalArgumentException("scope does not match the source table selection: " + scope);
    }

    public SyncDefinition request() { return request; }
    public String sourceNamespace() { return sourceNamespace; }
    public String targetNamespace() { return targetNamespace; }
    public boolean dynamicTables() { return dynamicTables; }
    public List<Mapping> mappings() { return mappings; }
    public List<String> exclusions() { return exclusions; }
    public boolean schemaEvolution() { return schemaEvolution; }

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
