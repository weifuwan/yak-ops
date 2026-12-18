import type { SourceConnector } from "../connectors/types";
import {
  builtinSource,
  defaultSink,
  defaultSource,
  sourceProfile,
} from "../connectors/registry.ts";
import type { DataSyncScope, DataSyncStep, DataSyncType } from "../types";
import type { PipelineDefinition, PipelineSourceConnector, PipelineStartupMode } from "./types";
import { object } from "./types.ts";
import { databaseScope, sourcePaths } from "./route.ts";

export function isOfflineSourceDefinition(definition: PipelineDefinition): boolean {
  const profile = builtinSource(definition.source.type);
  if (profile) return profile.mode === "OFFLINE";
  return (
    definition.pipeline["execution.runtime-mode"] === "BATCH" &&
    definition.source["scan.startup.mode"] === undefined
  );
}

function startupModeFromSteps(steps: readonly DataSyncStep[]): PipelineStartupMode {
  const full = steps.includes("FULL");
  const incremental = steps.includes("INCREMENTAL");
  if (full && incremental) return "initial";
  if (full) return "snapshot";
  if (incremental) return "latest-offset";
  throw new Error("全量同步和增量同步至少选择一项");
}

export function pipelineSteps(definition: PipelineDefinition): DataSyncStep[] {
  if (isOfflineSourceDefinition(definition)) return ["SCHEMA", "FULL"];
  const mode = definition.source["scan.startup.mode"];
  if (mode === "snapshot") return ["SCHEMA", "FULL"];
  if (mode === "latest-offset") return ["SCHEMA", "INCREMENTAL"];
  if (mode === "initial") return ["SCHEMA", "FULL", "INCREMENTAL"];
  throw new Error("不支持的 CDC 启动模式");
}

export function pipelineSyncType(definition: PipelineDefinition): DataSyncType {
  return definition.pipeline["execution.runtime-mode"] === "STREAMING" ? "REALTIME" : "OFFLINE";
}

export function pipelineScope(
  definition: PipelineDefinition,
  explicitScope?: DataSyncScope,
): DataSyncScope {
  if (explicitScope) return explicitScope;
  const paths = sourcePaths(definition);
  if (paths.length === 1 && databaseScope(paths[0])) return "DATABASE";
  return paths.length <= 1 ? "SINGLE_TABLE" : "MULTI_TABLE";
}

export function setPipelineSteps(
  definition: PipelineDefinition,
  steps: readonly DataSyncStep[],
  sourceConnector?: PipelineSourceConnector | SourceConnector,
): PipelineDefinition {
  const next = structuredClone(definition);
  const profile =
    typeof sourceConnector === "object"
      ? sourceConnector
      : sourceProfile(sourceConnector ?? next.source.type);
  const connector = profile.type;
  if (profile.mode === "OFFLINE") {
    if (!steps.includes("FULL") || steps.includes("INCREMENTAL")) {
      throw new Error("离线来源仅支持全量同步");
    }
    next.source.type = connector;
    delete next.source["tables.exclude"];
    delete next.source["scan.startup.mode"];
    next.pipeline["execution.runtime-mode"] = "BATCH";
    delete next.pipeline["schema.change.behavior"];
    delete next.sink["exclude.schema.changes"];
    return withDefaultCheckpointConfig(next);
  }
  const startupMode = startupModeFromSteps(steps);
  next.source.type = connector;
  next.source["scan.startup.mode"] = startupMode;
  next.pipeline["execution.runtime-mode"] = startupMode === "snapshot" ? "BATCH" : "STREAMING";
  return withDefaultCheckpointConfig(next);
}

const DEFAULT_CHECKPOINT_CONFIG: Record<string, unknown> = {
  "execution.checkpointing.interval": "30s",
  "execution.checkpointing.num-retained": 3,
  "execution.checkpointing.externalized-checkpoint-retention": "RETAIN_ON_CANCELLATION",
  "execution.checkpointing.storage": "filesystem",
  "restart-strategy.type": "fixed-delay",
  "restart-strategy.fixed-delay.attempts": 3,
  "restart-strategy.fixed-delay.delay": "10s",
};

export function withDefaultCheckpointConfig(definition: PipelineDefinition): PipelineDefinition {
  const configured = definition.pipeline["flink-conf"];
  if (configured !== undefined && configured !== null && !object(configured)) {
    throw new Error("pipeline.flink-conf 必须是对象");
  }

  if (definition.pipeline["execution.runtime-mode"] !== "STREAMING") {
    const flinkConf = object(configured) ? { ...configured } : {};
    for (const key of Object.keys(flinkConf)) {
      if (
        key.startsWith("execution.checkpointing.") ||
        key.startsWith("restart-strategy.") ||
        key === "state.checkpoints.dir"
      ) {
        delete flinkConf[key];
      }
    }
    if (Object.keys(flinkConf).length > 0) {
      definition.pipeline["flink-conf"] = flinkConf;
    } else {
      delete definition.pipeline["flink-conf"];
    }
    return definition;
  }

  const flinkConf = {
    ...DEFAULT_CHECKPOINT_CONFIG,
    ...(object(configured) ? configured : {}),
  };
  const retainedCheckpoints = Number(flinkConf["execution.checkpointing.num-retained"]);
  if (Number.isInteger(retainedCheckpoints) && retainedCheckpoints < 3) {
    flinkConf["execution.checkpointing.num-retained"] = 3;
  }
  definition.pipeline["flink-conf"] = flinkConf;
  return definition;
}

export function createPipelineDefinition(
  steps: readonly DataSyncStep[] = ["SCHEMA", "FULL", "INCREMENTAL"],
  sourceConnector?: PipelineSourceConnector | SourceConnector,
): PipelineDefinition {
  const profile =
    typeof sourceConnector === "object"
      ? sourceConnector
      : sourceProfile(
          sourceConnector ?? defaultSource[steps.includes("INCREMENTAL") ? "REALTIME" : "OFFLINE"],
        );
  const connector = profile.type;
  if (profile.mode === "OFFLINE") {
    if (!steps.includes("FULL") || steps.includes("INCREMENTAL")) {
      throw new Error("离线来源仅支持全量同步");
    }
    return {
      source: {
        type: connector,
        "datasource-id": "",
        tables: "",
        ...profile.defaults,
      },
      sink: {
        type: defaultSink,
        "datasource-id": "",
      },
      route: [],
      pipeline: {
        "execution.runtime-mode": "BATCH",
        parallelism: 1,
      },
    };
  }
  const startupMode = startupModeFromSteps(steps);
  return {
    source: {
      type: connector,
      "datasource-id": "",
      tables: "",
      ...profile.defaults,
      "scan.startup.mode": startupMode,
    },
    sink: {
      type: defaultSink,
      "datasource-id": "",
      ...(profile.schemaEvolution
        ? { "exclude.schema.changes": ["drop.column", "truncate.table", "drop.table"] }
        : {}),
    },
    route: [],
    pipeline: {
      "execution.runtime-mode": startupMode === "snapshot" ? "BATCH" : "STREAMING",
      ...(profile.schemaEvolution ? { "schema.change.behavior": "evolve" } : {}),
      parallelism: 1,
      ...(startupMode === "snapshot" ? {} : { "flink-conf": { ...DEFAULT_CHECKPOINT_CONFIG } }),
    },
  };
}

/** Read the exact persisted Pipeline tree, never rebuild it from display fields. */
