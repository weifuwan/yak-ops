export type DataQualityRuleType =
  | "TABLE_ROW_COUNT"
  | "COLUMN_NOT_NULL"
  | "COLUMN_UNIQUE"
  | "COLUMN_RANGE"
  | "COLUMN_ENUM"
  | "CUSTOM_SQL";

export type DataQualityRuleScope = "TABLE" | "COLUMN";

export type DataQualityComparisonOperator = "GT" | "GTE" | "EQ" | "LTE" | "LT" | "BETWEEN";

export type DataQualityCheckResult = "PASSED" | "NOT_PASSED" | "ERROR" | "RUNNING" | "NOT_RUN";

export type DataQualityExecutionStatus = "WAITING" | "RUNNING" | "SUCCESS" | "FAILED" | "CANCELED";

export type DataQualityTriggerType = "MANUAL" | "SCHEDULE" | "WORKFLOW";

export type DataQualityRuleFailureAction = "CONTINUE" | "STOP";

export type DataQualityRunMode = "MANUAL" | "SCHEDULE";

export type DataQualityWarningType = "NONE" | "SUCCESS" | "FAILURE" | "ALL";

export type DateValue = string | number;

export interface DataQualityTableField {
  fieldId: string;
  fieldName: string;
  cnName?: string | null;
  dataType?: string | null;
  length?: number | null;
  precision?: number | null;
  scale?: number | null;
  canNull?: boolean | null;
  primaryFlag?: boolean | null;
  remark?: string | null;
  ordinal?: number | null;
}

export interface DataQualityTable {
  dimensionTableId: string;
  dimensionTableName?: string | null;
  tableCnName?: string | null;
  remark?: string | null;
  publishId: string;
  publishVersionNumber?: number | null;
  datasourceId: number;
  datasourceName?: string | null;
  databaseName?: string | null;
  targetTable: string;
  publishTime?: DateValue | null;
  fieldCount?: number | null;
  fields?: DataQualityTableField[] | null;
}

export interface DataQualityMonitorRule {
  id?: number;
  templateId?: number | null;
  templateCode: string;
  ruleName: string;
  ruleType: DataQualityRuleType;
  ruleScope?: DataQualityRuleScope | null;
  qualityDimension?: string | null;
  columnName?: string | null;
  comparisonOperator: DataQualityComparisonOperator;
  threshold?: number | string | null;
  thresholdEnd?: number | string | null;
  enumValues?: string[] | null;
  customSql?: string | null;
  enabled?: boolean | null;
  sortOrder?: number | null;
}

export interface DataQualityMonitorSettings {
  runMode: DataQualityRunMode;
  cronExpression?: string | null;
  scheduleStartTime?: DateValue | null;
  scheduleEndTime?: DateValue | null;
  scheduleTimezone?: string | null;
  ruleFailureAction: DataQualityRuleFailureAction;
  warningType: DataQualityWarningType;
  warningGroupId?: number | null;
  workerGroup: string;
  tenantCode: string;
}

export interface DataQualityMonitor {
  id: number;
  monitorName: string;
  description?: string | null;
  dimensionTableId: string;
  dimensionTableName?: string | null;
  publishId: string;
  latestPublishId?: string | null;
  stale: boolean;
  datasourceId: number;
  datasourceName?: string | null;
  databaseName?: string | null;
  tableName: string;
  tableCnName?: string | null;
  whereClause?: string | null;
  owner: string;
  enabled: boolean;
  activeExecution?: boolean;
  taskCode: number;
  workflowDefinitionCode: number;
  revision: number;
  lastResult: DataQualityCheckResult;
  lastExecutionNo?: string | null;
  lastRunTime?: DateValue | null;
  createdBy?: string | null;
  updatedBy?: string | null;
  createTime?: DateValue | null;
  updateTime?: DateValue | null;
  settings?: DataQualityMonitorSettings | null;
  rules?: DataQualityMonitorRule[] | null;
}

export interface DataQualityMonitorRulePayload {
  templateId?: number | null;
  templateCode: string;
  ruleName: string;
  ruleType: DataQualityRuleType;
  columnName?: string | null;
  comparisonOperator?: DataQualityComparisonOperator | null;
  threshold?: number | string | null;
  thresholdEnd?: number | string | null;
  enumValues?: string[];
  customSql?: string | null;
  enabled: boolean;
  sortOrder: number;
}

export interface DataQualityMonitorPayload {
  monitorName: string;
  description?: string | null;
  dimensionTableId: string;
  whereClause?: string | null;
  owner?: string | null;
  expectedRevision?: number;
  rules: DataQualityMonitorRulePayload[];
  settings: {
    runMode: DataQualityRunMode;
    cronExpression?: string | null;
    scheduleStartTime?: DateValue | null;
    scheduleEndTime?: DateValue | null;
    scheduleTimezone?: string | null;
    ruleFailureAction: DataQualityRuleFailureAction;
    warningType: DataQualityWarningType;
    warningGroupId?: number | null;
    workerGroup: string;
    tenantCode: string;
  };
}

