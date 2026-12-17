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

export interface WorkflowTaskTypeRecord {
  taskType: string;
  taskCategory: string;
}

export const listWorkflowTaskTypes = (
  signal?: AbortSignal,
): Promise<WorkflowTaskTypeRecord[]> =>
  HttpUtils.getData<WorkflowTaskTypeRecord[]>(
    `${YAK_OPS_API_PREFIX}/task-plugins/types`,
    { signal },
  );
