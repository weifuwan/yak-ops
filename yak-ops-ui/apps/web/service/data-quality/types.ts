export type DataQualityRuleScope = "TABLE" | "COLUMN";

export type DataQualityComparisonOperator = "GT" | "GTE" | "EQ" | "LTE" | "LT";

export type DataQualityCheckResult =
  | "PASSED"
  | "ORANGE"
  | "RED"
  | "CHECK_FAILED"
  | "RUNNING"
  | "NOT_RUN";

export type DataQualityExecutionStatus = "WAITING" | "RUNNING" | "SUCCESS" | "FAILED" | "CANCELED";

export type DataQualityTriggerType = "MANUAL" | "WORKFLOW_TASK";

export type DataQualitySeverity = "STRONG" | "WEAK";

export type DataQualityCompareMode = "FIXED" | "PERIOD_DIFF" | "PERIOD_RATIO";

export type DataQualityThresholdLevel = "NORMAL" | "ORANGE" | "RED";

export type DataQualityQualityDimension =
  | "COMPLETENESS"
  | "ACCURACY"
  | "CONSISTENCY"
  | "TIMELINESS"
  | "UNIQUENESS"
  | "VALIDITY"
  | "CUSTOM";

export type DataQualityIssueDisposition = "NONE" | "ALERT" | "BLOCK" | "BLOCK_AND_ALERT";

export type DataQualityHandleStatus = "NONE" | "UNHANDLED" | "HANDLED";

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
  tableOwner?: string | null;
  publishId: string;
  publishVersionNumber?: number | null;
  datasourceId: number;
  datasourceName?: string | null;
  databaseName?: string | null;
  targetTable: string;
  publishTime?: DateValue | null;
  tableCreateTime?: DateValue | null;
  fieldCount?: number | null;
  ruleCount?: number | null;
  enabledRuleCount?: number | null;
  linkedRuleCount?: number | null;
  monitorCount?: number | null;
  fields?: DataQualityTableField[] | null;
}

export interface DataQualityRuleThreshold {
  level: DataQualityThresholdLevel;
  operator: DataQualityComparisonOperator;
  value: string;
  operatorSymbol?: string | null;
}

export interface DataQualityRuleTemplateParam {
  key: string;
  label: string;
  type: "TEXT" | "NUMBER" | "ENUM_VALUES" | "SQL";
  required: boolean;
  placeholder?: string | null;
  defaultValue?: string | null;
}

export interface DataQualityRuleTemplate {
  code: string;
  name: string;
  category: string;
  qualityDimension: DataQualityQualityDimension;
  qualityDimensionLabel: string;
  ruleScope: DataQualityRuleScope;
  ruleCount: number;
  description: string;
  unit?: string | null;
  supportsHistoricalBaseline?: boolean | null;
  params: DataQualityRuleTemplateParam[];
  defaultThresholds: DataQualityRuleThreshold[];
}

export interface DataQualityRulePayload {
  dimensionTableId?: string;
  fieldName?: string | null;
  ruleName: string;
  templateCode: string;
  qualityDimension?: DataQualityQualityDimension | null;
  severity?: DataQualitySeverity | null;
  compareMode?: DataQualityCompareMode;
  baselineDays?: number;
  thresholds: DataQualityRuleThreshold[];
  params?: Record<string, unknown>;
  description?: string | null;
  enabled?: boolean;
  owner?: string | null;
}

export interface DataQualityRule {
  id: number;
  dimensionTableId: string;
  fieldName?: string | null;
  ruleName: string;
  templateCode: string;
  templateName: string;
  templateCategory?: string | null;
  ruleScope: DataQualityRuleScope;
  qualityDimension: DataQualityQualityDimension;
  qualityDimensionLabel?: string | null;
  severity: DataQualitySeverity;
  compareMode?: DataQualityCompareMode | null;
  baselineDays?: number | null;
  thresholds: DataQualityRuleThreshold[];
  thresholdSummary?: string | null;
  params: Record<string, unknown>;
  description?: string | null;
  enabled: boolean;
  configSource?: string | null;
  ownerName?: string | null;
  datasourceName?: string | null;
  databaseName?: string | null;
  tableName?: string | null;
  tableCnName?: string | null;
  publishId?: string | null;
  createTime?: DateValue | null;
  updateTime?: DateValue | null;
  tags?: DataQualityTag[];
}

