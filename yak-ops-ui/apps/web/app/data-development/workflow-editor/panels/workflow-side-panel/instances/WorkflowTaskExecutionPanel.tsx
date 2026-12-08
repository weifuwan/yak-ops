import { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { ArrowLeft, Download, RefreshCw, Server } from "lucide-react";
import { toast } from "@yak-ops/yak-ui";

import {
  getTaskInstanceLog,
  downloadTaskInstanceLog,
} from "@/service/workflow/log";
import type { WorkflowInstanceTask } from "@/service/workflow/management";
import { TaskTypeBadgeIcon } from "../../../components/task-type-badge-icon";
import {
  formatDuration,
  formatTime,
  isExecutionActiveState,
  statusClass,
  statusLabel,
} from "../shared/utils";

type ExecutionTab = "log" | "result";

export function WorkflowTaskExecutionPanel({
  task,
  onBack,
}: {
  task: WorkflowInstanceTask;
  onBack: () => void;
}) {
  const [activeTab, setActiveTab] = useState<ExecutionTab>("log");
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
      isPageVisible && isExecutionActiveState(task.state) ? 3000 : false,
    refetchIntervalInBackground: false,
  });

  const contextText = useMemo(() => {
    if (!task.taskParams) return "";
    try {
      const params = JSON.parse(task.taskParams) as Record<string, unknown>;
      const taskType = task.taskType.toUpperCase();
      const result = taskType === "CONDITIONS"
        ? { conditionResult: params.conditionResult }
        : taskType === "SWITCH"
          ? { nextBranch: params.nextBranch }
          : null;
      if (!result || !Object.values(result).some((value) => value !== undefined && value !== null)) {
        return "";
      }
      return JSON.stringify(result, null, 2);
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
    <section className="flex h-full min-h-0 flex-1 flex-col bg-white">
      <header className="flex shrink-0 items-center gap-2 border-b border-[#e8ebf0] px-4 py-3">
        <button
          type="button"
          onClick={onBack}
          aria-label="返回实例详情"
          title="返回实例详情"
          className="flex size-7 shrink-0 cursor-pointer items-center justify-center rounded-md text-[#687385] transition-colors hover:bg-[#f1f3f6] hover:text-[#0033ff]"
        >
          <ArrowLeft size={16} />
        </button>
        <TaskTypeBadgeIcon taskType={task.taskType} size={30} />
        <div className="min-w-0 flex-1">
          <div className="truncate text-[13px] font-semibold leading-5 text-[#252a32]">
            {task.name}
          </div>
          <div className="mt-0.5 truncate text-[11px] leading-4 text-[#8b93a1]">
            {task.taskType} · 任务实例 #{task.id}
            {task.taskDefinitionVersion ? " · V" + task.taskDefinitionVersion : ""}
          </div>
        </div>
        <span
          className={
            "inline-flex shrink-0 items-center rounded-md px-2 py-1 text-[11px] font-medium leading-4 " +
            statusClass(task.state)
          }
        >
          {statusLabel(task.state)}
        </span>
      </header>

      <div className="grid shrink-0 grid-cols-2 gap-x-5 gap-y-3 border-b border-[#e8ebf0] px-4 py-4">
        <div className="min-w-0">
          <div className="text-[11px] leading-4 text-[#8b93a1]">运行耗时</div>
          <div className="mt-1 text-[13px] font-medium leading-5 text-[#303846]">
            {formatDuration(
              task.duration,
              task.startTime,
              task.endTime,
              isExecutionActiveState(task.state),
            )}
          </div>
        </div>
        <div className="min-w-0">
          <div className="text-[11px] leading-4 text-[#8b93a1]">重试次数</div>
          <div className="mt-1 text-[13px] font-medium leading-5 text-[#303846]">
            {String(task.retryTimes ?? 0) +
              (task.maxRetryTimes ? " / " + task.maxRetryTimes : "") +
              " 次"}
          </div>
        </div>
        <div className="min-w-0">
          <div className="text-[11px] leading-4 text-[#8b93a1]">开始时间</div>
          <div className="mt-1 truncate text-[12px] leading-5 text-[#4b5563]">
            {formatTime(task.startTime)}
          </div>
        </div>
        <div className="min-w-0">
          <div className="text-[11px] leading-4 text-[#8b93a1]">结束时间</div>
          <div className="mt-1 truncate text-[12px] leading-5 text-[#4b5563]">
            {formatTime(task.endTime)}
          </div>
        </div>
      </div>

      <div className="shrink-0 border-b border-[#e8ebf0] bg-[#fbfcfe] px-4 py-3">
        <div className="mb-2 flex items-center gap-1.5 text-[11px] font-medium text-[#737d8b]">
          <Server size={13} />
          执行环境
        </div>
        <div className="grid grid-cols-2 gap-x-4 gap-y-2.5">
          <div className="col-span-2 min-w-0">
            <div className="text-[11px] leading-4 text-[#8b93a1]">执行器地址</div>
            <div
              className="mt-1 break-all font-mono text-[12px] leading-5 text-[#303846]"
              title={task.host || "尚未分配执行器"}
            >
              {task.host || "尚未分配执行器"}
            </div>
          </div>
          <div className="min-w-0">
            <div className="text-[11px] leading-4 text-[#8b93a1]">Worker Group</div>
            <div className="mt-1 truncate text-[12px] font-medium leading-5 text-[#303846]" title={task.workerGroup || "-"}>
              {task.workerGroup || "-"}
            </div>
          </div>
          <div className="min-w-0">
            <div className="text-[11px] leading-4 text-[#8b93a1]">执行人</div>
            <div className="mt-1 truncate text-[12px] font-medium leading-5 text-[#303846]" title={task.executorName || "-"}>
              {task.executorName || "-"}
            </div>
          </div>
        </div>
      </div>

      <div className="flex h-11 shrink-0 items-center justify-between border-b border-[#e8ebf0] px-4">
        <div className="flex h-full items-center gap-5" role="tablist" aria-label="节点执行详情">
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === "log"}
            onClick={() => setActiveTab("log")}
            className={[
              "relative flex h-full cursor-pointer items-center text-[13px] transition-colors",
              activeTab === "log"
                ? "font-semibold text-[#0033ff]"
                : "text-[#737d8b] hover:text-[#303846]",
            ].join(" ")}
          >
            日志
            {activeTab === "log" ? (
              <span className="absolute inset-x-0 bottom-0 h-0.5 rounded-full bg-[#0033ff]" />
            ) : null}
          </button>
          {contextText ? (
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === "result"}
              onClick={() => setActiveTab("result")}
              className={[
                "relative flex h-full cursor-pointer items-center text-[13px] transition-colors",
                activeTab === "result"
                  ? "font-semibold text-[#0033ff]"
                  : "text-[#737d8b] hover:text-[#303846]",
              ].join(" ")}
            >
              运行结果
              {activeTab === "result" ? (
                <span className="absolute inset-x-0 bottom-0 h-0.5 rounded-full bg-[#0033ff]" />
              ) : null}
            </button>
          ) : null}
        </div>
        {activeTab === "log" ? (
          <div className="flex items-center gap-1">
            <button
              type="button"
              title="刷新日志"
              aria-label="刷新日志"
              onClick={() => void logQuery.refetch()}
              disabled={logQuery.isFetching}
              className="flex size-8 cursor-pointer items-center justify-center rounded-md text-[#737d8b] transition-colors hover:bg-[#f1f3f6] hover:text-[#0033ff] disabled:cursor-not-allowed disabled:opacity-40"
            >
              <RefreshCw size={14} className={logQuery.isFetching ? "animate-spin" : ""} />
            </button>
            <button
              type="button"
              title="下载日志"
              aria-label="下载日志"
              onClick={() => void handleDownload()}
              className="flex size-8 cursor-pointer items-center justify-center rounded-md text-[#737d8b] transition-colors hover:bg-[#f1f3f6] hover:text-[#0033ff]"
            >
              <Download size={14} />
            </button>
          </div>
        ) : null}
      </div>

      <div className="min-h-0 flex-1 overflow-auto p-3">
        {activeTab === "log" ? (
          logQuery.isPending ? (
            <div className="flex h-32 items-center justify-center text-[12px] text-[#8b93a1]">
              正在加载日志...
            </div>
          ) : logQuery.isError ? (
            <div className="flex h-32 flex-col items-center justify-center gap-2 text-[12px] text-[#b34d47]">
              <span>日志加载失败</span>
              <button
                type="button"
                onClick={() => void logQuery.refetch()}
                className="cursor-pointer font-medium text-[#0033ff] hover:underline"
              >
                重试
              </button>
            </div>
          ) : (
            <pre className="min-h-full whitespace-pre-wrap break-words rounded-lg bg-[#151719] p-4 font-mono text-[12px] leading-[1.65] text-[#e1e5eb]">
              {logQuery.data?.message || "暂无日志"}
            </pre>
          )
        ) : null}

        {activeTab === "result" && contextText ? (
          <pre className="whitespace-pre-wrap break-words rounded-lg border border-[#e7ebf0] bg-[#fafbfc] p-4 font-mono text-[12px] leading-[1.65] text-[#475467]">
            {contextText}
          </pre>
        ) : null}
      </div>
    </section>
  );
}
