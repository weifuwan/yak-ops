import type {
  DataQualityCheckResult,
  DataQualityCompareMode,
  DataQualityHandleStatus,
  DataQualityRuleScope,
} from "./types";

export const RULE_SCOPE_LABELS: Record<DataQualityRuleScope, string> = {
  TABLE: "表级",
  COLUMN: "字段级",
};

export const RULE_SCOPE_OPTIONS: Array<[DataQualityRuleScope, string]> = [
  ["TABLE", "表级"],
  ["COLUMN", "字段级"],
];

export const OPERATOR_LABELS = {
  GT: ">",
  GTE: ">=",
  EQ: "=",
  LTE: "<=",
  LT: "<",
} as const;

export const OPERATOR_OPTIONS = [
  ["GT", ">"],
  ["GTE", ">="],
  ["EQ", "="],
  ["LTE", "<="],
  ["LT", "<"],
] as const;

export const SEVERITY_LABELS = {
  STRONG: "强规则",
  WEAK: "弱规则",
} as const;

export const SEVERITY_OPTIONS = [
  ["STRONG", "强规则"],
  ["WEAK", "弱规则"],
] as const;

export const COMPARE_MODE_LABELS: Record<DataQualityCompareMode, string> = {
  FIXED: "固定值",
  PERIOD_DIFF: "周期差值",
  PERIOD_RATIO: "周期比率",
};

export const COMPARE_MODE_OPTIONS: Array<[DataQualityCompareMode, string]> = [
  ["FIXED", "固定值"],
  ["PERIOD_DIFF", "周期差值"],
  ["PERIOD_RATIO", "周期比率"],
];

export const THRESHOLD_LEVEL_LABELS = {
  NORMAL: "正常阈值",
  ORANGE: "橙色阈值",
  RED: "红色阈值",
} as const;

export const QUALITY_DIMENSION_LABELS = {
  COMPLETENESS: "完整性",
  ACCURACY: "准确性",
  CONSISTENCY: "一致性",
  TIMELINESS: "时效性",
  UNIQUENESS: "唯一性",
  VALIDITY: "有效性",
  CUSTOM: "自定义",
} as const;

export const QUALITY_DIMENSION_OPTIONS = [
  ["COMPLETENESS", "完整性"],
  ["ACCURACY", "准确性"],
  ["CONSISTENCY", "一致性"],
  ["TIMELINESS", "时效性"],
  ["UNIQUENESS", "唯一性"],
  ["VALIDITY", "有效性"],
  ["CUSTOM", "自定义"],
] as const;

export const TRIGGER_TYPE_LABELS = {
  MANUAL: "手动触发",
  WORKFLOW_TASK: "工作流节点",
} as const;

export const POLICY_COMBO_OPTIONS = [
  ["STRONG:RED", "强规则-红色异常"],
  ["STRONG:ORANGE", "强规则-橙色异常"],
  ["STRONG:CHECK_FAILED", "强规则-校验失败"],
  ["WEAK:RED", "弱规则-红色异常"],
  ["WEAK:ORANGE", "弱规则-橙色异常"],
  ["WEAK:CHECK_FAILED", "弱规则-校验失败"],
] as const;

export const POLICY_COMBO_LABELS: Record<string, string> = Object.fromEntries(POLICY_COMBO_OPTIONS);

export const DEFAULT_BLOCK_POLICY = ["STRONG:RED"];
export const DEFAULT_ALERT_POLICY = POLICY_COMBO_OPTIONS.map(([value]) => value);

export const CHECK_RESULT_LABELS: Record<DataQualityCheckResult, string> = {
  PASSED: "通过",
  ORANGE: "橙色异常",
  RED: "红色异常",
  CHECK_FAILED: "校验失败",
  RUNNING: "校验中",
  NOT_RUN: "未运行",
};

export type BadgeTone = "neutral" | "success" | "warning" | "danger" | "info";

export function resultTone(result?: DataQualityCheckResult | string | null): BadgeTone {
  switch (result) {
    case "PASSED":
      return "success";
    case "ORANGE":
      return "warning";
    case "RED":
    case "CHECK_FAILED":
      return "danger";
    case "RUNNING":
      return "info";
    default:
      return "neutral";
  }
}

export function resultLabel(result?: DataQualityCheckResult | string | null): string {
  if (!result) return "—";
  return CHECK_RESULT_LABELS[result as DataQualityCheckResult] ?? result;
}

export const HANDLE_STATUS_LABELS: Record<DataQualityHandleStatus, string> = {
  NONE: "无需处理",
  UNHANDLED: "未处理",
  HANDLED: "已处理",
};

export const HANDLE_STATUS_OPTIONS: Array<[DataQualityHandleStatus, string]> = [
  ["UNHANDLED", "未处理"],
  ["HANDLED", "已处理"],
];

export function describeThresholds(
  templateName: string | null | undefined,
  thresholds:
    | Array<{
        level: string;
        operator?: string | null;
        operatorSymbol?: string | null;
        value: string;
      }>
    | null
    | undefined,
): string {
  const name = templateName || "";
  if (!thresholds || thresholds.length === 0) return name;
  const order: Record<string, number> = { RED: 0, ORANGE: 1, NORMAL: 2 };
  const sorted = [...thresholds].sort(
    (left, right) => (order[left.level] ?? 3) - (order[right.level] ?? 3),
  );
  const conditions = sorted.map((threshold) => {
    const symbol =
      threshold.operatorSymbol ??
      OPERATOR_LABELS[threshold.operator as keyof typeof OPERATOR_LABELS] ??
      threshold.operator ??
      "";
    return `${symbol}${threshold.value}`;
  });
  return `${name} ${conditions.join(" ")}`.trim();
}