export interface DataQualityRuleBatchGeneratePayload {
  templateCode: string;
  nameSuffix?: string;
  description?: string | null;
  qualityDimension?: DataQualityQualityDimension;
  severity?: DataQualitySeverity;
  thresholds: DataQualityRuleThreshold[];
  params?: Record<string, unknown>;
  enabled?: boolean;
  dimensionTableIds: string[];
  fieldNames?: Record<string, string>;
  monitorIds?: Record<string, number>;
}

export interface DataQualityRuleBatchGenerateResult {
  createdCount: number;
  skippedCount: number;
  created: DataQualityRule[];
  skipped: string[];
}

export interface DataQualityTag {
  id: number;
  tagName: string;
  color?: string | null;
  createTime?: DateValue | null;
}

export interface DataQualityTagPayload {
  tagName: string;
  color?: string | null;
}

export interface DataQualityTagAssignmentPayload {
  ids: number[];
  addTagIds?: number[];
  removeTagIds?: number[];
}

export interface DataQualityRuleListParams {
  pageNo: number;
  pageSize: number;
  keyword?: string;
  tableKeyword?: string;
  templateCode?: string;
  ruleScope?: DataQualityRuleScope;
  severity?: DataQualitySeverity;
  qualityDimension?: DataQualityQualityDimension;
  enabled?: boolean;
  datasourceId?: number;
  dimensionTableId?: string;
  monitorId?: number;
  linked?: boolean;
  tagId?: number;
}

export interface DataQualityMonitorCompareDataset {
  compareName: string;
  dimensionTableId: string;
  filterCondition?: string | null;
}

export interface DataQualityMonitor {
  id: number;
  monitorName: string;
  description?: string | null;
  dimensionTableId: string;
  dimensionTableName?: string | null;
  tableCnName?: string | null;
  datasourceId?: number | null;
  datasourceName?: string | null;
  databaseName?: string | null;
  tableName?: string | null;
  tableOwner?: string | null;
  whereClause?: string | null;
  ownerName: string;
  blockEnforcementEnabled?: boolean | null;
  blockPolicy: string[];
  alertPolicy: string[];
  alertGroupId?: number | null;
  workerGroup?: string | null;
  tenantCode?: string | null;
  ruleCount: number;
  enabledRuleCount: number;
  taskCode: number;
  workflowDefinitionCode: number;
  revision: number;
  lastCheckResult: DataQualityCheckResult;
  lastTriggerType?: DataQualityTriggerType | null;
  lastExecutionNo?: string | null;
  lastRunTime?: DateValue | null;
  createTime?: DateValue | null;
  updateTime?: DateValue | null;
  tags?: DataQualityTag[];
  compareDatasets?: DataQualityMonitorCompareDataset[];
  rules: DataQualityRule[];
}

export interface DataQualityMonitorPayload {
  monitorName: string;
  description?: string | null;
  dimensionTableId: string;
  whereClause?: string | null;
  owner?: string | null;
  expectedRevision?: number;
  ruleIds?: number[];
  newRules?: DataQualityRulePayload[];
  compareDatasets?: DataQualityMonitorCompareDataset[];
  blockEnforcementEnabled?: boolean;
  blockPolicy?: string[];
  alertPolicy?: string[];
  alertGroupId?: number | null;
  workerGroup?: string;
  tenantCode?: string;
}

export interface DataQualityMonitorListParams {
  pageNo: number;
  pageSize: number;
  keyword?: string;
  tableKeyword?: string;
  datasourceId?: number;
  owner?: string;
  dimensionTableId?: string;
  tagId?: number;
}

export interface DataQualityIssueHandling {
  id: number;
  executionId: number;
  ruleExecutionId: number;
  ruleId?: number | null;
  handlingType: string;
  feedbackType?: string | null;
  content: string;
  handlerName: string;
  handleTime?: DateValue | null;
  createTime?: DateValue | null;
}

export interface DataQualityIssueHandlingPayload {
  handlingType?: string;
  feedbackType?: string;
  content: string;
}

export interface DataQualityRuleExecution {
  id: number;
  executionId: number;
  ruleId?: number | null;
  ruleName: string;
  templateCode?: string | null;
  templateName?: string | null;
  ruleScope?: DataQualityRuleScope | null;
  qualityDimension?: DataQualityQualityDimension | null;
  qualityDimensionLabel?: string | null;
  severity?: DataQualitySeverity | null;
  fieldName?: string | null;
  thresholdSummary?: string | null;
  thresholds?: DataQualityRuleThreshold[] | null;
  checkResult: DataQualityCheckResult;
  issueDisposition?: DataQualityIssueDisposition | null;
  handleStatus?: DataQualityHandleStatus | null;
  handlingCount?: number | null;
  handlingRecords?: DataQualityIssueHandling[] | null;
  metricValue?: string | null;
  rawMetricValue?: string | null;
  baselineValue?: string | null;
  baselineDate?: DateValue | null;
  baselineMissing?: boolean | null;
  compareMetricValue?: string | null;
  compareSql?: string | null;
  resultMessage?: string | null;
  executedSql?: string | null;
  errorMessage?: string | null;
  startedAt?: DateValue | null;
  finishedAt?: DateValue | null;
  durationMs?: number | null;
  createTime?: DateValue | null;
}

