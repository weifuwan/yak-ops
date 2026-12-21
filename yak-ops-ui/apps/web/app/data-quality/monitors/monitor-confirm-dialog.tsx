import { Button, Modal } from "@yak-ops/yak-ui";

import type { MonitorActionKind } from "./use-monitor-actions";

const COPY: Record<
  Exclude<MonitorActionKind, "enable">,
  { title: string; body: string; confirm: string }
> = {
  run: {
    title: "手动执行监控",
    body: "确认立即执行该数据质量监控吗？执行将由 Worker 异步完成，结果可在执行记录中查看。",
    confirm: "开始执行",
  },
  disable: {
    title: "停用监控",
    body: "停用后将下线隐藏工作流与周期调度。存在运行中的实例时无法停用，请先等待执行完成或停止实例。",
    confirm: "确认停用",
  },
  delete: {
    title: "删除监控",
    body: "仅允许删除已停用且没有运行中实例的监控。删除后将清理隐藏工作流，但历史质量执行记录会保留。该操作不可恢复。",
    confirm: "确认删除",
  },
};

export function MonitorConfirmDialog({
  action,
  pending,
  onClose,
  onConfirm,
}: {
  action: { kind: Exclude<MonitorActionKind, "enable">; monitorName: string };
  pending: boolean;
  onClose: () => void;
  onConfirm: () => void;
}) {
  const copy = COPY[action.kind];
  return (
    <Modal
      open
      centered
      width={460}
      title={copy.title}
      onClose={() => {
        if (!pending) onClose();
      }}
      footer={
        <>
          <Button variant="secondary" size="sm" isDisabled={pending} onClick={onClose}>
            取消
          </Button>
          <Button
            size="sm"
            variant={action.kind === "delete" ? "danger" : "primary"}
            isPending={pending}
            isDisabled={pending}
            onClick={onConfirm}
          >
            {copy.confirm}
          </Button>
        </>
      }
    >
      <div className="space-y-2 text-sm leading-6 text-[var(--yak-components-panel-text)]">
        <p>
          {copy.title}「{action.monitorName}」？
        </p>
        <p className="rounded-md bg-[var(--yak-color-hover)] px-3 py-2 text-xs text-[var(--yak-components-muted-text)]">
          {copy.body}
        </p>
      </div>
    </Modal>
  );
}
