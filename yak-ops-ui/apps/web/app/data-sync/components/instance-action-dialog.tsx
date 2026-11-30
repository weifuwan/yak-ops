import { Button, Modal } from "@yak-ops/yak-ui";

import type { DataSyncInstanceAction, DataSyncType } from "@/service/data-sync";

export const DATA_SYNC_INSTANCE_ACTION_LABELS: Record<DataSyncInstanceAction, string> = {
  STOP: "停止",
  RESUME: "恢复",
  RECOVER_FAILURE: "恢复失败任务",
  RERUN: "重新运行",
};

export function dataSyncInstanceActionLabel(
  syncType: DataSyncType,
  action: DataSyncInstanceAction,
): string {
  return syncType === "REALTIME" && action === "STOP"
    ? "停止并保存"
    : DATA_SYNC_INSTANCE_ACTION_LABELS[action];
}

export function dataSyncInstanceActionDescription(
  syncType: DataSyncType,
  action: DataSyncInstanceAction,
): string {
  if (syncType === "REALTIME") {
    const descriptions: Record<DataSyncInstanceAction, string> = {
      STOP: "请求 Flink 生成 Savepoint 后停止当前实时任务。成功后会保存恢复点。",
      RESUME: "使用当前实例最近的有效 Checkpoint 或 Savepoint 创建新实例，从原进度继续执行。",
      RECOVER_FAILURE: "使用当前实例最近的有效 Checkpoint 或 Savepoint 创建新实例，恢复失败的实时同步。",
      RERUN: "创建全新的实时同步实例，从头开始执行，不加载旧 Checkpoint 或 Savepoint。",
    };
    return descriptions[action];
  }

  const descriptions: Record<DataSyncInstanceAction, string> = {
    STOP: "停止当前离线工作流实例，不创建 Flink Savepoint。",
    RESUME: "按工作流引擎的恢复规则继续执行。离线 JDBC Source V1 不提供 Checkpoint / Savepoint 断点续传。",
    RECOVER_FAILURE: "恢复当前工作流实例中的失败任务，已成功的任务按工作流引擎规则处理。",
    RERUN: "重新运行当前工作流实例，按照工作流引擎的重跑规则执行。",
  };
  return descriptions[action];
}

export function InstanceActionConfirmDialog({
  open,
  syncType,
  action,
  taskName,
  instanceId,
  pending,
  onCancel,
  onConfirm,
}: {
  open: boolean;
  syncType: DataSyncType;
  action?: DataSyncInstanceAction;
  taskName?: string;
  instanceId?: string;
  pending: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  const label = action ? dataSyncInstanceActionLabel(syncType, action) : "操作";

  return (
    <Modal
      open={open}
      centered
      width={480}
      title={action ? label + "数据同步实例" : "实例操作"}
      onClose={() => {
        if (!pending) onCancel();
      }}
      footer={
        <>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={pending}
            onClick={onCancel}
          >
            取消
          </Button>
          <Button
            size="sm"
            variant="primary"
            isPending={pending}
            isDisabled={!action}
            onClick={onConfirm}
          >
            确认{label}
          </Button>
        </>
      }
    >
      {action ? (
        <div className="space-y-2 text-sm">
          <p>{dataSyncInstanceActionDescription(syncType, action)}</p>
          <div className="rounded-md bg-[#f7f8fa] px-3 py-2 text-xs text-[var(--yak-components-muted-text)]">
            {taskName ? <div>任务：{taskName}</div> : null}
            {instanceId ? <div className="mt-1">实例：#{instanceId}</div> : null}
          </div>
        </div>
      ) : null}
    </Modal>
  );
}
