import { useNavigate } from "react-router-dom";
import {
  workflowStatusText,
  type DataSyncInstanceAction,
  type DataSyncTaskInstanceRecord,
  type DataSyncTaskRecord,
  type DataSyncWorkflowInstance,
} from "@/service/data-sync";
import { dataSyncInstanceActionLabel } from "../components/instance-action-dialog";
import { runtimeActions, type TaskPolicy } from "./task-policy";
import { DataSyncTaskLifecycleActions } from "./task-lifecycle";
import type { TaskCommand } from "./use-task-actions";

interface TaskActionsProps {
  record: DataSyncTaskRecord;
  latest?: DataSyncTaskInstanceRecord;
  workflow?: DataSyncWorkflowInstance;
  policy: TaskPolicy;
  actionKey?: string;
  onCommand: (value: TaskCommand) => void;
  onAlert: (task: DataSyncTaskRecord) => void;
  onDelete: (task: DataSyncTaskRecord) => void;
}

function runtimeLabel(
  record: DataSyncTaskRecord,
  policy: TaskPolicy,
  latest?: DataSyncTaskInstanceRecord,
  workflow?: DataSyncWorkflowInstance,
) {
  if (policy.awaitingSubmission) return "启动中";
  if (policy.workflowActive && workflow) return workflowStatusText(workflow.state);
  if (latest) return "暂无可用操作";
  return record.syncType === "REALTIME" ? "启动" : "运行";
}

export function TaskActions({
  record,
  latest,
  workflow,
  policy,
  actionKey,
  onCommand,
  onAlert,
  onDelete,
}: TaskActionsProps) {
  const navigate = useNavigate();
  const [primary, ...other] = runtimeActions(record, latest);
  const runningAction = actionKey === record.id + ":instance-action";
  const canStart = policy.canRun && !latest;
  const instanceAction = (action: DataSyncInstanceAction) => {
    if (latest) onCommand({ kind: "instance-action", task: record, instanceId: latest.id, action });
  };
  const runtimeAction =
    primary || record.status === "ONLINE"
      ? {
          label: primary
            ? dataSyncInstanceActionLabel(record.syncType, primary)
            : runtimeLabel(record, policy, latest, workflow),
          className:
            primary === "STOP"
              ? "!text-[var(--yak-components-danger-text)] hover:!text-[var(--yak-components-danger-text)] hover:!bg-[var(--yak-components-badge-danger-bg)]"
              : primary || canStart
                ? "text-[var(--yak-color-primary)]"
                : "text-[var(--yak-components-collapse-section-icon)]",
          loading: runningAction || actionKey === record.id + ":run",
          disabled: primary ? !policy.ready : !canStart,
          onClick: () => {
            if (primary) instanceAction(primary);
            else if (canStart) onCommand({ kind: "run", task: record });
          },
        }
      : undefined;
  return (
    <DataSyncTaskLifecycleActions
      record={record}
      policy={policy}
      actionKey={actionKey}
      runtimeAction={runtimeAction}
      runtimeMenuActions={other.map((action) => ({
        key: action,
        label: dataSyncInstanceActionLabel(record.syncType, action),
        disabled: !policy.ready,
        loading: runningAction,
        className: "text-[var(--yak-color-primary)]",
        onClick: () => instanceAction(action),
      }))}
      onPublish={(task) => onCommand({ kind: "publish", task })}
      onUnpublish={(task) => onCommand({ kind: "unpublish", task })}
      onAlertConfig={onAlert}
      onEdit={(task) => navigate("/data-sync/" + task.id + "/edit")}
      onDetail={(task) => navigate("/data-sync/" + task.id + "/detail")}
      onDelete={onDelete}
    />
  );
}
