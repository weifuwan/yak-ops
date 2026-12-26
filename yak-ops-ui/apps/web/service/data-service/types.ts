export type DataServiceAuthMode = "NONE" | "API_KEY";
export type DataServiceVisibility = "PROJECT" | "PRIVATE";
export type DataServiceFilterEngine = "FUNCTION" | "SPEL";
export type DataServiceMaskType = "PHONE" | "EMAIL" | "ID_CARD" | "NAME" | "BANK_CARD" | "CUSTOM";
export type DataServiceIpAccessMode = "NONE" | "ALLOWLIST" | "DENYLIST";
export type DataServiceIpAccessRuleType = "ALLOWLIST" | "DENYLIST";
export type DataServiceSchemaType =
  | "STRING"
  | "INTEGER"
  | "NUMBER"
  | "BOOLEAN"
  | "DATE"
  | "DATETIME"
  | "OBJECT";

export interface DataServiceRequestFilterRule {
  target: string;
  engine: DataServiceFilterEngine | string;
  expression: string;
}

export interface DataServiceResponseMaskRule {
  field: string;
  policyId?: number | null;
  type?: DataServiceMaskType | string | null;
  pattern?: string | null;
  replacement?: string | null;
}

export interface DataServiceMaskPolicy {
  id: number;
  projectCode: number;
  name: string;
  maskType: DataServiceMaskType | string;
  pattern?: string | null;
  replacement?: string | null;
  description?: string | null;
  builtin: boolean;
  enabled: boolean;
  createTime?: string | null;
  updateTime?: string | null;
}

export interface DataServiceMaskPolicyPayload {
  name: string;
  maskType: DataServiceMaskType | string;
  pattern?: string | null;
  replacement?: string | null;
  description?: string | null;
  enabled?: boolean;
}

export interface DataServiceResponseFilter {
  includeFields: string[];
  excludeFields: string[];
  masks: DataServiceResponseMaskRule[];
}

export interface DataServiceFilterConfig {
  request: DataServiceRequestFilterRule[];
  response: DataServiceResponseFilter;
}

export interface DataServiceApiPayload {
  name: string;
  path: string;
  dataSourceId: number;
  sql: string;
  maxRows?: number;
  timeoutSeconds?: number;
  paginationEnabled?: boolean;
  enabled?: boolean;
  description?: string | null;
  filterConfig?: DataServiceFilterConfig | null;
  directory?: string | null;
  tags?: string[];
  owner?: string | null;
  visibility?: DataServiceVisibility;
}

export interface DataServiceApi {
  id: number;
  name: string;
  path: string;
  runtimePath: string;
  dataSourceId: number;
  sql: string;
  parameterNames: string[];
  maxRows: number;
  timeoutSeconds: number;
  paginationEnabled: boolean;
  enabled: boolean;
  publishedVersionId?: number | null;
  publishedVersionNo?: number | null;
  draftDirty?: boolean | null;
  authMode: DataServiceAuthMode;
  cacheEnabled: boolean;
  cacheTtlSeconds: number;
  cacheMaxEntries: number;
  circuitBreakerEnabled: boolean;
  failureThreshold: number;
  recoverySeconds: number;
  description?: string | null;
  filterConfig?: DataServiceFilterConfig | null;
  directory?: string | null;
  tags?: string[];
  owner?: string | null;
  visibility?: DataServiceVisibility;
  sourceType?: string | null;
  sourceRef?: string | null;
  createTime?: string | null;
  updateTime?: string | null;
}

export interface DataServiceSqlPrecheckResult {
  valid: boolean;
  dynamic: boolean;
  message: string;
  parameterNames: string[];
  previewSql?: string | null;
  dataSourceName?: string | null;
  existenceChecked?: boolean;
  existenceMessage?: string | null;
  technicalDetail?: string | null;
}

export interface DataServiceKeyPayload {
  name: string;
  rateLimitPerMinute?: number;
  expiresAt?: string | null;
}

export interface DataServiceKey {
  id: number;
  apiId?: number | null;
  consumerId?: number | null;
  name: string;
  keyPrefix: string;
  enabled: boolean;
  rateLimitPerMinute: number;
  expiresAt?: string | null;
  lastUsedAt?: string | null;
  createTime?: string | null;
  updateTime?: string | null;
}

export interface CreatedDataServiceKey {
  key: DataServiceKey;
  secret: string;
}

export interface DataServiceConsumerPayload {
  name: string;
  description?: string | null;
  enabled?: boolean;
  defaultRateLimitPerMinute?: number;
}

export interface DataServiceConsumerAccessPayload {
  accessScope: "ALL" | "SELECTED";
  apiIds: number[];
}

export interface DataServiceConsumer {
  id: number;
  name: string;
  description?: string | null;
  enabled: boolean;
  accessScope: "ALL" | "SELECTED";
  apiIds: number[];
  apiCount: number;
  keyCount: number;
  activeKeyCount: number;
  ipAccessMode: DataServiceIpAccessMode;
  ipRuleCount: number;
  defaultRateLimitPerMinute: number;
  createTime?: string | null;
  updateTime?: string | null;
}