export interface DataQualityRuleExecution {
  id: number;
  ruleId?: number | null;
  ruleName: string;
  templateCode?: string | null;
  ruleType?: DataQualityRuleType | null;
  columnName?: string | null;
  checkResult: DataQualityCheckResult;
  metricValue?: string | null;
  expectedValue?: string | null;
  executedSql?: string | null;
  errorMessage?: string | null;
  durationMs?: number | null;
  createTime?: DateValue | null;
}

export interface DataQualityExecution {
  id: number;
  executionNo: string;
  monitorId: number;
  monitorName: string;
  dimensionTableId?: string | null;
  publishId?: string | null;
  datasourceId: number;
  datasourceName?: string | null;
  databaseName?: string | null;
  tableName: string;
  triggerType: DataQualityTriggerType;
  taskInstanceId?: number | null;
  workflowInstanceId?: number | null;
  executionStatus: DataQualityExecutionStatus;
  checkResult: DataQualityCheckResult;
  totalRules: number;
  passedRules: number;
  failedRules: number;
  errorRules: number;
  notRunRules: number;
  operatorName: string;
  queuedAt: DateValue;
  startedAt?: DateValue | null;
  finishedAt?: DateValue | null;
  durationMs?: number | null;
  errorMessage?: string | null;
  createTime?: DateValue | null;
  updateTime?: DateValue | null;
  rules?: DataQualityRuleExecution[] | null;
}

export interface DataQualityTrendPoint {
  day: string;
  passed: number;
  notPassed: number;
  error: number;
}

export interface DataQualityOverview {
  monitorCount: number;
  enabledMonitorCount: number;
  disabledMonitorCount: number;
  monitorPassedCount: number;
  monitorNotPassedCount: number;
  monitorErrorCount: number;
  monitorNotRunCount: number;
  executionCount: number;
  activeExecutionCount: number;
  passedExecutionCount: number;
  notPassedExecutionCount: number;
  errorExecutionCount: number;
  recentExecutions: DataQualityExecution[];
  recentFailures: DataQualityExecution[];
  trend: DataQualityTrendPoint[];
}

export interface DataQualityTaskParams {
  monitorId: number;
  monitorName: string;
  dimensionTableId: string;
  publishId: string;
  datasource: number;
  datasourceName?: string | null;
  type: string;
  database?: string | null;
  table: string;
  tableCnName?: string | null;
  whereClause?: string | null;
  owner?: string | null;
  ruleFailureAction: DataQualityRuleFailureAction;
  queryTimeoutSeconds: number;
  rules: DataQualityMonitorRule[];
}

export interface DataQualityMonitorListParams {
  pageNo: number;
  pageSize: number;
  keyword?: string;
  enabled?: boolean;
  lastResult?: DataQualityCheckResult;
  dimensionTableId?: string;
}

export interface DataQualityExecutionListParams {
  pageNo: number;
  pageSize: number;
  monitorId?: number;
  status?: DataQualityExecutionStatus;
  result?: DataQualityCheckResult;
  triggerType?: DataQualityTriggerType;
  startTime?: string;
  endTime?: string;
}

export interface DataQualityRuleTemplate {
  id?: number | null;
  templateCode: string;
  templateName: string;
  description?: string | null;
  ruleType: DataQualityRuleType;
  ruleScope?: DataQualityRuleScope | null;
  qualityDimension?: string | null;
  builtin: boolean;
  enabled: boolean;
  sortOrder?: number | null;
  folderId?: number | null;
  folderName?: string | null;
  comparisonOperator?: DataQualityComparisonOperator | null;
  threshold?: number | string | null;
  thresholdEnd?: number | string | null;
  enumValues?: string[] | null;
  customSql?: string | null;
  createdBy?: string | null;
  createTime?: DateValue | null;
  updateTime?: DateValue | null;
}

export interface DataQualityRuleTemplatePayload {
  templateCode: string;
  templateName: string;
  description?: string | null;
  ruleType: DataQualityRuleType;
  ruleScope?: DataQualityRuleScope | null;
  qualityDimension?: string | null;
  folderId?: number | null;
  enabled: boolean;
  sortOrder: number;
  comparisonOperator?: DataQualityComparisonOperator | null;
  threshold?: number | string | null;
  thresholdEnd?: number | string | null;
  enumValues?: string[];
  customSql?: string | null;
}

export interface DataQualityTemplateFolder {
  id: number;
  parentId: number;
  folderName: string;
  sortOrder: number;
  createdBy?: string | null;
  createTime?: DateValue | null;
  updateTime?: DateValue | null;
}

export interface DataQualityTemplateFolderPayload {
  folderName: string;
  parentId?: number | null;
  sortOrder: number;
}
