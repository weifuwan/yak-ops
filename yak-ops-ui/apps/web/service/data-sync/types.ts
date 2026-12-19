import type { SourceConnector, SinkConnector } from "./connectors/types";
import type { TaskInstanceRecord, TaskInstanceStatus } from "../task-execution/types";
import type { DataSyncWorkflowInstance } from "./workflow";

export type DataSyncWriteMode = "UPSERT";

export type DataSyncType = "OFFLINE" | "REALTIME";

export interface DataSyncCapabilities {
  sources?: Array<Omit<SourceConnector, "type" | "databaseLabel"> & { connectorType: string }>;
  sinks?: Array<Omit<SinkConnector, "type" | "databaseLabel"> & { connectorType: string }>;
  realtimeSourceTypes: string[];
  offlineSourceTypes: string[];
  sinkTypes: string[];
}

export type DataSyncConnectorDirection = "SOURCE" | "SINK";
export type DataSyncConnectorOptionType = "INTEGER" | "DECIMAL" | "STRING" | "BOOLEAN";

export interface DataSyncConnectorOption {
  key: string;
  label: string;
  description: string;
  type: DataSyncConnectorOptionType;
  defaultValue: string | number | boolean | null;
  min?: number | null;
  max?: number | null;
  suffix?: string | null;
  placeholder?: string | null;
  group: string;
  groupLabel: string;
  required: boolean;
  advanced: boolean;
}

export interface DataSyncConnectorOptions {
  direction: DataSyncConnectorDirection;
  dbType: string;
  connectorType: string;
  options: DataSyncConnectorOption[];
  customOptionPrefixes: string[];
}

export type DataSyncScope = "SINGLE_TABLE" | "MULTI_TABLE" | "DATABASE";
export type DataSyncStep = "SCHEMA" | "FULL" | "INCREMENTAL";

export interface DataSyncTablePath {
  database?: string;
  schema?: string;
  table: string;
}

export interface DataSyncTableMapping {
  source: DataSyncTablePath;
  target: DataSyncTablePath;
  writeMode: "UPSERT";
}

export interface DataSyncTableResult {
  mappingIndex: number;
  step: "FULL" | "INCREMENTAL";
  status: "WAITING" | "RUNNING" | "FINISHED" | "FAILED" | "CANCELED";
  progressPercent: number | null;
  progressUnit: "SPLITS";
  readRows: number | null;
  committedRows: number | null;
  plannedSplits: number | null;
  completedSplits: number | null;
  failureCode: string | null;
  plannedTables?: number | null;
  completedTables?: number | null;
  action?: "PREPARED" | "VERIFIED" | null;
}

export interface DataSyncBatchReport {
  version: 1;
  observedAt: string;
  tables: DataSyncTableResult[];
}

export type DataSyncStageStatus =
  | "WAITING"
  | "RUNNING"
  | "FINISHED"
  | "FAILED"
  | "CANCELED"
  | "UNKNOWN";

export interface DataSyncStageResult {
  step: DataSyncStep;
  status: DataSyncStageStatus;
  progressPercent: number | null;
  progressUnit: "SPLITS" | "RECORDS" | "TABLES";
  readRows: number | null;
  committedRows: number | null;
  plannedSplits: number | null;
  completedSplits: number | null;
  failureCode: string | null;
  plannedTables?: number | null;
  completedTables?: number | null;
  action?: "PREPARED" | "VERIFIED" | null;
}

export interface DataSyncExecutionSummary {
  version: 2 | 3;
  observedAt: string;
  generation: number;
  restored: boolean;
  counterScope: "GENERATION" | "INSTANCE";
  phase: "SCHEMA" | "FULL" | "INCREMENTAL" | "INITIALIZING" | "SNAPSHOT" | "HANDOFF" | "STREAMING";
  checkpoints: { handoffId: number | null; completedId: number | null };
  stages: DataSyncStageResult[];
}

export interface DataSyncStageReport extends DataSyncExecutionSummary {
  tables: Array<{ mappingIndex: number; stages: DataSyncStageResult[] }>;
}

export type DataSyncExecutionReport = DataSyncBatchReport | DataSyncStageReport;

export type DataSyncTaskStatus = "OFFLINE" | "ONLINE";

