import { useQueryClient } from "@tanstack/react-query";
import { Button, Field, FieldLabel, Input, Modal, toast } from "@yak-ops/yak-ui";
import { useState } from "react";
import { runQualityMonitor, type DataQualityMonitor } from "@/service/data-quality";
import { qualityKeys, useQualityScope } from "../query-keys";

function previousDateString() {
  const date = new Date();
  date.setDate(date.getDate() - 1);
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${date.getFullYear()}-${month}-${day}`;
}

export function RunMonitorModal({
  monitor: runTarget,
  onClose,
  onStarted,
}: {
  monitor: DataQualityMonitor;
  onClose: () => void;
  onStarted: (executionNo: string) => void;
}) {
  const queryClient = useQueryClient();
  const scope = useQualityScope();
  const [businessDate, setBusinessDate] = useState(previousDateString);
  const [runError, setRunError] = useState<string>();
  const [runningId, setRunningId] = useState<number>();
  const runMonitor = async (monitor: DataQualityMonitor, date: string) => {
    if (!date) {
      setRunError("请选择业务日期");
      return;
    }
    setRunningId(monitor.id);
    setRunError(undefined);
    try {
      const execution = await runQualityMonitor(monitor.id, date);
      toast.success("已触发测试运行");
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
      onClose();
      onStarted(execution.executionNo);
    } catch (error) {
      const message = error instanceof Error ? error.message : "触发运行失败";
      setRunError(message);
      toast.error(message);
    } finally {
      setRunningId(undefined);
    }
  };

  return (
    <Modal
      open
      onClose={() => {
        if (runningId === undefined) onClose();
      }}
      title="测试运行"
      width={480}
      footer={
        <div className="flex items-center justify-end gap-2">
          <Button
            size="sm"
            variant="secondary"
            isDisabled={runningId !== undefined}
            onClick={() => onClose()}
          >
            取消
          </Button>
          <Button
            size="sm"
            variant="primary"
            isPending={runningId === runTarget.id}
            isDisabled={runningId !== undefined || !businessDate}
            onClick={() => void runMonitor(runTarget, businessDate)}
          >
            测试运行
          </Button>
        </div>
      }
    >
      <div className="space-y-3 text-sm">
        <div className="grid grid-cols-[96px_minmax(0,1fr)] gap-2 text-xs">
          <div className="text-[var(--yak-components-muted-text)]">质量监控</div>
          <div className="break-words font-medium">
            {runTarget.monitorName}（{runTarget.id}）
          </div>
          <div className="text-[var(--yak-components-muted-text)]">数据范围</div>
          <div className="break-words">{runTarget.whereClause || "全表"}</div>
          <div className="text-[var(--yak-components-muted-text)]">已启用规则数</div>
          <div>{runTarget.enabledRuleCount}</div>
        </div>
        <Field className="grid grid-cols-[96px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel required>业务日期</FieldLabel>
          <Input
            size="small"
            variant="outlined"
            type="date"
            value={businessDate}
            onChange={(event) => setBusinessDate(event.target.value)}
          />
        </Field>
        <div className="text-xs text-[var(--yak-components-muted-text)]">
          将运行该监控下所有已启用的规则。业务日期默认为前一天。
        </div>
        {runError ? (
          <div className="text-xs text-[var(--yak-components-danger-text)]">{runError}</div>
        ) : null}
      </div>
    </Modal>
  );
}