export interface DataServiceConsumerUsageTrendPoint {
  time: string;
  calls: number;
  successCalls: number;
  failureCalls: number;
  averageDurationMs: number;
}

export interface DataServiceConsumerUsageApi {
  apiId: number;
  name: string;
  path: string;
  calls: number;
  successRate: number;
  averageDurationMs: number;
}

export interface DataServiceConsumerUsageKey {
  keyId: number;
  name: string;
  keyPrefix: string;
  enabled: boolean;
  rateLimitPerMinute: number;
  expiresAt?: string | null;
  lastUsedAt?: string | null;
  calls: number;
}

export interface DataServiceConsumerUsage {
  consumerId: number;
  consumerName: string;
  range: "24h" | "7d" | "30d";
  startTime: string;
  endTime: string;
  totalCalls: number;
  successCalls: number;
  failureCalls: number;
  successRate: number;
  averageDurationMs: number;
  totalRows: number;
  trend: DataServiceConsumerUsageTrendPoint[];
  topApis: DataServiceConsumerUsageApi[];
  keys: DataServiceConsumerUsageKey[];
}

export interface DataServiceIpAccessRulePayload {
  ruleType: DataServiceIpAccessRuleType;
  networkCidr: string;
  description?: string | null;
  enabled?: boolean;
  expiresAt?: string | null;
}

export interface DataServiceIpAccessRule {
  id: number;
  apiId?: number | null;
  consumerId?: number | null;
  ruleType: DataServiceIpAccessRuleType;
  networkCidr: string;
  description?: string | null;
  enabled: boolean;
  expiresAt?: string | null;
  createTime?: string | null;
  updateTime?: string | null;
}

export interface DataServiceIpAccessPolicy {
  mode: DataServiceIpAccessMode;
  rules: DataServiceIpAccessRule[];
}

export interface DataServiceVersion {
  id: number;
  apiId: number;
  versionNo: number;
  name: string;
  path: string;
  runtimePath: string;
  dataSourceId: number;
  sql: string;
  parameterNames: string[];
  maxRows: number;
  timeoutSeconds: number;
  paginationEnabled: boolean;
  description?: string | null;
  filterConfig?: DataServiceFilterConfig | null;
  status: "PUBLISHED" | "OFFLINE" | "ARCHIVED" | string;
  current: boolean;
  createTime?: string | null;
}

export interface DataServiceVersionDiff {
  field: string;
  label: string;
  left: string;
  right: string;
  changed: boolean;
}

export interface DataServiceRuntimePolicyPayload {
  cacheEnabled: boolean;
  cacheTtlSeconds: number;
  cacheMaxEntries: number;
  circuitBreakerEnabled: boolean;
  failureThreshold: number;
  recoverySeconds: number;
}

export interface DataServiceRuntimeStatus extends DataServiceRuntimePolicyPayload {
  apiId: number;
  cacheEntries: number;
  circuitState: "DISABLED" | "CLOSED" | "OPEN" | "HALF_OPEN";
  circuitOpenUntil?: string | null;
  totalCalls: number;
  successCalls: number;
  failureCalls: number;
  clientErrorCalls?: number;
  serverFailureCalls?: number;
  cacheHits: number;
  circuitRejected: number;
  successRate: number;
  cacheHitRate: number;
  averageDurationMs: number;
  p95DurationMs: number;
  lastSuccessAt?: string | null;
  lastFailureAt?: string | null;
  metricsScope?: string;
}

export type DataServiceParameterOperator = "EQ" | "NE" | "GT" | "GE" | "LT" | "LE" | "LIKE" | "IN";

export type DataServiceParameterLocation = "QUERY" | "BODY";

export interface DataServiceParameterDoc {
  name: string;
  type: Exclude<DataServiceSchemaType, "OBJECT">;
  required: boolean;
  defaultValue?: string | null;
  operator?: DataServiceParameterOperator | string | null;
  location?: DataServiceParameterLocation | string | null;
  description?: string | null;
  example?: string | null;
}

export interface DataServiceResponseFieldDoc {
  name: string;
  type: DataServiceSchemaType;
  nullable: boolean;
  description?: string | null;
  example?: string | null;
}

export interface DataServiceDocumentation {
  apiId: number;
  name: string;
  runtimePath: string;
  authMode: DataServiceAuthMode;
  description?: string | null;
  documented: boolean;
  schemaStale: boolean;
  parameters: DataServiceParameterDoc[];
  responseFields: DataServiceResponseFieldDoc[];
  filterConfig?: DataServiceFilterConfig | null;
  updateTime?: string | null;
}

export interface DataServiceDocumentationPayload {
  parameters: DataServiceParameterDoc[];
  responseFields: DataServiceResponseFieldDoc[];
}