export interface DataQualityExecution {
  id: number;
  executionNo: string;
  monitorId: number;
  monitorName: string;
  dimensionTableId: string;
  publishId?: string | null;
  datasourceId: number;
  datasourceName?: string | null;
  databaseName?: string | null;
  tableName: string;
  tableCnName?: string | null;
  whereClause?: string | null;
  tableOwner?: string | null;
  monitorOwner?: string | null;
  businessDate?: DateValue | null;
  triggerType: DataQualityTriggerType;
  sourceWorkflowDefinitionCode?: number | null;
  sourceTaskCode?: number | null;
  sourceWorkflowInstanceId?: number | null;
  sourceTaskInstanceId?: number | null;
  taskInstanceId?: number | null;
  workflowInstanceId?: number | null;
  executionStatus: DataQualityExecutionStatus;
  checkResult: DataQualityCheckResult;
  totalRules: number;
  passedRules: number;
  orangeRules: number;
  redRules: number;
  checkFailedRules: number;
  notRunRules: number;
  unhandledRules?: number | null;
  issueDisposition: DataQualityIssueDisposition;
  operatorName: string;
  queuedAt: DateValue;
  startedAt?: DateValue | null;
  finishedAt?: DateValue | null;
  durationMs?: number | null;
  errorMessage?: string | null;
  createTime?: DateValue | null;
  updateTime?: DateValue | null;
  rules?: DataQualityRuleExecution[] | null;
  tags?: DataQualityTag[];
}

export interface DataQualityExecutionListParams {
  pageNo: number;
  pageSize: number;
  monitorId?: number;
  dimensionTableId?: string;
  datasourceId?: number;
  keyword?: string;
  executionStatus?: DataQualityExecutionStatus;
  checkResult?: DataQualityCheckResult;
  triggerType?: DataQualityTriggerType;
  hasUnhandledIssue?: boolean;
  tagId?: number;
  startTime?: string;
  endTime?: string;
}

export interface DataQualityRunRecord {
  id: number;
  executionId: number;
  executionNo: string;
  ruleId?: number | null;
  ruleName: string;
  templateCode?: string | null;
  templateName?: string | null;
  ruleScope?: DataQualityRuleScope | null;
  qualityDimension?: DataQualityQualityDimension | null;
  qualityDimensionLabel?: string | null;
  severity?: DataQualitySeverity | null;
  fieldName?: string | null;
  thresholdSummary?: string | null;
  thresholds?: DataQualityRuleThreshold[] | null;
  checkResult: DataQualityCheckResult;
  issueDisposition?: DataQualityIssueDisposition | null;
  handleStatus?: DataQualityHandleStatus | null;
  handlingCount?: number | null;
  latestHandlerName?: string | null;
  latestHandleTime?: DateValue | null;
  latestHandlingContent?: string | null;
  metricValue?: string | null;
  resultMessage?: string | null;
  executedSql?: string | null;
  errorMessage?: string | null;
  startedAt?: DateValue | null;
  finishedAt?: DateValue | null;
  durationMs?: number | null;
  monitorId?: number | null;
  monitorName?: string | null;
  dimensionTableId?: string | null;
  datasourceId?: number | null;
  datasourceName?: string | null;
  databaseName?: string | null;
  tableName?: string | null;
  tableCnName?: string | null;
  tableOwner?: string | null;
  businessDate?: DateValue | null;
  triggerType?: DataQualityTriggerType | null;
  sourceTaskInstanceId?: number | null;
  taskInstanceId?: number | null;
  workflowInstanceId?: number | null;
  tags?: DataQualityTag[];
}

export interface DataQualityRunRecordListParams {
  pageNo: number;
  pageSize: number;
  ruleId?: number;
  monitorId?: number;
  dimensionTableId?: string;
  datasourceId?: number;
  ruleKeyword?: string;
  tableKeyword?: string;
  templateCode?: string;
  qualityDimension?: DataQualityQualityDimension;
  checkResult?: DataQualityCheckResult;
  issueDisposition?: DataQualityIssueDisposition;
  handleStatus?: DataQualityHandleStatus;
  problemOnly?: boolean;
  severity?: DataQualitySeverity;
  ruleScope?: DataQualityRuleScope;
  tagId?: number;
  startTime?: string;
  endTime?: string;
}

