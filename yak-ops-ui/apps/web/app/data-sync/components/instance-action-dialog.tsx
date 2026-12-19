import { useEffect, useState } from "react";

import { Button, Checkbox, Modal } from "@yak-ops/yak-ui";

import type { DataSyncInstanceAction } from "@/service/data-sync";

export const DATA_SYNC_INSTANCE_ACTION_LABELS: Record<DataSyncInstanceAction, string> = {
  STOP: "停止",
  RESUME: "恢复",
  RECOVER_FAILURE: "恢复失败任务",
  RERUN: "重新运行",
};

export function dataSyncInstanceActionLabel(
  _syncType: string,
  action: DataSyncInstanceAction,
): string {
  return DATA_SYNC_INSTANCE_ACTION_LABELS[action];
}

export function dataSyncInstanceActionDescription(
  syncType: string,
  action: DataSyncInstanceAction,
): string {
  if (syncType === "REALTIME") {
    const descriptions: Record<DataSyncInstanceAction, string> = {
      STOP: "停止当前实时同步任务。可以选择在停止前生成 Savepoint，以便后续从该恢复点继续同步。",
      RESUME: "保留原实例版本，从最近的有效 Checkpoint 或 Savepoint 继续同步。",
      RECOVER_FAILURE: "保留原实例版本，从最近的有效 Checkpoint 或 Savepoint 恢复同步。",
      RERUN: "使用最新已发布版本从头同步，不加载旧 Checkpoint 或 Savepoint。",
    };
    return descriptions[action];
  }

  const descriptions: Record<DataSyncInstanceAction, string> = {
    STOP: "停止当前离线工作流实例，不创建 Flink Savepoint。",
    RESUME: "按工作流引擎的恢复规则继续执行。离线同步不使用平台管理的 Checkpoint / Savepoint 断点续传。",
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
  syncType: string;
  action?: DataSyncInstanceAction;
  taskName?: string;
  instanceId?: string;
  pending: boolean;
  onCancel: () => void;
  onConfirm: (savepoint: boolean) => void;
}) {
  const [savepoint, setSavepoint] = useState(true);
  const showSavepointOption = syncType === "REALTIME" && action === "STOP";
  const label = action ? dataSyncInstanceActionLabel(syncType, action) : "操作";

  useEffect(() => {
    setSavepoint(showSavepointOption);
  }, [open, showSavepointOption]);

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
            variant={action === "STOP" ? "danger" : "primary"}
            isPending={pending}
            isDisabled={!action}
            onClick={() => onConfirm(savepoint)}
          >
            确认{label}
          </Button>
        </>
      }
    >
      {action ? (
        <div className="space-y-2 text-sm">
          {!(syncType === "REALTIME" && action === "STOP") ? (
            <p>{dataSyncInstanceActionDescription(syncType, action)}</p>
          ) : null}
          {showSavepointOption ? (
            <div className="space-y-2 rounded-md border border-[var(--yak-components-panel-border)] px-3 py-3">
              <label className="flex cursor-pointer items-center gap-2 text-sm">
                <Checkbox
                  checked={savepoint}
                  disabled={pending}
                  onCheckedChange={(checked) => setSavepoint(checked === true)}
                />
                <span className="font-medium">同时保存 Savepoint</span>
              </label>
              <p className="pl-6 text-xs leading-5 text-[var(--yak-components-muted-text)]">
                {savepoint
                  ? "停止前生成 Savepoint，后续可从该恢复点继续同步。"
                  : "不生成新的 Savepoint，已有恢复点保留。"}
              </p>
            </div>
          ) : null}
          <div className="rounded-md bg-[#f7f8fa] px-3 py-2 text-xs text-[var(--yak-components-muted-text)]">
            {taskName ? <div>任务：{taskName}</div> : null}
            {instanceId ? <div className="mt-1">实例：#{instanceId}</div> : null}
          </div>
        </div>
      ) : null}
    </Modal>
  );
}
