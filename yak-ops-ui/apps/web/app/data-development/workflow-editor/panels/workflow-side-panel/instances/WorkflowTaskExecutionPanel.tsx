import { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { ChevronLeft, Download, RefreshCw } from "lucide-react";
import { toast } from "@yak-ops/yak-ui";

import {
  getTaskInstanceLog,
  downloadTaskInstanceLog,
} from "@/service/workflow/log";
import type { WorkflowInstanceTask } from "@/service/workflow/management";
import { formatTime } from "../shared/utils";

type ExecutionTab = "overview" | "log" | "params";

const ACTIVE_TASK_STATES = new Set([
  "SUBMITTED_SUCCESS",
  "RUNNING_EXECUTION",
  "DISPATCH",
  "DELAY_EXECUTION",
]);

function taskStateLabel(state: string) {
  const labels: Record<string, string> = {
    SUBMITTED_SUCCESS: "已提交",
    RUNNING_EXECUTION: "运行中",
    DISPATCH: "待调度",
    DELAY_EXECUTION: "等待执行",
    SUCCESS: "成功",
    FORCED_SUCCESS: "强制成功",
    FAILURE: "失败",
    NEED_FAULT_TOLERANCE: "待容错",
    PAUSE: "已暂停",
    KILL: "已停止",
  };
  return labels[state] ?? state;
}

function taskStateClass(state: string) {
  if (state === "SUCCESS" || state === "FORCED_SUCCESS") {
    return "bg-[#edf8f1] text-[#25834b]";
  }
  if (state === "FAILURE") return "bg-[#fff0ef] text-[#cf4a43]";
  if (state === "NEED_FAULT_TOLERANCE" || state === "PAUSE") {
    return "bg-[#fff7e8] text-[#a56b12]";
  }
  if (ACTIVE_TASK_STATES.has(state)) return "bg-[#edf3ff] text-[#3568c8]";
  return "bg-[#f1f3f5] text-[#687282]";
}

export function WorkflowTaskExecutionPanel({
  task,
  onBack,
}: {
  task: WorkflowInstanceTask;
  onBack: () => void;
}) {
  const [activeTab, setActiveTab] = useState<ExecutionTab>("overview");
  const [isPageVisible, setIsPageVisible] = useState(
    () => typeof document === "undefined" || document.visibilityState === "visible",
  );

  useEffect(() => {
    const updateVisibility = () => {
      setIsPageVisible(document.visibilityState === "visible");
    };
    document.addEventListener("visibilitychange", updateVisibility);
    return () => document.removeEventListener("visibilitychange", updateVisibility);
  }, []);

  const logQuery = useQuery({
    queryKey: ["workflow-management", "task-instance-log", task.id],
    queryFn: ({ signal }) => getTaskInstanceLog(task.id, 0, 1000, signal),
    enabled: activeTab === "log",
    refetchInterval: () =>
      isPageVisible && ACTIVE_TASK_STATES.has(task.state) ? 3000 : false,
    refetchIntervalInBackground: false,
  });

  const parameterText = useMemo(() => {
    if (!task.taskParams) return "";
    try {
      const params = JSON.parse(task.taskParams) as Record<string, unknown>;
      const taskType = task.taskType.toUpperCase();
      const result = taskType === "CONDITIONS"
        ? { conditionResult: params.conditionResult }
        : taskType === "SWITCH"
          ? { nextBranch: params.nextBranch }
          : null;
      return result ? JSON.stringify(result, null, 2) : "";
    } catch {
      return "";
    }
  }, [task.taskParams, task.taskType]);

  const handleDownload = async () => {
    try {
      const blob = await downloadTaskInstanceLog(task.id);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement("a");
      anchor.href = url;
      anchor.download = "task-" + task.id + ".log";
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(url);
    } catch (error) {
      toast.error("日志下载失败", {
        description: error instanceof Error ? error.message : "请稍后重试。",
      });
    }
  };

  return (
    <section className="flex min-h-0 flex-1 flex-col">
      <header className="flex shrink-0 items-start gap-2 border-b border-[#e8ebf0] px-3 py-3">
        <button
          type="button"
          onClick={onBack}
          aria-label="返回节点执行列表"
          title="返回节点执行列表"
          className="mt-0.5 flex size-6 shrink-0 items-center justify-center rounded text-[#7b8492] hover:bg-[#f1f3f6] hover:text-[#303846]"
        >
          <ChevronLeft size={16} />
        </button>
        <div className="min-w-0 flex-1">
          <div className="truncate text-xs font-semibold text-[#303846]">{task.name}</div>
          <div className="mt-1 text-[10px] text-[#8b93a1]">
            {task.taskType} · 实例 #{task.id}
          </div>
        </div>
        <span className={"shrink-0 rounded px-2 py-0.5 text-[10px] " + taskStateClass(task.state)}>
          {taskStateLabel(task.state)}
        </span>
      </header>

      <div className="grid shrink-0 grid-cols-2 gap-x-3 gap-y-3 border-b border-[#e8ebf0] px-4 py-3">
        <div>
          <div className="text-[10px] text-[#8b93a1]">运行耗时</div>
          <div className="mt-1 text-xs font-medium text-[#3d4654]">{task.duration || "-"}</div>
        </div>
        <div>
          <div className="text-[10px] text-[#8b93a1]">重试次数</div>
          <div className="mt-1 text-xs font-medium text-[#3d4654]">{task.retryTimes ?? 0}</div>
        </div>
        <div>
          <div className="text-[10px] text-[#8b93a1]">开始时间</div>
          <div className="mt-1 text-xs text-[#4c5666]">{formatTime(task.startTime)}</div>
        </div>
        <div>
          <div className="text-[10px] text-[#8b93a1]">结束时间</div>
          <div className="mt-1 text-xs text-[#4c5666]">{formatTime(task.endTime)}</div>
        </div>
        <div>
          <div className="text-[10px] text-[#8b93a1]">Worker</div>
          <div className="mt-1 truncate text-xs text-[#4c5666]">{task.host || "-"}</div>
        </div>
        <div>
          <div className="text-[10px] text-[#8b93a1]">执行人</div>
          <div className="mt-1 truncate text-xs text-[#4c5666]">{task.executorName || "-"}</div>
        </div>
      </div>

      <div className="flex h-10 shrink-0 items-center justify-between border-b border-[#e8ebf0] px-3">
        <div className="flex h-full items-center gap-4">
          {([
            ["overview", "概况"],
            ["log", "日志"],
            ["params", "参数"],
          ] as Array<[ExecutionTab, string]>).map(([tab, label]) => (
            <button
              key={tab}
              type="button"
              onClick={() => setActiveTab(tab)}
              className={[
                "relative flex h-full items-center text-xs transition-colors",
                activeTab === tab ? "font-medium text-[#315efb]" : "text-[#7b8492] hover:text-[#303846]",
              ].join(" ")}
            >
              {label}
              {activeTab === tab ? (
                <span className="absolute inset-x-0 bottom-0 h-0.5 rounded-full bg-[#315efb]" />
              ) : null}
            </button>
          ))}
        </div>
        {activeTab === "log" ? (
          <div className="flex items-center gap-1">
            <button
              type="button"
              title="刷新日志"
              aria-label="刷新日志"
              onClick={() => void logQuery.refetch()}
              disabled={logQuery.isFetching}
              className="flex size-7 items-center justify-center rounded text-[#7b8492] hover:bg-[#f1f3f6] disabled:opacity-50"
            >
              <RefreshCw size={13} className={logQuery.isFetching ? "animate-spin" : ""} />
            </button>
            <button
              type="button"
              title="下载日志"
              aria-label="下载日志"
              onClick={() => void handleDownload()}
              className="flex size-7 items-center justify-center rounded text-[#7b8492] hover:bg-[#f1f3f6]"
            >
              <Download size={13} />
            </button>
          </div>
        ) : null}
      </div>

      <div className="min-h-0 flex-1 overflow-auto p-3">
        {activeTab === "overview" ? (
          <div className="space-y-3">
            <div className="rounded-lg border border-[#e7ebf0] bg-white p-3">
              <div className="text-xs font-medium text-[#3d4654]">任务实例</div>
              <div className="mt-2 grid grid-cols-2 gap-3 text-xs">
                <div>
                  <div className="text-[10px] text-[#8b93a1]">Task Code</div>
                  <div className="mt-1 break-all text-[#4c5666]">{task.taskCode}</div>
                </div>
                <div>
                  <div className="text-[10px] text-[#8b93a1]">定义版本</div>
                  <div className="mt-1 text-[#4c5666]">{task.taskDefinitionVersion ?? "-"}</div>
                </div>
                <div>
                  <div className="text-[10px] text-[#8b93a1]">Worker Group</div>
                  <div className="mt-1 break-all text-[#4c5666]">{task.workerGroup || "-"}</div>
                </div>
                <div>
                  <div className="text-[10px] text-[#8b93a1]">提交时间</div>
                  <div className="mt-1 text-[#4c5666]">{formatTime(task.submitTime)}</div>
                </div>
              </div>
            </div>
          </div>
        ) : null}

        {activeTab === "log" ? (
          logQuery.isPending ? (
            <div className="py-8 text-center text-xs text-[#8b93a1]">正在加载日志...</div>
          ) : logQuery.isError ? (
            <div className="py-8 text-center text-xs text-[#b34d47]">
              日志加载失败
              <button
                type="button"
                onClick={() => void logQuery.refetch()}
                className="ml-2 text-[#315efb] hover:underline"
              >
                重试
              </button>
            </div>
          ) : (
            <pre className="min-h-full whitespace-pre-wrap break-all rounded-md bg-[#111315] p-3 text-[10px] leading-5 text-[#e7e9ed]">
              {logQuery.data?.message || "暂无日志"}
            </pre>
          )
        ) : null}

        {activeTab === "params" ? (
          <div className="space-y-3">
            {parameterText ? (
              <div className="space-y-2">
                <div className="text-xs font-medium text-[#3d4654]">分支执行结果</div>
                <pre className="whitespace-pre-wrap break-all rounded-md border border-[#e7ebf0] bg-[#fafbfc] p-3 text-[10px] leading-5 text-[#475467]">
                  {parameterText}
                </pre>
              </div>
            ) : null}
            {task.taskInstanceDependentResults?.length ? (
              <div className="space-y-2">
                <div className="text-xs font-medium text-[#3d4654]">上游依赖结果</div>
                <pre className="max-h-64 overflow-auto whitespace-pre-wrap break-all rounded-md border border-[#e7ebf0] bg-[#fafbfc] p-3 text-[10px] leading-5 text-[#475467]">
                  {JSON.stringify(task.taskInstanceDependentResults, null, 2)}
                </pre>
              </div>
            ) : null}
            {!parameterText && !task.taskInstanceDependentResults?.length ? (
              <div className="rounded-lg border border-dashed border-[#dfe3e8] px-3 py-8 text-center text-xs text-[#8b93a1]">
                当前任务没有可展示的运行上下文
              </div>
            ) : null}
            <div className="text-[10px] leading-5 text-[#98a1ae]">
              仅展示分支执行结果和依赖上下文。原始任务配置、脚本及连接器参数不在运行态回显；通用输入/输出快照目前尚未持久化。
            </div>
          </div>
        ) : null}
      </div>
    </section>
  );
}