export interface DataQualityTableListParams {
  pageNo: number;
  pageSize: number;
  keyword?: string;
  datasourceId?: number;
  owner?: string;
  unconfiguredOnly?: boolean;
  unenabledRuleOnly?: boolean;
  monitorMissingOnly?: boolean;
}

export interface DataQualityOverviewParams {
  datasourceId?: number;
  startDate?: string;
  endDate?: string;
  dimensionTableId?: string;
}

export interface DataQualityOverviewDimensionStat {
  qualityDimension?: string | null;
  qualityDimensionLabel?: string | null;
  detectedCount: number;
  passedCount: number;
  problemCount: number;
  passRate?: number | null;
}

export interface DataQualityOverviewTrendPoint {
  businessDate?: string | null;
  totalCount: number;
  passedCount: number;
  orangeCount: number;
  redCount: number;
  checkFailedCount: number;
}

export interface DataQualityOverviewProblemTable {
  dimensionTableId?: string | null;
  tableName?: string | null;
  tableCnName?: string | null;
  datasourceName?: string | null;
  databaseName?: string | null;
  problemRuleCount: number;
  strongProblemRuleCount: number;
}

export interface DataQualityOverviewProblemOwner {
  ownerName?: string | null;
  problemRuleCount: number;
  blockRuleCount: number;
  checkedRuleCount: number;
  problemTableCount: number;
}

export interface DataQualityOverviewProblemRule {
  ruleId?: number | null;
  ruleName?: string | null;
  templateName?: string | null;
  ruleScope?: DataQualityRuleScope | null;
  qualityDimension?: DataQualityQualityDimension | null;
  qualityDimensionLabel?: string | null;
  severity?: DataQualitySeverity | null;
  fieldName?: string | null;
  ownerName?: string | null;
  checkResult: DataQualityCheckResult;
  metricValue?: string | null;
  resultMessage?: string | null;
  businessDate?: string | null;
}

export interface DataQualityOverviewConfigGap {
  dimensionTableId?: string | null;
  tableName?: string | null;
  tableCnName?: string | null;
  tableOwner?: string | null;
  datasourceId?: number | null;
  datasourceName?: string | null;
  databaseName?: string | null;
  ruleCount: number;
  enabledRuleCount: number;
  monitorMissing: boolean;
  alertMissingMonitorCount: number;
}

export interface DataQualityOverview {
  ruleCount: number;
  enabledRuleCount: number;
  monitorCount: number;
  executionCount: number;
  activeExecutionCount: number;
  passedExecutionCount: number;
  orangeExecutionCount: number;
  redExecutionCount: number;
  checkFailedExecutionCount: number;
  publishedTableCount: number;
  configuredTableCount: number;
  enabledRuleTableCount: number;
  checkedTableCount: number;
  problemTableCount: number;
  strongProblemTableCount: number;
  weakProblemTableCount: number;
  passRate?: number | null;
  detectedRuleCount: number;
  passedRuleCount: number;
  orangeRuleCount: number;
  redRuleCount: number;
  checkFailedRuleCount: number;
  strongProblemCount: number;
  weakProblemCount: number;
  strongRedRuleCount: number;
  strongOrangeRuleCount: number;
  strongCheckFailedRuleCount: number;
  weakRedRuleCount: number;
  weakOrangeRuleCount: number;
  weakCheckFailedRuleCount: number;
  unconfiguredTableCount: number;
  unenabledRuleTableCount: number;
  monitorMissingTableCount: number;
  alertMissingMonitorCount: number;
  recentExecutions: DataQualityExecution[];
  recentProblems: DataQualityExecution[];
  dimensions: DataQualityOverviewDimensionStat[];
  fieldStats: {
    fieldName: string;
    qualityDimension?: string | null;
    detectedCount: number;
    passedCount: number;
  }[];
  dimensionTrend: {
    qualityDimension?: string | null;
    businessDate: string;
    totalCount: number;
    passedCount: number;
  }[];
  trend: DataQualityOverviewTrendPoint[];
  executionTrend: {
    businessDate: string;
    executionStatus: DataQualityExecutionStatus;
    executionCount: number;
  }[];
  topProblemTables: DataQualityOverviewProblemTable[];
  topProblemOwners: DataQualityOverviewProblemOwner[];
  problemRules: DataQualityOverviewProblemRule[];
  configGaps: DataQualityOverviewConfigGap[];
}
