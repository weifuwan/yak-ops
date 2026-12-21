import type {
  DataQualityComparisonOperator,
  DataQualityMonitor,
  DataQualityMonitorPayload,
  DataQualityMonitorRule,
  DataQualityRuleFailureAction,
  DataQualityRuleTemplate,
  DataQualityRuleType,
  DataQualityRunMode,
  DataQualityWarningType,
  DateValue,
} from "@/service/data-quality";

export interface MonitorRuleDraft {
  key: string;
  templateId?: number;
  templateCode?: string;
  ruleName: string;
  ruleType: DataQualityRuleType;
  columnName: string;
  comparisonOperator: DataQualityComparisonOperator;
  threshold: string;
  thresholdEnd: string;
  enumValuesText: string;
  customSql: string;
  enabled: boolean;
}

export interface MonitorDraft {
  monitorName: string;
  description: string;
  owner: string;
  dimensionTableId: string;
  whereClause: string;
  rules: MonitorRuleDraft[];
  runMode: DataQualityRunMode;
  cronExpression: string;
  scheduleStartTime?: DateValue | null;
  scheduleEndTime?: DateValue | null;
  scheduleTimezone: string;
  ruleFailureAction: DataQualityRuleFailureAction;
  warningType: DataQualityWarningType;
  warningGroupId?: number;
  workerGroup: string;
  tenantCode: string;
}

const DECIMAL_PATTERN = /^-?(\d+(\.\d+)?|\.\d+)$/;
const COLUMN_RULE_TYPES = new Set<DataQualityRuleType>([
  "COLUMN_NOT_NULL",
  "COLUMN_UNIQUE",
  "COLUMN_RANGE",
  "COLUMN_ENUM",
]);

let ruleSequence = 0;

function nextRuleKey() {
  ruleSequence += 1;
  return `rule-${Date.now()}-${ruleSequence}`;
}

export function defaultTimezone() {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || "Asia/Shanghai";
  } catch {
    return "Asia/Shanghai";
  }
}

export function createRuleDraft(
  ruleType: DataQualityRuleType = "TABLE_ROW_COUNT",
): MonitorRuleDraft {
  return {
    key: nextRuleKey(),
    templateId: undefined,
    templateCode: ruleType,
    ruleName: "新建检查规则",
    ruleType,
    columnName: "",
    comparisonOperator: ruleType === "COLUMN_RANGE" || ruleType === "COLUMN_ENUM" ? "EQ" : "GT",
    threshold: ruleType === "COLUMN_RANGE" ? "0" : "0",
    thresholdEnd: "",
    enumValuesText: "",
    customSql: "",
    enabled: true,
  };
}

export function createMonitorDraft(dimensionTableId?: string): MonitorDraft {
  return {
    monitorName: "",
    description: "",
    owner: "",
    dimensionTableId: dimensionTableId ?? "",
    whereClause: "",
    rules: [createRuleDraft()],
    runMode: "MANUAL",
    cronExpression: "",
    scheduleTimezone: defaultTimezone(),
    ruleFailureAction: "CONTINUE",
    warningType: "NONE",
    warningGroupId: undefined,
    workerGroup: "default",
    tenantCode: "default",
  };
}

function ruleToDraft(rule: DataQualityMonitorRule): MonitorRuleDraft {
  return {
    key: nextRuleKey(),
    templateId: rule.templateId ?? undefined,
    templateCode: rule.templateCode ?? rule.ruleType,
    ruleName: rule.ruleName,
    ruleType: rule.ruleType,
    columnName: rule.columnName ?? "",
    comparisonOperator: rule.comparisonOperator ?? "EQ",
    threshold:
      rule.threshold === null || rule.threshold === undefined ? "" : String(rule.threshold),
    thresholdEnd:
      rule.thresholdEnd === null || rule.thresholdEnd === undefined
        ? ""
        : String(rule.thresholdEnd),
    enumValuesText: (rule.enumValues ?? []).join(", "),
    customSql: rule.customSql ?? "",
    enabled: rule.enabled !== false,
  };
}

