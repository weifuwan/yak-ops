const DATA_SYNC_TRIGGER_LABELS: Record<string, string> = {
  MANUAL: "手动运行",
  START_PROCESS: "手动运行",
  START_CURRENT_TASK_PROCESS: "指定节点启动",
  RECOVER_TOLERANCE_FAULT_PROCESS: "容错恢复",
  RECOVER_SUSPENDED_PROCESS: "恢复运行",
  START_FAILURE_TASK_PROCESS: "恢复失败任务",
  COMPLEMENT_DATA: "补数",
  SCHEDULER: "周期调度",
  SCHEDULE: "周期调度",
  REPEAT_RUNNING: "重新运行",
  PAUSE: "暂停",
  STOP: "停止",
  RECOVER_SERIAL_WAIT: "恢复串行等待",
  EXECUTE_TASK: "节点执行",
  DYNAMIC_GENERATION: "动态生成",
};

export function dataSyncTriggerText(value?: string | null): string {
  if (!value) return "-";
  return DATA_SYNC_TRIGGER_LABELS[value] ?? "未知触发";
}
