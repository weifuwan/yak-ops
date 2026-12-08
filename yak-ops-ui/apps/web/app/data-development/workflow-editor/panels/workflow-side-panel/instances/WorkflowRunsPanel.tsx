import { useEffect, useRef, useState } from "react";
import type { WorkflowInstanceTask } from "@/service/workflow/management";

import {
  ArrowLeft,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  CircleAlert,
  CircleMinus,
  LoaderCircle,
  PauseCircle,
  Search,
} from "lucide-react";

import {
  EmptyState,
  PanelNotice,
} from "../components/PanelPrimitives";
import {
  formatDuration,
  formatTime,
  isExecutionActiveState,
  statusClass,
  statusLabel,
} from "../shared/utils";
import type { WorkflowSidePanelController } from "../hooks/useWorkflowSidePanelController";
import { TaskTypeBadgeIcon } from "../../../components/task-type-badge-icon";
import { WorkflowTaskExecutionPanel } from "./WorkflowTaskExecutionPanel";

const HISTORY_STATE_OPTIONS = [
  { value: "ALL", label: "全部状态" },
  { value: "RUNNING_EXECUTION", label: "运行中" },
  { value: "SUCCESS", label: "成功" },
  { value: "FAILURE", label: "失败" },
  { value: "STOP", label: "已停止" },
  { value: "PAUSE", label: "已暂停" },
];

function StateBadge({ state }: { state?: string | null }) {
  const iconClass = "size-[13px] shrink-0";
  const icon =
    state === "SUCCESS" || state === "FORCED_SUCCESS" ? (
      <CheckCircle2 className={iconClass + " text-[#25834b]"} />
    ) : state === "FAILURE" ? (
      <CircleAlert className={iconClass + " text-[#cf4a43]"} />
    ) : state === "PAUSE" ||
      state === "READY_PAUSE" ||
      state === "READY_STOP" ||
      state === "NEED_FAULT_TOLERANCE" ? (
      <PauseCircle className={iconClass + " text-[#a56b12]"} />
    ) : isExecutionActiveState(state) ? (
      <LoaderCircle className={iconClass + " animate-spin text-[#3568c8]"} />
    ) : (
      <CircleMinus className={iconClass + " text-[#687282]"} />
    );

  return (
    <span
      className={
        "inline-flex shrink-0 items-center gap-1.5 rounded-md px-2 py-1 text-[11px] font-medium leading-4 " +
        statusClass(state)
      }
    >
      {icon}
      {statusLabel(state)}
    </span>
  );
}