export function monitorToDraft(monitor: DataQualityMonitor): MonitorDraft {
  const settings = monitor.settings;
  return {
    monitorName: monitor.monitorName,
    description: monitor.description ?? "",
    owner: monitor.owner ?? "",
    dimensionTableId: monitor.dimensionTableId,
    whereClause: monitor.whereClause ?? "",
    rules: (monitor.rules ?? []).map(ruleToDraft),
    runMode: settings?.runMode ?? "MANUAL",
    cronExpression: settings?.cronExpression ?? "",
    scheduleStartTime: settings?.scheduleStartTime ?? null,
    scheduleEndTime: settings?.scheduleEndTime ?? null,
    scheduleTimezone: settings?.scheduleTimezone ?? defaultTimezone(),
    ruleFailureAction: settings?.ruleFailureAction ?? "CONTINUE",
    warningType: settings?.warningType ?? "NONE",
    warningGroupId: settings?.warningGroupId ?? undefined,
    workerGroup: settings?.workerGroup ?? "default",
    tenantCode: settings?.tenantCode ?? "default",
  };
}

export function isColumnRule(ruleType: DataQualityRuleType) {
  return COLUMN_RULE_TYPES.has(ruleType);
}

export function rulePatchFromTemplate(
  template: DataQualityRuleTemplate,
): Partial<MonitorRuleDraft> {
  return {
    templateId: template.id ?? undefined,
    templateCode: template.templateCode,
    ruleType: template.ruleType,
    comparisonOperator: template.comparisonOperator ?? defaultOperator(template.ruleType),
    threshold:
      template.threshold === null || template.threshold === undefined
        ? ""
        : String(template.threshold),
    thresholdEnd:
      template.thresholdEnd === null || template.thresholdEnd === undefined
        ? ""
        : String(template.thresholdEnd),
    enumValuesText: (template.enumValues ?? []).join(", "),
    customSql: template.customSql ?? "",
  };
}

function defaultOperator(ruleType: DataQualityRuleType): DataQualityComparisonOperator {
  return ruleType === "COLUMN_RANGE" || ruleType === "COLUMN_ENUM" ? "EQ" : "GT";
}

export function parseEnumValues(text: string) {
  return text
    .split(/[,\n，]/)
    .map((value) => value.trim())
    .filter(Boolean);
}

function parseDecimal(value: string) {
  const trimmed = value.trim();
  if (!DECIMAL_PATTERN.test(trimmed)) return undefined;
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : undefined;
}

function decimalText(value: string) {
  const trimmed = value.trim();
  return DECIMAL_PATTERN.test(trimmed) ? trimmed : null;
}

export function validateMonitorDraft(
  draft: MonitorDraft,
  fieldNames?: ReadonlySet<string>,
): string | null {
  if (!draft.monitorName.trim()) return "请填写监控名称";
  if (!draft.dimensionTableId) return "请选择已发布的模型";
  if (draft.rules.length === 0) return "至少需要一条检查规则";
  if (!draft.rules.some((rule) => rule.enabled)) return "至少需要启用一条检查规则";

  for (let index = 0; index < draft.rules.length; index++) {
    const rule = draft.rules[index];
    const prefix = draft.rules.length > 1 ? `第 ${index + 1} 条规则` : "规则";
    if (!rule.ruleName.trim()) return `${prefix}缺少规则名称`;
    if (isColumnRule(rule.ruleType)) {
      if (!rule.columnName) return `${prefix}需要选择字段`;
      if (fieldNames && fieldNames.size > 0 && !fieldNames.has(rule.columnName)) {
        return `${prefix}引用的字段不在当前模型表元数据中`;
      }
    }
    if (rule.ruleType === "COLUMN_RANGE") {
      const minimum = parseDecimal(rule.threshold);
      const maximum = parseDecimal(rule.thresholdEnd);
      if (minimum === undefined || maximum === undefined) return `${prefix}需要填写有效的数值范围`;
      if (minimum > maximum) return `${prefix}的最小值不能大于最大值`;
    } else if (rule.ruleType === "COLUMN_ENUM") {
      if (parseEnumValues(rule.enumValuesText).length === 0) {
        return `${prefix}至少需要一个枚举值`;
      }
    } else if (rule.ruleType === "CUSTOM_SQL") {
      if (!rule.customSql.trim()) return `${prefix}需要填写自定义 SQL`;
      if (parseDecimal(rule.threshold) === undefined) return `${prefix}需要填写有效的阈值`;
      if (rule.comparisonOperator === "BETWEEN") {
        const minimum = parseDecimal(rule.threshold);
        const maximum = parseDecimal(rule.thresholdEnd);
        if (maximum === undefined) return `${prefix}需要填写有效的区间上限`;
        if (minimum !== undefined && minimum > maximum) return `${prefix}的阈值下限不能大于上限`;
      }
    } else {
      if (parseDecimal(rule.threshold) === undefined) return `${prefix}需要填写有效的阈值`;
      if (rule.comparisonOperator === "BETWEEN") {
        const minimum = parseDecimal(rule.threshold);
        const maximum = parseDecimal(rule.thresholdEnd);
        if (maximum === undefined) return `${prefix}需要填写有效的区间上限`;
        if (minimum !== undefined && minimum > maximum) return `${prefix}的阈值下限不能大于上限`;
      }
    }
  }

  if (draft.runMode === "SCHEDULE" && !draft.cronExpression.trim()) {
    return "周期调度需要配置 Cron 表达式";
  }
  if (draft.warningType !== "NONE" && !draft.warningGroupId) {
    return "请选择通知组";
  }
  return null;
}

