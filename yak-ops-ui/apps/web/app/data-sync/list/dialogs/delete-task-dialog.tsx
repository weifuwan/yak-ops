import { Button, Modal } from "@yak-ops/yak-ui";

type Selection = { kind: "batch"; count: number } | { kind: "single"; name: string };

export function DeleteTaskDialog({
  selection,
  pending,
  disabled,
  onClose,
  onConfirm,
}: {
  selection: Selection;
  pending: boolean;
  disabled: boolean;
  onClose: () => void;
  onConfirm: () => void;
}) {
  const batch = selection.kind === "batch";
  return (
    <Modal
      open
      centered
      width={440}
      title={batch ? "批量删除同步任务" : "删除同步任务"}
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
            variant="danger"
            isPending={pending}
            isDisabled={disabled || pending}
            onClick={onConfirm}
          >
            确认删除
          </Button>
        </>
      }
    >
      <div className="space-y-2 text-sm leading-6 text-[var(--yak-components-collapse-section-icon)]">
        <p>
          {selection.kind === "batch"
            ? "确定删除选中的 " + selection.count + " 个同步任务吗？"
            : "确定删除任务“" + selection.name + "”吗？"}
        </p>
        <p className="rounded-md bg-[var(--yak-color-hover)] px-3 py-2 text-xs text-[var(--yak-components-muted-text)]">
          仅允许删除已下线且没有运行中实例的任务。执行实例、工作流实例、指标报告、Offset
          和恢复点记录将一并删除，执行日志文件会尝试清理。该操作不可恢复。
        </p>
      </div>
    </Modal>
  );
}
