import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "@yak-ops/yak-ui";

import {
  deleteQualityMonitor,
  disableQualityMonitor,
  enableQualityMonitor,
  runQualityMonitor,
  type DataQualityExecution,
  type DataQualityMonitor,
} from "@/service/data-quality";
import { qualityKeys } from "../query-keys";

export type MonitorActionKind = "enable" | "disable" | "run" | "delete";

export interface MonitorAction {
  kind: MonitorActionKind;
  monitor: Pick<DataQualityMonitor, "id" | "monitorName">;
}

const SUCCESS_MESSAGES: Record<MonitorActionKind, string> = {
  enable: "监控已启用",
  disable: "监控已停用",
  run: "手动执行已提交",
  delete: "监控已删除",
};

export function useMonitorActions(scope: string) {
  const queryClient = useQueryClient();
  const mutation = useMutation<
    DataQualityExecution | DataQualityMonitor | void,
    Error,
    MonitorAction
  >({
    mutationFn: (action) => {
      switch (action.kind) {
        case "enable":
          return enableQualityMonitor(action.monitor.id);
        case "disable":
          return disableQualityMonitor(action.monitor.id);
        case "run":
          return runQualityMonitor(action.monitor.id);
        case "delete":
          return deleteQualityMonitor(action.monitor.id);
      }
    },
    onSuccess: async (result, action) => {
      const suffix =
        action.kind === "run" && result && "executionNo" in result
          ? ` · ${result.executionNo}`
          : "";
      toast.success(`${SUCCESS_MESSAGES[action.kind]}${suffix}`);
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
    },
    onError: async (error) => {
      toast.error(error.message || "操作失败，请刷新后重试");
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
    },
  });

  return {
    pending: mutation.isPending,
    pendingKey:
      mutation.isPending && mutation.variables
        ? `${mutation.variables.monitor.id}:${mutation.variables.kind}`
        : undefined,
    execute: (action: MonitorAction, callbacks?: { onSuccess?: () => void }) => {
      if (mutation.isPending) return;
      mutation.mutate(action, callbacks);
    },
  };
}
