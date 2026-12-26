import { YAK_OPS_API_PREFIX } from "@/config/api";
import HttpUtils from "@/service/http/HttpUtils";

/**
 * Task types that belong to the standalone data-sync experience rather than
 * the general workflow node palette.
 */
export const HIDDEN_WORKFLOW_TASK_TYPES = new Set(["DATA_SYNC"]);

export function isVisibleWorkflowTaskType(taskType: string): boolean {
  return !HIDDEN_WORKFLOW_TASK_TYPES.has(taskType.toUpperCase());
}

/** Quality monitors own one generated hidden workflow named data_quality_<taskCode>. */
export function isQualityMonitorWorkflowName(name?: string | null): boolean {
  return /^data_quality_\d+$/i.test(name?.trim() ?? "");
}

const WORKFLOW_TASK_TYPE_LABELS: Record<string, string> = {
  DATA_QUALITY: "数据质量",
  DATA_SYNC: "数据同步",
  SQL: "SQL",
  SHELL: "Shell",
  PYTHON: "Python",
  JAVA: "Java",
  PROCEDURE: "存储过程",
  HTTP: "HTTP",
  GRPC: "gRPC",
  REMOTESHELL: "远程 Shell",
  SUB_WORKFLOW: "子工作流",
  DEPENDENT: "依赖节点",
  CONDITIONS: "条件",
  SWITCH: "分支",
};

export function workflowTaskTypeLabel(taskType?: string | null): string {
  if (!taskType) return "—";
  return WORKFLOW_TASK_TYPE_LABELS[taskType.toUpperCase()] ?? taskType;
}

export interface WorkflowTaskTypeRecord {
  taskType: string;
  taskCategory: string;
}

export const listWorkflowTaskTypes = (signal?: AbortSignal): Promise<WorkflowTaskTypeRecord[]> =>
  HttpUtils.getData<WorkflowTaskTypeRecord[]>(`${YAK_OPS_API_PREFIX}/task-plugins/types`, {
    signal,
  });