export function WorkflowRunsPanel({
  controller,
  selectedExecutionTaskId,
  onExecutionTaskSelect,
  onExecutionTaskBack,
}: {
  controller: WorkflowSidePanelController;
  selectedExecutionTaskId: number | null;
  onExecutionTaskSelect: (taskInstanceId: number) => void;
  onExecutionTaskBack: () => void;
}) {
  const [displayedTask, setDisplayedTask] = useState<WorkflowInstanceTask | null>(null);
  const [isTaskDetailVisible, setIsTaskDetailVisible] = useState(false);
  const overviewRef = useRef<HTMLDivElement>(null);
  const taskDetailRef = useRef<HTMLDivElement>(null);

  const {
    selectedInstanceId,
    setSelectedInstanceId,
    selectedInstance,
    selectedInstanceQuery,
    instanceTasksQuery,
    tasks,
    instances,
    instancesQuery,
    historyPageNo,
    historyPageSize,
    historyTotal,
    historySearchInput,
    setHistorySearchInput,
    historyStateFilter,
    setHistoryStateFilter,
    historyPageSizeOptions,
    onHistoryPageChange,
  } = controller;

  useEffect(() => {
    if (selectedExecutionTaskId !== null) {
      const task = tasks.find((item) => item.id === selectedExecutionTaskId);
      if (task) {
        if (task !== displayedTask) setDisplayedTask(task);
      } else if (displayedTask?.id !== selectedExecutionTaskId) {
        setDisplayedTask(null);
      }
      setIsTaskDetailVisible(true);
      return;
    }

    setIsTaskDetailVisible(false);
    if (!displayedTask) return;

    const timeoutId = window.setTimeout(() => setDisplayedTask(null), 220);
    return () => window.clearTimeout(timeoutId);
  }, [selectedExecutionTaskId, tasks, displayedTask]);

  useEffect(() => {
    if (overviewRef.current) overviewRef.current.inert = isTaskDetailVisible;
    if (taskDetailRef.current) taskDetailRef.current.inert = !isTaskDetailVisible;
  }, [isTaskDetailVisible]);

  const renderHistory = () => {
    const pageCount = Math.max(1, Math.ceil(historyTotal / historyPageSize));

    return (
      <section className="flex h-full min-h-0 flex-col bg-white">
        <div className="shrink-0 space-y-3 border-b border-[#e8ebf0] px-4 py-3">
          <div className="flex items-center gap-2">
            <div className="relative min-w-0 flex-1">
              <Search
                size={15}
                className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-[#9aa1ab]"
              />
              <input
                type="search"
                aria-label="搜索运行实例"
                placeholder="搜索实例名称或 ID"
                value={historySearchInput}
                onChange={(event) => setHistorySearchInput(event.target.value)}
                className="h-9 w-full rounded-lg border border-[#e1e5eb] bg-white pl-9 pr-3 text-[13px] text-[#252a32] outline-none transition-colors placeholder:text-[#a0a7b2] focus:border-[#0033ff] focus:ring-2 focus:ring-[#0033ff]/10"
              />
            </div>
            <select
              aria-label="运行状态筛选"
              value={historyStateFilter}
              onChange={(event) => setHistoryStateFilter(event.target.value)}
              className="h-9 w-[112px] shrink-0 cursor-pointer rounded-lg border border-[#e1e5eb] bg-white px-2 text-[12px] text-[#4b5563] outline-none transition-colors hover:border-[#cbd2dc] focus:border-[#0033ff]"
            >
              {HISTORY_STATE_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </div>
          <div className="flex items-center justify-between">
            <span className="text-[11px] text-[#8b93a1]">
              共 {historyTotal.toLocaleString("zh-CN")} 次运行
            </span>
            <span className="text-[11px] text-[#a0a7b2]">每 5 秒更新</span>
          </div>
        </div>

        <div className="min-h-0 flex-1 overflow-y-auto">
          {instancesQuery.isPending ? (
            <div className="divide-y divide-[#edf0f3]">
              {[0, 1, 2, 3, 4].map((item) => (
                <div key={item} className="space-y-2 px-4 py-4">
                  <div className="h-3 w-3/5 animate-pulse rounded bg-[#eef1f5]" />
                  <div className="h-3 w-4/5 animate-pulse rounded bg-[#f3f5f7]" />
                </div>
              ))}
            </div>
          ) : instancesQuery.isError ? (
            <div className="p-4">
              <PanelNotice tone="warning">
                运行记录加载失败。
                <button
                  type="button"
                  onClick={() => void instancesQuery.refetch()}
                  className="ml-2 cursor-pointer font-medium text-[#0033ff] hover:underline"
                >
                  重试
                </button>
              </PanelNotice>
            </div>
          ) : instances.length === 0 ? (
            <div className="px-4 py-8">
              <EmptyState
                title={historySearchInput.trim() || historyStateFilter !== "ALL" ? "没有匹配的运行记录" : "暂无运行记录"}
                description={
                  historySearchInput.trim() || historyStateFilter !== "ALL"
                    ? "试试调整搜索内容或状态筛选。"
                    : "工作流执行后，记录会显示在这里。"
                }
              />
            </div>
          ) : (
            <div className="divide-y divide-[#edf0f3]">
              {instances.map((instance) => (
                <button
                  key={instance.id}
                  type="button"
                  aria-pressed={selectedInstanceId === instance.id}
                  onClick={() => setSelectedInstanceId(instance.id)}
                  className={[
                    "group flex w-full cursor-pointer flex-col gap-2 px-4 py-3.5 text-left transition-colors",
                    "hover:bg-[#f7f9fc] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-[#0033ff]/35",
                    selectedInstanceId === instance.id ? "bg-[#f3f6ff]" : "bg-white",
                  ].join(" ")}
                >
                  <div className="flex min-w-0 items-center justify-between gap-2">
                    <span className="min-w-0 truncate text-[13px] font-semibold leading-5 text-[#252a32] group-hover:text-[#0033ff]">
                      {instance.name || "工作流实例 #" + instance.id}
                    </span>
                    <StateBadge state={instance.state} />
                  </div>
                  <div className="flex min-w-0 items-center justify-between gap-2 text-[11px] leading-4 text-[#858d99]">
                    <span className="shrink-0">
                      实例 #{instance.id} · V{instance.workflowDefinitionVersion}
                    </span>
                    <span className="min-w-0 truncate text-right tabular-nums">
                      {formatTime(instance.startTime)} ·{" "}
                      {formatDuration(
                        instance.duration,
                        instance.startTime,
                        instance.endTime,
                        isExecutionActiveState(instance.state),
                      )}
                    </span>
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>

        <footer className="flex shrink-0 items-center justify-between gap-2 border-t border-[#e8ebf0] px-4 py-3">
          <span className="text-[11px] text-[#8b93a1]">
            {historyTotal === 0 ? "0 条记录" : `${(historyPageNo - 1) * historyPageSize + 1}-${Math.min(historyPageNo * historyPageSize, historyTotal)} / ${historyTotal}`}
          </span>
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              aria-label="上一页"
              title="上一页"
              disabled={historyPageNo <= 1 || instancesQuery.isFetching}
              onClick={() => onHistoryPageChange(historyPageNo - 1, historyPageSize)}
              className="flex size-7 cursor-pointer items-center justify-center rounded-md text-[#687385] transition-colors hover:bg-[#f1f3f6] disabled:cursor-not-allowed disabled:opacity-35"
            >
              <ChevronLeft size={15} />
            </button>
            <span className="min-w-[42px] text-center text-[11px] tabular-nums text-[#596273]">
              {historyPageNo} / {pageCount}
            </span>
            <button
              type="button"
              aria-label="下一页"
              title="下一页"
              disabled={historyPageNo >= pageCount || instancesQuery.isFetching}
              onClick={() => onHistoryPageChange(historyPageNo + 1, historyPageSize)}
              className="flex size-7 cursor-pointer items-center justify-center rounded-md text-[#687385] transition-colors hover:bg-[#f1f3f6] disabled:cursor-not-allowed disabled:opacity-35"
            >
              <ChevronRight size={15} />
            </button>
            <select
              aria-label="每页记录数"
              value={historyPageSize}
              onChange={(event) => onHistoryPageChange(1, Number(event.target.value))}
              className="ml-1 h-7 cursor-pointer rounded-md border border-[#e1e5eb] bg-white px-1.5 text-[11px] text-[#596273] outline-none focus:border-[#0033ff]"
            >
              {historyPageSizeOptions.map((size) => (
                <option key={size} value={size}>
                  {size} 条
                </option>
              ))}
            </select>
          </div>
        </footer>
      </section>
    );
  };

  const renderTaskDetail = () => {
    if (displayedTask) {
      return (
        <WorkflowTaskExecutionPanel
          key={displayedTask.id}
          task={displayedTask}
          onBack={onExecutionTaskBack}
        />
      );
    }

    if (selectedExecutionTaskId === null) return null;

    if (instanceTasksQuery.isPending) {
      return (
        <div className="flex h-full min-h-0 items-center justify-center px-4 text-[12px] text-[#8b93a1]">
          正在加载节点执行详情...
        </div>
      );
    }

    return (
      <div className="space-y-3 p-4">
        <button
          type="button"
          onClick={onExecutionTaskBack}
          className="inline-flex cursor-pointer items-center gap-1 text-[12px] text-[#687385] hover:text-[#0033ff]"
        >
          <ArrowLeft size={14} />
          返回实例详情
        </button>
        <PanelNotice tone="warning">
          {instanceTasksQuery.isError ? "节点执行记录加载失败，请刷新后重试。" : "没有找到对应的节点执行记录。"}
        </PanelNotice>
        {instanceTasksQuery.isError ? (
          <button
            type="button"
            onClick={() => void instanceTasksQuery.refetch()}
            className="cursor-pointer text-[12px] font-medium text-[#0033ff] hover:underline"
          >
            重试
          </button>
        ) : null}
      </div>
    );
  };

  const renderInstanceOverview = () => {
    const detail = selectedInstanceQuery.data;
    const state = detail?.state || selectedInstance?.state;
    const startTime = detail?.startTime || selectedInstance?.startTime;
    const endTime = detail?.endTime || selectedInstance?.endTime;
    const duration = formatDuration(
      detail?.duration || selectedInstance?.duration,
      startTime,
      endTime,
      isExecutionActiveState(state),
    );

    return (
      <section className="flex h-full min-h-0 flex-col bg-white">
        <header className="flex shrink-0 items-center gap-2 border-b border-[#e8ebf0] px-4 py-2.5">
          <button
            type="button"
            onClick={() => {
              onExecutionTaskBack();
              setSelectedInstanceId(null);
            }}
            aria-label="返回运行历史"
            title="返回运行历史"
            className="flex size-7 shrink-0 cursor-pointer items-center justify-center rounded-md text-[#687385] transition-colors hover:bg-[#f1f3f6] hover:text-[#0033ff]"
          >
            <ArrowLeft size={16} />
          </button>
          <div className="min-w-0 flex-1 text-[13px] font-semibold leading-5 text-[#252a32]">
            运行详情
          </div>
          <StateBadge state={state} />
        </header>

        <div className="shrink-0 border-b border-[#e8ebf0] px-4 py-3">
          <div className="text-[11px] leading-4 text-[#8b93a1]">总耗时</div>
          <div className="mt-0.5 text-[17px] font-semibold leading-6 text-[#252a32]">
            {duration}
          </div>
          <div className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-[11px] leading-4 text-[#737d8b]">
            <span>
              <span className="mr-1 text-[#a0a7b2]">开始</span>
              {formatTime(startTime)}
            </span>
            <span className="text-[#c5cad2]">→</span>
            <span>
              <span className="mr-1 text-[#a0a7b2]">结束</span>
              {formatTime(endTime)}
            </span>
          </div>
        </div>

        {selectedInstanceQuery.isError ? (
          <div className="shrink-0 px-4 pt-3">
            <PanelNotice tone="warning">
              实例详情加载失败，当前展示列表中的实例信息。
              <button
                type="button"
                onClick={() => void selectedInstanceQuery.refetch()}
                className="ml-2 cursor-pointer font-medium text-[#0033ff] hover:underline"
              >
                重试
              </button>
            </PanelNotice>
          </div>
        ) : null}

        <div className="min-h-0 flex-1 overflow-y-auto">
          <div className="flex items-center justify-between border-b border-[#edf0f3] px-4 py-3">
            <span className="text-[13px] font-semibold leading-5 text-[#303846]">节点执行</span>
            <span className="text-[11px] text-[#8b93a1]">{tasks.length} 个节点</span>
          </div>
          {instanceTasksQuery.isPending ? (
            <div className="divide-y divide-[#edf0f3]">
              {[0, 1, 2].map((item) => (
                <div key={item} className="space-y-2 px-4 py-4">
                  <div className="h-3 w-2/5 animate-pulse rounded bg-[#eef1f5]" />
                  <div className="h-3 w-3/5 animate-pulse rounded bg-[#f3f5f7]" />
                </div>
              ))}
            </div>
          ) : instanceTasksQuery.isError ? (
            <div className="p-4">
              <PanelNotice tone="warning">
                节点执行记录加载失败。
                <button
                  type="button"
                  onClick={() => void instanceTasksQuery.refetch()}
                  className="ml-2 cursor-pointer font-medium text-[#0033ff] hover:underline"
                >
                  重试
                </button>
              </PanelNotice>
            </div>
          ) : tasks.length === 0 ? (
            <div className="p-4">
              <EmptyState title="暂无节点执行记录" description="当前实例没有可展示的节点执行信息。" />
            </div>
          ) : (
            <div className="grid gap-2 p-3">
              {tasks.map((task) => (
                <button
                  key={task.id}
                  type="button"
                  onClick={() => onExecutionTaskSelect(task.id)}
                  className="group flex w-full cursor-pointer items-center gap-2.5 rounded-lg border border-[#e5e9f0] bg-white px-3 py-2.5 text-left transition-colors hover:border-[#cbd5e1] hover:bg-[#fbfcfe] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#0033ff]/30"
                >
                  <TaskTypeBadgeIcon taskType={task.taskType} size={22} />
                  <div className="min-w-0 flex-1">
                    <div className="flex min-w-0 items-center justify-between gap-2">
                      <span
                        className="min-w-0 truncate text-[13px] font-medium leading-5 text-[#252a32] group-hover:text-[#0033ff]"
                        title={task.name}
                      >
                        {task.name}
                      </span>
                      <StateBadge state={task.state} />
                    </div>
                    <div className="mt-0.5 flex min-w-0 flex-wrap items-center gap-x-1.5 text-[11px] leading-4 text-[#8b93a1]">
                      <span>{task.taskType}</span>
                      <span className="text-[#c5cad2]">·</span>
                      <span>
                        {formatDuration(
                          task.duration,
                          task.startTime,
                          task.endTime,
                          isExecutionActiveState(task.state),
                        )}
                      </span>
                      {task.retryTimes ? (
                        <>
                          <span className="text-[#c5cad2]">·</span>
                          <span>
                            重试 {task.retryTimes}
                            {task.maxRetryTimes ? " / " + task.maxRetryTimes : ""} 次
                          </span>
                        </>
                      ) : null}
                    </div>
                  </div>
                  <ChevronRight size={15} className="shrink-0 text-[#a0a7b2] transition-colors group-hover:text-[#0033ff]" />
                </button>
              ))}
            </div>
          )}
        </div>
      </section>
    );
  };

  const renderInstanceDetail = () => (
    <div className="relative h-full min-h-0 overflow-hidden bg-white">
      <div
        ref={overviewRef}
        aria-hidden={isTaskDetailVisible}
        className={[
          "absolute inset-0 h-full min-h-0 transition-[transform,opacity] duration-200 ease-out motion-reduce:transition-none",
          isTaskDetailVisible
            ? "pointer-events-none -translate-x-2 opacity-0"
            : "translate-x-0 opacity-100",
        ].join(" ")}
      >
        {renderInstanceOverview()}
      </div>
      <div
        ref={taskDetailRef}
        aria-hidden={!isTaskDetailVisible}
        className={[
          "absolute inset-0 h-full min-h-0 transition-[transform,opacity] duration-200 ease-out motion-reduce:transition-none",
          isTaskDetailVisible
            ? "translate-x-0 opacity-100"
            : "pointer-events-none translate-x-2 opacity-0",
        ].join(" ")}
      >
        {renderTaskDetail()}
      </div>
    </div>
  );

  return selectedInstanceId !== null ? renderInstanceDetail() : renderHistory();
}