export interface DataServiceQueryResult {
  columns: string[];
  columnTypes?: Record<string, string> | null;
  rows: Record<string, unknown>[];
  truncated: boolean;
  rowCount: number;
  durationMs: number;
  totalNum?: number | null;
  totalNumCapped?: boolean | null;
  pageNum?: number | null;
  pageSize?: number | null;
  requestId?: string | null;
}

export interface DataServiceInvocationRecord {
  id: number;
  projectCode: number;
  apiId: number;
  serviceName: string;
  servicePath: string;
  requestId?: string | null;
  callerType: string;
  apiKeyId?: number | null;
  apiKeyName?: string | null;
  apiKeyPrefix?: string | null;
  consumerId?: number | null;
  clientIp?: string | null;
  paramsJson?: string | null;
  success: boolean;
  httpStatus?: number | null;
  errorCode?: string | null;
  durationMs: number;
  rowCount: number;
  errorMessage?: string | null;
  createTime?: string | null;
}

export interface DataServiceLogQuery {
  apiId?: number;
  consumerId?: number;
  callerType?: string;
  success?: boolean;
  keyword?: string;
  minDurationMs?: number;
  startDate?: string;
  endDate?: string;
  pageNo?: number;
  pageSize?: number;
}

export interface DataServiceOverviewTrendPoint {
  time: string;
  calls: number;
  successCalls: number;
  failureCalls: number;
  averageDurationMs: number;
}

export interface DataServiceOverviewHotApi {
  apiId: number;
  name: string;
  path: string;
  calls: number;
  successRate: number;
  averageDurationMs: number;
}

export interface DataServiceOverviewFailure {
  id: number;
  apiId: number;
  serviceName: string;
  servicePath: string;
  requestId?: string | null;
  httpStatus?: number | null;
  errorCode?: string | null;
  durationMs: number;
  errorMessage?: string | null;
  createTime?: string | null;
}

export interface DataServiceStatusStat {
  status: number;
  calls: number;
}

export interface DataServiceErrorStat {
  code: string;
  calls: number;
  httpStatus?: number | null;
}

export interface DataServiceOverview {
  range: "24h" | "7d" | "30d";
  startTime: string;
  endTime: string;
  apiTotal: number;
  runningApis: number;
  stoppedApis: number;
  totalCalls: number;
  successCalls: number;
  failureCalls: number;
  clientErrorCalls?: number | null;
  serverFailureCalls?: number | null;
  successRate: number;
  averageDurationMs: number;
  totalRows: number;
  trend: DataServiceOverviewTrendPoint[];
  hotApis: DataServiceOverviewHotApi[];
  recentFailures: DataServiceOverviewFailure[];
  statusDistribution: DataServiceStatusStat[];
  errorDistribution: DataServiceErrorStat[];
}

export type DataServiceAlertMetric = "FAILURE_RATE" | "SERVER_ERROR_RATE" | "AVG_DURATION_MS";

export interface DataServiceAlertRulePayload {
  name: string;
  metric: DataServiceAlertMetric;
  thresholdValue: number;
  windowMinutes?: number;
  minSamples?: number;
  cooldownSeconds?: number;
  notifyInSite?: boolean;
  webhookUrl?: string | null;
  enabled?: boolean;
}

export interface DataServiceAlertRule {
  id: number;
  projectCode: number;
  apiId: number;
  name: string;
  metric: DataServiceAlertMetric;
  thresholdValue: number;
  windowMinutes: number;
  minSamples: number;
  cooldownSeconds: number;
  notifyInSite: boolean;
  webhookUrl?: string | null;
  enabled: boolean;
  lastTriggeredAt?: string | null;
  createTime?: string | null;
  updateTime?: string | null;
}

export interface DataServiceAlertEvent {
  id: number;
  projectCode: number;
  apiId: number;
  apiName?: string | null;
  apiPath?: string | null;
  ruleId: number;
  ruleName: string;
  metric: DataServiceAlertMetric;
  thresholdValue: number;
  observedValue: number;
  sampleCount: number;
  windowMinutes: number;
  message: string;
  webhookStatus: string;
  webhookError?: string | null;
  acknowledged: boolean;
  acknowledgedAt?: string | null;
  createTime?: string | null;
}

export interface DataServiceAlertEventQuery {
  apiId?: number;
  acknowledged?: boolean;
  pageNo?: number;
  pageSize?: number;
}

export interface DataServiceAccessOverviewItem {
  apiId: number;
  name: string;
  path: string;
  runtimePath: string;
  parameterNames: string[];
  enabled: boolean;
  authMode: DataServiceAuthMode;
  ipAccessMode: DataServiceIpAccessMode;
  apiKeyCount: number;
  activeApiKeyCount: number;
  allowlistRuleCount: number;
  activeAllowlistRuleCount: number;
  denylistRuleCount: number;
  activeDenylistRuleCount: number;
  updateTime?: string | null;
}
