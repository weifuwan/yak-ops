import type {
  DataQualityComparisonOperator,
  DataQualityMonitorRule,
  DataQualityRuleType,
} from "./types";

export const RULE_TYPE_LABELS: Record<DataQualityRuleType, string> = {
  TABLE_ROW_COUNT: "表行数",
  COLUMN_NOT_NULL: "非空率",
  COLUMN_UNIQUE: "唯一率",
  COLUMN_RANGE: "数值范围",
  COLUMN_ENUM: "枚举值",
  CUSTOM_SQL: "自定义 SQL",
};

export const RULE_TYPE_OPTIONS = Object.entries(RULE_TYPE_LABELS) as Array<
  [DataQualityRuleType, string]
>;

export const COMPARISON_OPERATOR_LABELS: Record<DataQualityComparisonOperator, string> = {
  GT: ">",
  GTE: ">=",
  EQ: "=",
  LTE: "<=",
  LT: "<",
  BETWEEN: "介于",
};

export const COMPARISON_OPERATOR_OPTIONS = Object.entries(COMPARISON_OPERATOR_LABELS) as Array<
  [DataQualityComparisonOperator, string]
>;

export function describeQualityRule(
  rule: Pick<
    DataQualityMonitorRule,
    "ruleType" | "comparisonOperator" | "threshold" | "thresholdEnd" | "enumValues" | "customSql"
  >,
): string {
  if (rule.ruleType === "COLUMN_RANGE") {
    return `[${rule.threshold ?? "—"}, ${rule.thresholdEnd ?? "—"}]`;
  }
  if (rule.ruleType === "COLUMN_ENUM") {
    return (rule.enumValues ?? []).join(", ") || "—";
  }
  if (rule.ruleType === "CUSTOM_SQL") {
    return rule.customSql || "—";
  }
  const symbol = COMPARISON_OPERATOR_LABELS[rule.comparisonOperator] ?? rule.comparisonOperator;
  const threshold =
    rule.comparisonOperator === "BETWEEN"
      ? `${rule.threshold ?? "—"} ~ ${rule.thresholdEnd ?? "—"}`
      : String(rule.threshold ?? "—");
  return `${symbol} ${threshold}`;
}