/** A display-only projection. The persisted configuration is parameters.definition. */
export interface DataSyncTaskRecord {
  id: string;
  workflowCode: string;
  name: string;
  remark?: string;
  status: DataSyncTaskStatus | string;
  configurationError?: string;
  definitionVersion: number;
  revision: number;
  publishedVersion: number | null;
  updateBy?: string;
  createTime?: string;
  updateTime?: string;
  sourceConnector: string;
  sinkConnector: string;
  sourceProducesChangelog: boolean;
  sourceDataSourceId: string;
  targetDataSourceId: string;
  sourceDatabase?: string;
  sourceTable: string;
  targetDatabase?: string;
  targetTable: string;
  scope: DataSyncScope;
  steps: DataSyncStep[];
  syncType: DataSyncType | string;
  writeMode: DataSyncWriteMode;
  tableMappings: DataSyncTableMapping[];
  warningType?: "NONE" | "SUCCESS" | "FAILURE" | "ALL";
  warningGroupId?: number;
  alertRevision?: number;
}

export interface DataSyncTaskPageParams {
  pageNo: number;
  pageSize: number;
  keyword?: string;
  syncType?: DataSyncType;
  scope?: DataSyncScope;
  status?: DataSyncTaskStatus;
  sourceDataSourceId?: string;
  targetDataSourceId?: string;
}

/** An unreadable saved version is still a task row, but cannot perform runtime actions. */
export interface DataSyncUnreadableTaskRecord {
  id: string;
  name: string;
  status: DataSyncTaskStatus | string;
  definitionVersion: number;
  revision: number;
  publishedVersion: number | null;
  updateBy?: string;
  updateTime?: string;
  configurationError: string;
}

export type DataSyncTaskListRecord = DataSyncTaskRecord | DataSyncUnreadableTaskRecord;

/** Shared persisted Data Sync definition. Mode-specific types keep JDBC and CDC settings distinct. */
export type DataSyncSchemaChangeBehavior =
  | "ignore"
  | "lenient"
  | "try_evolve"
  | "evolve"
  | "exception";

export type DataSyncSchemaChangeEvent =
  | "create.table"
  | "add.column"
  | "alter.column.type"
  | "rename.column"
  | "drop.column"
  | "truncate.table"
  | "drop.table"
  | "alter.table.comment";

export interface DataSyncPipelineDefinition {
  source: Record<string, unknown> & {
    type: string;
    "datasource-id": string;
    tables: string;
    "tables.exclude"?: string;
  };
  sink: Record<string, unknown> & {
    type: string;
    "datasource-id": string;
    "exclude.schema.changes"?: DataSyncSchemaChangeEvent[];
  };
  route: Array<
    Record<string, unknown> & {
      "source-table": string;
      "sink-table": string;
    }
  >;
  pipeline: Record<string, unknown> & {
    "execution.runtime-mode": "BATCH" | "STREAMING";
    "schema.change.behavior"?: DataSyncSchemaChangeBehavior;
  };
  transform?: Array<Record<string, unknown>>;
}

export type DataSyncOfflinePipelineDefinition = Omit<
  DataSyncPipelineDefinition,
  "source" | "sink" | "pipeline"
> & {
  source: Omit<DataSyncPipelineDefinition["source"], "type"> & { type: string };
  sink: Omit<DataSyncPipelineDefinition["sink"], "exclude.schema.changes"> & {
    "exclude.schema.changes"?: never;
  };
  pipeline: Omit<
    DataSyncPipelineDefinition["pipeline"],
    "execution.runtime-mode" | "schema.change.behavior"
  > & {
    "execution.runtime-mode": "BATCH";
    "schema.change.behavior"?: never;
  };
};

export type DataSyncRealtimePipelineDefinition = Omit<DataSyncPipelineDefinition, "source"> & {
  source: Omit<DataSyncPipelineDefinition["source"], "type"> & {
    type: string;
  };
};

export interface DataSyncParameters {
  intent?: import("./sync-form").SyncForm;
  scope?: DataSyncScope;
  definition: DataSyncPipelineDefinition;
  warningType?: "NONE" | "SUCCESS" | "FAILURE" | "ALL";
  warningGroupId?: number;
  alertRevision?: number;
}

export interface TaskDefinitionRecord {
  id: string;
  workflowCode: string;
  name: string;
  taskType: string;
  status: DataSyncTaskStatus | string;
  definitionVersion: number;
  revision: number;
  publishedVersion: number | null;
  parameters: DataSyncParameters;
  remark?: string;
  createTime?: string;
  updateTime?: string;
  updateBy?: string;
}

export interface PublishTaskRequest {
  version: number;
  expectedRevision: number;
}

export type DataSyncInstanceStatus = TaskInstanceStatus;

export interface DataSyncTaskExecutionState {
  taskCode: string;
  workflow: DataSyncWorkflowInstance | null;
  taskInstance: DataSyncTaskInstanceRecord | null;
}

export interface DataSyncEndpointSnapshot {
  dataSourceId: string;
  dataSourceName?: string;
  dataSourceType?: string;
  database?: string;
  schema?: string;
  table: string;
}