function nullableTrim(value: string) {
  const trimmed = value.trim();
  return trimmed ? trimmed : null;
}

function toRulePayload(rule: MonitorRuleDraft, index: number) {
  const columnName =
    isColumnRule(rule.ruleType) || (rule.ruleType === "CUSTOM_SQL" && rule.columnName)
      ? rule.columnName || null
      : null;
  const common = {
    templateId: rule.templateId ?? null,
    templateCode: rule.templateCode || rule.ruleType,
    ruleName: rule.ruleName.trim(),
    ruleType: rule.ruleType,
    columnName,
    enabled: rule.enabled,
    sortOrder: index,
  };
  if (rule.ruleType === "COLUMN_RANGE") {
    return {
      ...common,
      comparisonOperator: "EQ" as const,
      threshold: decimalText(rule.threshold),
      thresholdEnd: decimalText(rule.thresholdEnd),
      enumValues: [],
      customSql: null,
    };
  }
  if (rule.ruleType === "COLUMN_ENUM") {
    return {
      ...common,
      comparisonOperator: "EQ" as const,
      threshold: null,
      thresholdEnd: null,
      enumValues: parseEnumValues(rule.enumValuesText),
      customSql: null,
    };
  }
  return {
    ...common,
    comparisonOperator: rule.comparisonOperator,
    threshold: decimalText(rule.threshold),
    thresholdEnd: rule.comparisonOperator === "BETWEEN" ? decimalText(rule.thresholdEnd) : null,
    enumValues: [],
    customSql: rule.ruleType === "CUSTOM_SQL" ? rule.customSql.trim() : null,
  };
}

export function buildMonitorPayload(
  draft: MonitorDraft,
  expectedRevision?: number,
): DataQualityMonitorPayload {
  return {
    monitorName: draft.monitorName.trim(),
    description: nullableTrim(draft.description),
    dimensionTableId: draft.dimensionTableId,
    whereClause: nullableTrim(draft.whereClause),
    owner: nullableTrim(draft.owner),
    ...(expectedRevision !== undefined ? { expectedRevision } : {}),
    rules: draft.rules.map(toRulePayload),
    settings: {
      runMode: draft.runMode,
      cronExpression: draft.runMode === "SCHEDULE" ? draft.cronExpression.trim() : null,
      scheduleStartTime: draft.runMode === "SCHEDULE" ? (draft.scheduleStartTime ?? null) : null,
      scheduleEndTime: draft.runMode === "SCHEDULE" ? (draft.scheduleEndTime ?? null) : null,
      scheduleTimezone: draft.runMode === "SCHEDULE" ? draft.scheduleTimezone : null,
      ruleFailureAction: draft.ruleFailureAction,
      warningType: draft.warningType,
      warningGroupId: draft.warningType === "NONE" ? null : (draft.warningGroupId ?? null),
      workerGroup: draft.workerGroup.trim() || "default",
      tenantCode: draft.tenantCode.trim() || "default",
    },
  };
}
