import type { SourceConnector, SinkConnector } from "../connectors/types";
import { sourceProfile, sinkProfile } from "../connectors/registry.ts";
import type {
  DataSyncScope,
  DataSyncSchemaChangeBehavior,
  DataSyncSchemaChangeEvent,
} from "../types";
import type { PipelineDefinition } from "./types";
import { object } from "./types.ts";
import {
  databaseScope,
  pipelineDatabaseRoute,
  sourceTablePathForConnector,
  TABLE_PATH,
  validateExclusions,
} from "./route.ts";

export const SCHEMA_CHANGE_BEHAVIORS: readonly DataSyncSchemaChangeBehavior[] = [
  "ignore",
  "lenient",
  "try_evolve",
  "evolve",
  "exception",
];

export const SCHEMA_CHANGE_EVENTS: readonly DataSyncSchemaChangeEvent[] = [
  "create.table",
  "add.column",
  "alter.column.type",
  "rename.column",
  "drop.column",
  "truncate.table",
  "drop.table",
  "alter.table.comment",
];

const CREDENTIAL_KEYS = new Set([
  "password",
  "passwd",
  "token",
  "secret",
  "secretkey",
  "accesskey",
  "apikey",
  "privatekey",
  "credentials",
]);

function rejectCredentials(value: unknown): void {
  if (Array.isArray(value)) {
    value.forEach(rejectCredentials);
    return;
  }
  if (!object(value)) return;
  for (const [key, child] of Object.entries(value)) {
    if (CREDENTIAL_KEYS.has(key.replace(/[_-]/g, "").toLowerCase())) {
      throw new Error("请引用数据源，不允许在 Pipeline 中保存密码或凭据");
    }
    rejectCredentials(child);
  }
}

export function assertReadableDefinition(value: unknown): asserts value is PipelineDefinition {
  if (
    !object(value) ||
    !object(value.source) ||
    !object(value.sink) ||
    !object(value.pipeline) ||
    !Array.isArray(value.route) ||
    !value.route.every(
      (item) =>
        object(item) &&
        typeof item["source-table"] === "string" &&
        typeof item["sink-table"] === "string",
    ) ||
    typeof value.source.tables !== "string" ||
    typeof value.source.type !== "string" ||
    typeof value.sink.type !== "string" ||
    typeof value.source["datasource-id"] !== "string" ||
    typeof value.sink["datasource-id"] !== "string" ||
    (value.transform !== undefined &&
      (!Array.isArray(value.transform) || !value.transform.every(object)))
  ) {
    throw new Error("无效的 Pipeline 配置结构");
  }
  rejectCredentials(value);
}

type Profiles = { source: SourceConnector; sink: SinkConnector };

export function validatePipelineDefinition(
  definition: unknown,
  explicitScope?: DataSyncScope,
  connectors?: Profiles,
): asserts definition is PipelineDefinition {
  assertReadableDefinition(definition);
  const { source, sink, pipeline } = definition;
  const profiles = connectors ?? {
    source: sourceProfile(source.type),
    sink: sinkProfile(sink.type),
  };
  validateRuntime(pipeline);
  validateConnectors(source, sink, pipeline, profiles.source);
  const tables = validateRoutes(definition, profiles, explicitScope);
  validateTableOptions(definition, source, tables, profiles.source);
  validateSchemaChanges(profiles.source.schemaEvolution, sink, pipeline);
}

type Options = Record<string, unknown>;

function validateRuntime(pipeline: Options) {
  if (pipeline["execution.runtime-mode"] === "STREAMING") {
    const flinkConf = pipeline["flink-conf"];
    if (!object(flinkConf)) {
      throw new Error("请在高级配置的引擎参数中配置 Checkpoint");
    }
    const checkpointInterval = flinkConf["execution.checkpointing.interval"];
    const normalizedInterval =
      typeof checkpointInterval === "string" ? checkpointInterval.trim().replace(/\s+/g, "") : "";
    if (
      !normalizedInterval ||
      /^(?:0+(?:\.0+)?)(?:ms|s|m|min|h|d)?$/i.test(normalizedInterval) ||
      /^PT0S$/i.test(normalizedInterval)
    ) {
      throw new Error("Checkpoint 间隔必须是大于 0 的时长，例如 30s");
    }
    const retainedCheckpoints = Number(flinkConf["execution.checkpointing.num-retained"]);
    if (!Number.isInteger(retainedCheckpoints) || retainedCheckpoints < 3) {
      throw new Error("Checkpoint 保留数量不能小于 3");
    }
    if (
      String(
        flinkConf["execution.checkpointing.externalized-checkpoint-retention"] || "",
      ).toUpperCase() !== "RETAIN_ON_CANCELLATION"
    ) {
      throw new Error("Checkpoint 必须配置为取消后保留");
    }
    if (String(flinkConf["execution.checkpointing.storage"] || "").toLowerCase() !== "filesystem") {
      throw new Error("Checkpoint 存储必须使用文件系统");
    }
    const checkpointDirectory = flinkConf["execution.checkpointing.dir"];
    if (checkpointDirectory !== undefined && typeof checkpointDirectory !== "string") {
      throw new Error("Checkpoint 目录配置无效");
    }
  }
  const parallelism = pipeline.parallelism;
  if (
    parallelism !== undefined &&
    ((typeof parallelism !== "number" && typeof parallelism !== "string") ||
      !/^\d+$/.test(String(parallelism)) ||
      Number(parallelism) < 1 ||
      Number(parallelism) > 128)
  ) {
    throw new Error("并行度必须在 1 到 128 之间");
  }

  if (
    pipeline["local-time-zone"] !== undefined &&
    typeof pipeline["local-time-zone"] !== "string"
  ) {
    throw new Error("运行时区必须是字符串");
  }
}

