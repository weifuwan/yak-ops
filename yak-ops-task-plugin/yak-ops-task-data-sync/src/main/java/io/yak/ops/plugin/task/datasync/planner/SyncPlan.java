package io.yak.ops.plugin.task.datasync.planner;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Table;

import java.util.List;
import java.util.Map;

/** Resolved names and policies only. No live database resources or engine configuration. */
public record SyncPlan(SyncDefinition request, String sourceNamespace, String targetNamespace,
                       boolean dynamicTables, List<Mapping> mappings, List<String> exclusions,
                       boolean schemaEvolution, Map<String, Object> sourceDefaults) {

    public SyncPlan {
        mappings = List.copyOf(mappings);
        exclusions = List.copyOf(exclusions);
        sourceDefaults = Map.copyOf(sourceDefaults);
    }

    public record Mapping(String source, String target, Table rule) {
    }
}