export interface DataSyncDefinitionSnapshot {
  tableMappings?: DataSyncTableMapping[];
  taskId: string;
  scope?: DataSyncScope;
  steps?: DataSyncStep[];
  taskName: string;
  taskVersion: number;
  syncType?: DataSyncType | string;
  writeMode?: DataSyncWriteMode | string;
  source: DataSyncEndpointSnapshot;
  target: DataSyncEndpointSnapshot;
}

export interface DataSyncMetricsSnapshot {
  readRecords: number | null;
  snapshotRecords: number | null;
  incrementalRecords: number | null;
  insertRecords: number | null;
  updateRecords: number | null;
  deleteRecords: number | null;
  committedRecords: number | null;
  ddlEvents: number | null;
  errorRecords: number | null;
}

export interface DataSyncMetricsTableReport {
  sourceTable: string | null;
  sinkTable: string | null;
  metricsState: string;
  readRecords: number | null;
  snapshotRecords: number | null;
  incrementalRecords: number | null;
  insertRecords: number | null;
  updateRecords: number | null;
  deleteRecords: number | null;
  committedRecords: number | null;
  ddlEvents: number | null;
}

export interface DataSyncOffsetPoint {
  sourceKey: string;
  offsetType: string;
  displayValue: string;
  positionValue: string;
  positionDelta: string;
  unit?: string | null;
  sequence: number;
  collectedAt: number;
}

export interface DataSyncMetricsExecutionReport {
  executionId: string;
  jobId: string;
  deploymentMode: string;
  clusterId: string | null;
  executionState: string;
  metricsState: string;
  latestSequence: number | null;
  finalSequence: number | null;
  latestCollectedAt: number | null;
  finalCollectedAt: number | null;
  finalized: boolean;
  metricsError: string | null;
  latestSnapshot: DataSyncMetricsSnapshot | null;
  finalSnapshot: DataSyncMetricsSnapshot | null;
  tables: DataSyncMetricsTableReport[];
  offsetPoints?: DataSyncOffsetPoint[];
}

export type DataSyncInstanceAction = "STOP" | "RESUME" | "RECOVER_FAILURE" | "RERUN";

export interface DataSyncInstanceActionMetadata {
  workflowStatus?: string | null;
  currentAttempt?: boolean;
  availableActions?: DataSyncInstanceAction[];
  recoveryPointAvailable?: boolean;
  recoveryPointTime?: string | null;
  recoveryPointUsedByWorkflowInstanceId?: number | null;
  recoveryPointUsedByInstanceId?: number | null;
  recoveryUnavailableReason?: string | null;
  scheduledTime?: string | null;
}

export interface DataSyncInstanceActionResult {
  action: DataSyncInstanceAction;
  sourceInstanceId: number;
  newWorkflowInstanceId?: number | null;
}

/** Latest task instance enriched with server-authoritative lifecycle actions. */
export interface DataSyncTaskInstanceRecord
  extends TaskInstanceRecord, DataSyncInstanceActionMetadata {}

export interface DataSyncInstanceRecord extends DataSyncInstanceActionMetadata {
  executionReport?: DataSyncExecutionReport;
  metricsReport?: DataSyncMetricsExecutionReport | null;
  metricsReportError?: string;
  workflowInstanceId?: number;
  id: string;
  scope: DataSyncScope;
  steps: DataSyncStep[];
  taskId: string;
  taskName: string;
  taskVersion: number;
  syncType: DataSyncType | string;
  triggerType?: string;
  scheduledTime?: string | null;
  status: DataSyncInstanceStatus;
  progressPercent?: number;
  runtimeEngine?: string;
  runtimeId?: string;
  readRows?: number;
  writeRows?: number;
  startTime?: string;
  finishTime?: string;
  errorCode?: number;
  errorMessage?: string;
  definitionSnapshot?: DataSyncDefinitionSnapshot;
  createTime?: string;
  updateTime?: string;
}

export interface DataSyncInstanceSummary extends DataSyncInstanceActionMetadata {
  id: string;
  workflowInstanceId?: number;
  taskId: string;
  taskName: string;
  taskVersion: number;
  syncType: DataSyncType;
  triggerType?: string;
  status: DataSyncInstanceStatus;
  startTime?: string;
  finishTime?: string;
  createTime?: string;
}

export interface DataSyncInstancePageParams {
  pageNo: number;
  pageSize: number;
  taskId?: string;
  syncType?: DataSyncType;
  keyword?: string;
  status?: DataSyncInstanceStatus;
  activeOnly?: boolean;
  triggerType?: string;
  startTimeStart?: string;
  startTimeEnd?: string;
}