function validateConnectors(
  source: Options,
  sink: Options,
  pipeline: Options,
  profile: SourceConnector,
) {
  const startupMode = source["scan.startup.mode"];
  const runtimeMode = pipeline["execution.runtime-mode"];
  const offline = profile.mode === "OFFLINE";
  const supportedRuntimeMode = offline
    ? startupMode === undefined && runtimeMode === "BATCH"
    : (startupMode === "snapshot" && runtimeMode === "BATCH") ||
      ((startupMode === "initial" || startupMode === "latest-offset") &&
        runtimeMode === "STREAMING");
  if (!supportedRuntimeMode) throw new Error("来源连接器的启动模式与运行模式不匹配");
  profile.validateOptions?.(source);

  for (const endpoint of [source, sink]) {
    const id = endpoint["datasource-id"];
    if (
      typeof id !== "string" ||
      !/^[1-9]\d*$/.test(id) ||
      !Number.isSafeInteger(Number(id)) ||
      Number(id) > 2147483647
    ) {
      throw new Error("请选择有效的数据源");
    }
  }
}

function validateRoutes(
  definition: PipelineDefinition,
  profiles: Profiles,
  explicitScope?: DataSyncScope,
) {
  const { source } = definition;
  const profile = profiles.source;
  const offline = profile.mode === "OFFLINE";
  if (typeof source.tables !== "string") {
    throw new Error("请选择有效的来源表");
  }
  const tables = source.tables
    .split(",")
    .map((item) => item.trim())
    .filter(Boolean);
  const sourceSet = new Set(tables);
  const databasePattern = tables.length === 1 ? databaseScope(tables[0]) : undefined;
  if (
    databasePattern &&
    (profile.schema === "required") !== Boolean(databasePattern.schema || databasePattern.legacy)
  ) {
    throw new Error("来源表匹配规则与数据源类型不一致");
  }
  if (explicitScope) {
    const scopeMatches =
      explicitScope === "DATABASE"
        ? offline
          ? !databasePattern && tables.length > 0
          : Boolean(databasePattern)
        : explicitScope === "MULTI_TABLE"
          ? !databasePattern && tables.length >= 2
          : !databasePattern && tables.length === 1;
    if (!scopeMatches) {
      throw new Error("同步范围与来源表清单不一致");
    }
  }
  if (offline && databasePattern) {
    throw new Error("离线整库同步需要明确的来源表清单");
  }
  const excludedTablesValue = source["tables.exclude"];
  if (excludedTablesValue !== undefined) {
    if (offline || !databasePattern) {
      throw new Error("排除表仅支持实时整库同步");
    }
    if (typeof excludedTablesValue !== "string" || !excludedTablesValue.trim()) {
      throw new Error("排除表配置无效");
    }
    const excludedTables = excludedTablesValue.split(",").map((item) => item.trim());
    validateExclusions(tables[0], profile, excludedTables);
  }
  if (databasePattern) {
    if (!pipelineDatabaseRoute(definition, profiles.sink.schemaPath)) {
      throw new Error("整库同步路由必须保持源表及 Schema 映射关系");
    }
    if (
      definition.transform !== undefined &&
      (!Array.isArray(definition.transform) || definition.transform.length > 0)
    ) {
      throw new Error("整库同步暂不支持表级 Transform");
    }
    if (source["scan.incremental.snapshot.chunk.key-column"] !== undefined) {
      throw new Error("整库同步暂不支持表级快照切分列");
    }
  } else {
    validateTableRoutes(definition, tables, sourceSet, profiles);
  }
  return sourceSet;
}

