import type {
  DataQualityCheckResult,
  DataQualityExecutionStatus,
  DataQualityHandleStatus,
  DataQualityIssueDisposition,
  DataQualitySeverity,
  DataQualityTriggerType,
} from "@/service/data-quality";

export {
  COMPARE_MODE_LABELS,
  COMPARE_MODE_OPTIONS,
  DEFAULT_ALERT_POLICY,
  DEFAULT_BLOCK_POLICY,
  HANDLE_STATUS_LABELS,
  HANDLE_STATUS_OPTIONS,
  OPERATOR_LABELS,
  OPERATOR_OPTIONS,
  POLICY_COMBO_LABELS,
  POLICY_COMBO_OPTIONS,
  QUALITY_DIMENSION_LABELS,
  QUALITY_DIMENSION_OPTIONS,
  RULE_SCOPE_LABELS,
  RULE_SCOPE_OPTIONS,
  SEVERITY_LABELS,
  SEVERITY_OPTIONS,
  THRESHOLD_LEVEL_LABELS,
  TRIGGER_TYPE_LABELS,
} from "@/service/data-quality/presentation";

export const CHECK_RESULT_LABELS: Record<DataQualityCheckResult, string> = {
  PASSED: "通过",
  ORANGE: "橙色异常",
  RED: "红色异常",
  CHECK_FAILED: "校验失败",
  RUNNING: "校验中",
  NOT_RUN: "未运行",
};

export const EXECUTION_STATUS_LABELS: Record<DataQualityExecutionStatus, string> = {
  WAITING: "排队中",
  RUNNING: "运行中",
  SUCCESS: "已完成",
  FAILED: "失败",
  CANCELED: "已取消",
};

export const TRIGGER_TYPE_LABELS_APP: Record<DataQualityTriggerType, string> = {
  MANUAL: "手动触发",
  WORKFLOW_TASK: "工作流节点",
};

export const TRIGGER_TYPE_FILTER_OPTIONS: Array<[DataQualityTriggerType, string]> = Object.entries(
  TRIGGER_TYPE_LABELS_APP,
) as Array<[DataQualityTriggerType, string]>;

export const SEVERITY_LABELS_APP: Record<DataQualitySeverity, string> = {
  STRONG: "强规则",
  WEAK: "弱规则",
};

export const DISPOSITION_LABELS: Record<DataQualityIssueDisposition, string> = {
  NONE: "—",
  ALERT: "告警",
  BLOCK: "阻塞",
  BLOCK_AND_ALERT: "阻塞+告警",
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

export function executionStatusTone(
  status?: DataQualityExecutionStatus | string | null,
): BadgeTone {
  switch (status) {
    case "SUCCESS":
      return "success";
    case "FAILED":
      return "danger";
    case "CANCELED":
      return "warning";
    case "RUNNING":
    case "WAITING":
      return "info";
    default:
      return "neutral";
  }
}

export function severityTone(severity?: DataQualitySeverity | string | null): BadgeTone {
  return severity === "STRONG" ? "danger" : "neutral";
}

export function handleStatusTone(status?: DataQualityHandleStatus | string | null): BadgeTone {
  switch (status) {
    case "UNHANDLED":
      return "danger";
    case "HANDLED":
      return "success";
    default:
      return "neutral";
  }
}

export function dispositionTone(
  disposition?: DataQualityIssueDisposition | string | null,
): BadgeTone {
  switch (disposition) {
    case "BLOCK":
    case "BLOCK_AND_ALERT":
      return "danger";
    case "ALERT":
      return "warning";
    default:
      return "neutral";
  }
}

export function resultLabel(result?: DataQualityCheckResult | string | null): string {
  if (!result) return "—";
  return CHECK_RESULT_LABELS[result as DataQualityCheckResult] ?? result;
}

export function executionStatusLabel(status?: DataQualityExecutionStatus | string | null): string {
  if (!status) return "—";
  return EXECUTION_STATUS_LABELS[status as DataQualityExecutionStatus] ?? status;
}

export function formatDateTime(value?: string | number | null): string {
  if (value === undefined || value === null || value === "") return "—";
  const normalized =
    typeof value === "string" && /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/.test(value.trim())
      ? value.trim().replace(" ", "T") + "Z"
      : value;
  const date = new Date(normalized);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
  });
}

export function formatDate(value?: string | number | null): string {
  if (value === undefined || value === null || value === "") return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleDateString("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  });
}

export function formatDuration(durationMs?: number | null): string {
  if (durationMs === undefined || durationMs === null || durationMs < 0) return "—";
  if (durationMs < 1000) return `${durationMs} ms`;
  const seconds = Math.floor(durationMs / 1000);
  if (seconds < 60) return `${(durationMs / 1000).toFixed(1)} s`;
  const minutes = Math.floor(seconds / 60);
  const remaining = seconds % 60;
  return `${minutes}m ${remaining}s`;
}
