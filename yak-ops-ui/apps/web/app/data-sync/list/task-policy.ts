import { isWorkflowActive } from "@/service/data-sync";
import type {
  DataSyncTaskInstanceRecord,
  DataSyncInstanceAction,
  DataSyncTaskRecord,
  DataSyncWorkflowInstance,
} from "@/service/data-sync";

export function taskPolicy(
  task: Pick<DataSyncTaskRecord, "status">,
  ready: boolean,
  active: boolean,
  workflow?: DataSyncWorkflowInstance,
  submitted?: number,
) {
  const awaitingSubmission = Boolean(submitted && (!workflow || workflow.id < submitted));
  const workflowActive =
    awaitingSubmission || Boolean(workflow && isWorkflowActive(workflow.state));
  const idle = ready && !workflowActive && !active;
  return {
    ready,
    awaitingSubmission,
    workflowActive,
    canRun: idle && task.status === "ONLINE",
    canUnpublish: idle && task.status === "ONLINE",
    canManage: idle && task.status === "OFFLINE",
  };
}
export type TaskPolicy = ReturnType<typeof taskPolicy>;

export function runtimeActions(record: DataSyncTaskRecord, latest?: DataSyncTaskInstanceRecord) {
  const available = latest?.availableActions ?? [];
  if (record.status !== "ONLINE") return available.filter((action) => action === "STOP");
  const updated =
    record.syncType === "REALTIME" &&
    record.publishedVersion != null &&
    latest &&
    record.publishedVersion !== latest.definitionVersion;
  const order: DataSyncInstanceAction[] = updated
    ? ["STOP", "RERUN", "RESUME", "RECOVER_FAILURE"]
    : ["STOP", "RESUME", "RECOVER_FAILURE", "RERUN"];
  return order.filter((action) => available.includes(action));
}
