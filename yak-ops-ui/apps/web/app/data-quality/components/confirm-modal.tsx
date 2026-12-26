import { Button, Modal } from "@yak-ops/yak-ui";
import { useState } from "react";

export function ConfirmModal({
  open,
  title,
  message,
  confirmLabel = "确认",
  danger = false,
  onClose,
  onConfirm,
}: {
  open: boolean;
  title: string;
  message: string;
  confirmLabel?: string;
  danger?: boolean;
  onClose: () => void;
  onConfirm: () => Promise<void> | void;
}) {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string>();
  const handleConfirm = async () => {
    setPending(true);
    setError(undefined);
    try {
      await onConfirm();
      onClose();
    } catch (confirmError) {
      setError(confirmError instanceof Error ? confirmError.message : "操作失败");
    } finally {
      setPending(false);
    }
  };
  return (
    <Modal
      open={open}
      onClose={() => {
        if (!pending) onClose();
      }}
      title={title}
      width={440}
      footer={
        <div className="flex items-center justify-end gap-2">
          <Button size="sm" variant="secondary" isDisabled={pending} onClick={onClose}>
            取消
          </Button>
          <Button
            size="sm"
            variant={danger ? "danger" : "primary"}
            isPending={pending}
            isDisabled={pending}
            onClick={() => void handleConfirm()}
          >
            {confirmLabel}
          </Button>
        </div>
      }
    >
      <div className="space-y-2 text-sm">
        <p>{message}</p>
        {error ? (
          <div className="text-xs text-[var(--yak-components-danger-text)]">{error}</div>
        ) : null}
      </div>
    </Modal>
  );
}
