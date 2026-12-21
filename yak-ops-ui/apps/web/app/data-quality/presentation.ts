import type {
  DataQualityCheckResult,
  DataQualityExecutionStatus,
  DataQualityRuleFailureAction,
  DataQualityRunMode,
  DataQualityTriggerType,
} from "@/service/data-quality";
import {
  COMPARISON_OPERATOR_LABELS,
  COMPARISON_OPERATOR_OPTIONS,
  RULE_TYPE_LABELS,
  RULE_TYPE_OPTIONS,
} from "@/service/data-quality/presentation";

export {
  COMPARISON_OPERATOR_LABELS,
  COMPARISON_OPERATOR_OPTIONS,
  RULE_TYPE_LABELS,
  RULE_TYPE_OPTIONS,
};

export const CHECK_RESULT_LABELS: Record<DataQualityCheckResult, string> = {
  PASSED: "通过",
  NOT_PASSED: "未通过",
  ERROR: "异常",
  RUNNING: "运行中",
  NOT_RUN: "未运行",
};

export const EXECUTION_STATUS_LABELS: Record<DataQualityExecutionStatus, string> = {
  WAITING: "排队中",
  RUNNING: "运行中",
  SUCCESS: "已完成",
  FAILED: "失败",
  CANCELED: "已取消",
};

export const TRIGGER_TYPE_LABELS: Record<DataQualityTriggerType, string> = {
  MANUAL: "手动执行",
  SCHEDULE: "周期调度",
  WORKFLOW: "工作流节点",
};

export const RUN_MODE_LABELS: Record<DataQualityRunMode, string> = {
  MANUAL: "仅手动执行",
  SCHEDULE: "周期调度",
};

export const FAILURE_ACTION_LABELS: Record<DataQualityRuleFailureAction, string> = {
  CONTINUE: "继续执行后续规则",
  STOP: "停止执行后续规则",
};

export type BadgeTone = "neutral" | "success" | "warning" | "danger" | "info";

export function resultTone(result?: DataQualityCheckResult | string | null): BadgeTone {
  switch (result) {
    case "PASSED":
      return "success";
    case "NOT_PASSED":
      return "danger";
    case "ERROR":
      return "warning";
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

export function formatDuration(durationMs?: number | null): string {
  if (durationMs === undefined || durationMs === null || durationMs < 0) return "—";
  if (durationMs < 1000) return `${durationMs} ms`;
  const seconds = Math.floor(durationMs / 1000);
  if (seconds < 60) return `${(durationMs / 1000).toFixed(1)} s`;
  const minutes = Math.floor(seconds / 60);
  const remaining = seconds % 60;
  return `${minutes}m ${remaining}s`;
}
