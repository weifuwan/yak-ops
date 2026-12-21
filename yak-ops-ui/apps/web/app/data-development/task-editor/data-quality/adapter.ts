import type {
  DataQualityComparisonOperator,
  DataQualityMonitorRule,
  DataQualityRuleFailureAction,
  DataQualityRuleType,
  DataQualityTaskParams,
} from "@/service/data-quality";

const RULE_TYPES = new Set<string>([
  "TABLE_ROW_COUNT",
  "COLUMN_NOT_NULL",
  "COLUMN_UNIQUE",
  "COLUMN_RANGE",
  "COLUMN_ENUM",
  "CUSTOM_SQL",
]);
const COMPARISON_OPERATORS = new Set<string>(["GT", "GTE", "EQ", "LTE", "LT", "BETWEEN"]);

function readObject(value: unknown): Record<string, unknown> | null {
  if (typeof value === "string") {
    try {
      const parsed: unknown = JSON.parse(value);
      return parsed && typeof parsed === "object" && !Array.isArray(parsed)
        ? (parsed as Record<string, unknown>)
        : null;
    } catch {
      return null;
    }
  }
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : null;
}

function optionalString(value: unknown): string | null | undefined {
  if (value === null || value === undefined) return null;
  if (typeof value === "string") return value;
  return undefined;
}

function metricValue(value: unknown): string | number | null | undefined {
  if (value === null || value === undefined) return null;
  if (typeof value === "number" || typeof value === "string") return value;
  return undefined;
}

function parseRule(value: unknown): DataQualityMonitorRule | null {
  const raw = readObject(value);
  if (!raw) return null;
  const ruleType = typeof raw.ruleType === "string" ? raw.ruleType : "";
  if (!RULE_TYPES.has(ruleType)) return null;
  const ruleName = typeof raw.ruleName === "string" ? raw.ruleName.trim() : "";
  if (!ruleName) return null;
  const comparisonOperator =
    typeof raw.comparisonOperator === "string" ? raw.comparisonOperator : "";
  if (!COMPARISON_OPERATORS.has(comparisonOperator)) return null;
  const columnName = optionalString(raw.columnName);
  const customSql = optionalString(raw.customSql);
  const threshold = metricValue(raw.threshold);
  const thresholdEnd = metricValue(raw.thresholdEnd);
  if (
    columnName === undefined ||
    customSql === undefined ||
    threshold === undefined ||
    thresholdEnd === undefined
  ) {
    return null;
  }
  let enumValues: string[] | null = null;
  if (raw.enumValues !== null && raw.enumValues !== undefined) {
    if (!Array.isArray(raw.enumValues) || raw.enumValues.some((item) => typeof item !== "string")) {
      return null;
    }
    enumValues = raw.enumValues as string[];
  }
  return {
    id: typeof raw.id === "number" ? raw.id : undefined,
    templateId: typeof raw.templateId === "number" ? raw.templateId : undefined,
    templateCode: typeof raw.templateCode === "string" ? raw.templateCode : ruleType,
    ruleName,
    ruleType: ruleType as DataQualityRuleType,
    ruleScope: raw.ruleScope === "TABLE" || raw.ruleScope === "COLUMN" ? raw.ruleScope : null,
    qualityDimension: typeof raw.qualityDimension === "string" ? raw.qualityDimension : null,
    columnName,
    comparisonOperator: comparisonOperator as DataQualityComparisonOperator,
    threshold,
    thresholdEnd,
    enumValues,
    customSql,
    enabled: raw.enabled !== false,
    sortOrder: typeof raw.sortOrder === "number" ? raw.sortOrder : undefined,
  };
}

export function parseQualityTaskParams(value: unknown): DataQualityTaskParams | null {
  const raw = readObject(value);
  if (!raw) return null;
  const monitorId = Number(raw.monitorId);
  if (!Number.isSafeInteger(monitorId) || monitorId <= 0) return null;
  const datasource = Number(raw.datasource);
  if (!Number.isSafeInteger(datasource) || datasource <= 0) return null;
  const type = typeof raw.type === "string" ? raw.type.trim() : "";
  const table = typeof raw.table === "string" ? raw.table.trim() : "";
  if (!type || !table) return null;
  if (!Array.isArray(raw.rules)) return null;
  const rules: DataQualityMonitorRule[] = [];
  for (const item of raw.rules) {
    const rule = parseRule(item);
    if (!rule) return null;
    rules.push(rule);
  }
  const timeout = Number(raw.queryTimeoutSeconds);
  const ruleFailureAction: DataQualityRuleFailureAction =
    raw.ruleFailureAction === "STOP" ? "STOP" : "CONTINUE";
  return {
    monitorId,
    monitorName: typeof raw.monitorName === "string" ? raw.monitorName : "",
    dimensionTableId: typeof raw.dimensionTableId === "string" ? raw.dimensionTableId : "",
    publishId: typeof raw.publishId === "string" ? raw.publishId : "",
    datasource,
    datasourceName: typeof raw.datasourceName === "string" ? raw.datasourceName : null,
    type,
    database: typeof raw.database === "string" ? raw.database : null,
    table,
    tableCnName: typeof raw.tableCnName === "string" ? raw.tableCnName : null,
    whereClause: typeof raw.whereClause === "string" ? raw.whereClause : null,
    owner: typeof raw.owner === "string" ? raw.owner : null,
    ruleFailureAction,
    queryTimeoutSeconds: Number.isSafeInteger(timeout) && timeout > 0 ? timeout : 300,
    rules,
  };
}

export function validateQualityTaskParams(
  params: DataQualityTaskParams | null,
): string | undefined {
  if (!params) return "请选择质量监控并生成节点快照";
  if (!Number.isSafeInteger(Number(params.monitorId)) || Number(params.monitorId) <= 0) {
    return "请选择有效的质量监控";
  }
  if (!Number.isSafeInteger(Number(params.datasource)) || Number(params.datasource) <= 0) {
    return "质量监控快照缺少有效数据源，请刷新监控快照";
  }
  if (!params.type?.trim() || !params.table?.trim()) {
    return "质量监控快照缺少目标表信息，请刷新监控快照";
  }
  if (!Array.isArray(params.rules)) {
    return "质量监控快照缺少检查规则，请刷新监控快照";
  }
  const enabledRules = params.rules.filter((rule) => Boolean(rule) && rule.enabled !== false);
  if (enabledRules.length === 0) {
    return "质量监控没有启用的检查规则";
  }
  return undefined;
}