function validateTableRoutes(
  definition: PipelineDefinition,
  tables: string[],
  sourceSet: Set<string>,
  profiles: Profiles,
) {
  if (
    !tables.length ||
    tables.some((item) => !sourceTablePathForConnector(item, profiles.source)) ||
    sourceSet.size !== tables.length
  ) {
    throw new Error("请选择有效且不重复的来源表");
  }

  if (definition.route.length !== tables.length) {
    throw new Error("每张来源表都必须配置一条目标表映射");
  }

  const routedSources = new Set<string>();
  const routedTargets = new Set<string>();
  for (const route of definition.route) {
    if (!object(route)) throw new Error("无效的目标表映射");

    const routeSource = route["source-table"];
    const routeTarget = route["sink-table"];
    if (
      typeof routeSource !== "string" ||
      !sourceSet.has(routeSource) ||
      routedSources.has(routeSource)
    ) {
      throw new Error("来源表映射必须与已选来源表一一对应");
    }
    if (
      typeof routeTarget !== "string" ||
      !TABLE_PATH.test(routeTarget) ||
      (!profiles.sink.schemaPath && routeTarget.split(".").length !== 2)
    ) {
      throw new Error("请配置有效的目标表映射（database.table 或 database.schema.table）");
    }
    if (routedTargets.has(routeTarget)) {
      throw new Error("不同来源表不能映射到同一目标表");
    }
    routedSources.add(routeSource);
    routedTargets.add(routeTarget);
  }
}

function validateTableOptions(
  definition: PipelineDefinition,
  source: Options,
  sourceSet: Set<string>,
  profile: SourceConnector,
) {
  if (definition.transform !== undefined) {
    if (!Array.isArray(definition.transform)) {
      throw new Error("Transform 配置无效");
    }
    const transformedSources = new Set<string>();
    for (const transform of definition.transform) {
      if (!object(transform)) throw new Error("Transform 配置无效");
      const transformSource = transform["source-table"];
      if (
        typeof transformSource !== "string" ||
        !sourceSet.has(transformSource) ||
        transformedSources.has(transformSource)
      ) {
        throw new Error("Transform 必须与来源表一一对应");
      }
      transformedSources.add(transformSource);

      for (const key of Object.keys(transform)) {
        if (!["source-table", "projection", "filter", "primary-keys"].includes(key)) {
          throw new Error("包含当前页面不支持的 Transform 配置");
        }
        if (
          key !== "source-table" &&
          (typeof transform[key] !== "string" || !String(transform[key]).trim())
        ) {
          throw new Error("Transform 参数不能为空");
        }
      }
    }
  }

  const chunkKey = source["scan.incremental.snapshot.chunk.key-column"];
  if (chunkKey !== undefined && !profile.chunkKeyColumn) {
    throw new Error("当前来源连接器不支持快照切分列");
  }
  if (chunkKey !== undefined) {
    if (typeof chunkKey !== "string" || !chunkKey.trim()) {
      throw new Error("快照切分列配置无效");
    }
    const configuredTables = new Set<string>();
    for (const item of chunkKey
      .split(";")
      .map((entry) => entry.trim())
      .filter(Boolean)) {
      const separator = item.lastIndexOf(":");
      const sourcePath = separator > 0 ? item.slice(0, separator) : "";
      const column = separator > 0 ? item.slice(separator + 1) : "";
      if (!sourceSet.has(sourcePath) || !column || configuredTables.has(sourcePath)) {
        throw new Error("快照切分列必须与已选来源表对应");
      }
      configuredTables.add(sourcePath);
    }
  }
}

function validateSchemaChanges(schemaEvolution: boolean, sink: Options, pipeline: Options) {
  const excludedSchemaChanges = sink["exclude.schema.changes"];
  if (
    schemaEvolution &&
    excludedSchemaChanges !== undefined &&
    (!Array.isArray(excludedSchemaChanges) ||
      excludedSchemaChanges.some(
        (event) =>
          typeof event !== "string" ||
          !SCHEMA_CHANGE_EVENTS.includes(event as DataSyncSchemaChangeEvent),
      ))
  ) {
    throw new Error("包含不支持的 Schema 变更类型");
  }
  const change = pipeline["schema.change.behavior"];
  if (
    schemaEvolution &&
    change !== undefined &&
    (typeof change !== "string" ||
      !SCHEMA_CHANGE_BEHAVIORS.includes(change as DataSyncSchemaChangeBehavior))
  ) {
    throw new Error("不支持的 Schema 变更策略");
  }
}
