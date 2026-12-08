import { ArrowLeft, RefreshCw } from "lucide-react";
import { Table, type TableColumns } from "@yak-ops/yak-ui";

import {
  EmptyState,
  PanelButton,
  PanelNotice,
} from "../components/PanelPrimitives";
import { MUTED_CLASS } from "../shared/constants";
import { formatTime, statusClass, statusLabel } from "../shared/utils";
import type { WorkflowInstanceSummary } from "@/service/workflow/management";
import type { WorkflowSidePanelController } from "../hooks/useWorkflowSidePanelController";
import { WorkflowTaskExecutionPanel } from "./WorkflowTaskExecutionPanel";

export function WorkflowRunsPanel({
  mode,
  controller,
  selectedExecutionTaskId,
  onExecutionTaskSelect,
  onExecutionTaskBack,
}: {
  mode: "history" | "ops";
  controller: WorkflowSidePanelController;
  selectedExecutionTaskId: number | null;
  onExecutionTaskSelect: (taskInstanceId: number) => void;
  onExecutionTaskBack: () => void;
}) {
  const {
    selectedInstanceId,
    setSelectedInstanceId,
    selectedInstance,
    selectedInstanceQuery,
    instanceTasksQuery,
    tasks,
    instances,
    instancesQuery,
    activeInstanceCount,
    failedInstanceCount,
    successInstanceCount,
    historyPageNo,
    historyPageSize,
    historyTotal,
    onHistoryPageChange,
  } = controller;

  const renderInstanceList = (items: WorkflowInstanceSummary[]) => (
    <div className="space-y-2">
      {items.map((instance) => (
        <button
          key={instance.id}
          type="button"
          onClick={() => setSelectedInstanceId(instance.id)}
          className="w-full rounded-lg border border-[#e6eaf0] bg-white p-3 text-left transition-colors hover:border-[#cbd5e3] hover:bg-[#fbfcfd]"
        >
          <div className="flex items-center justify-between gap-2">
            <span className="min-w-0 truncate text-xs font-medium text-[#374151]">
              {instance.name || "工作流实例 #" + instance.id}
            </span>
            <span className={"shrink-0 rounded px-2 py-0.5 text-[10px] " + statusClass(instance.state)}>
              {statusLabel(instance.state)}
            </span>
          </div>
          <div className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-[11px] text-[#8a93a1]">
            <span>ID: {instance.id}</span>
            <span>开始：{formatTime(instance.startTime)}</span>
            <span>耗时：{instance.duration || "-"}</span>
          </div>
        </button>
      ))}
    </div>
  );

  const renderInstanceDetail = () => {
    const detail = selectedInstanceQuery.data;
    const selectedTask = tasks.find((task) => task.id === selectedExecutionTaskId);
    const state = detail?.state || selectedInstance?.state;

    if (selectedExecutionTaskId !== null && selectedTask) {
      return (
        <WorkflowTaskExecutionPanel
          key={selectedTask.id}
          task={selectedTask}
          onBack={onExecutionTaskBack}
        />
      );
    }

    if (selectedExecutionTaskId !== null && instanceTasksQuery.isPending) {
      return (
        <div className="flex min-h-0 flex-1 items-center justify-center p-6 text-xs text-[#8b93a1]">
          正在加载节点执行详情...
        </div>
      );
    }

    return (
      <section className="flex min-h-0 flex-1 flex-col">
        <header className="flex shrink-0 items-center gap-2 border-b border-[#e8ebf0] px-3 py-3">
          <button
            type="button"
            onClick={() => {
              onExecutionTaskBack();
              setSelectedInstanceId(null);
            }}
            aria-label="返回运行历史"
            title="返回运行历史"
            className="flex size-7 shrink-0 items-center justify-center rounded-md text-[#7b8492] transition-colors hover:bg-[#f1f3f6] hover:text-[#303846]"
          >
            <ArrowLeft size={15} />
          </button>
          <div className="min-w-0 flex-1">
            <div className="truncate text-xs font-semibold text-[#303846]">
              {detail?.name || selectedInstance?.name || "工作流实例"}
            </div>
            <div className="mt-1 text-[10px] text-[#8b93a1]">
              实例 #{selectedInstanceId}
              {detail?.workflowDefinitionVersion
                ? " · V" + detail.workflowDefinitionVersion
                : ""}
              {detail?.commandType ? " · " + detail.commandType : ""}
            </div>
          </div>
          <span className={"shrink-0 rounded px-2 py-0.5 text-[10px] " + statusClass(state)}>
            {statusLabel(state)}
          </span>
        </header>

        <div className="shrink-0 border-b border-[#e8ebf0] px-4 py-3">
          {selectedInstanceQuery.isPending ? (
            <div className={MUTED_CLASS}>正在加载实例详情...</div>
          ) : selectedInstanceQuery.isError ? (
            <PanelNotice tone="warning">实例详情加载失败，请刷新重试。</PanelNotice>
          ) : (
            <div className="grid grid-cols-2 gap-x-4 gap-y-3">
              <div>
                <div className={MUTED_CLASS}>运行耗时</div>
                <div className="mt-1 text-xs font-medium text-[#3d4654]">
                  {detail?.duration || selectedInstance?.duration || "-"}
                </div>
              </div>
              <div>
                <div className={MUTED_CLASS}>执行人</div>
                <div className="mt-1 truncate text-xs text-[#3d4654]">
                  {detail?.executorName || "-"}
                </div>
              </div>
              <div>
                <div className={MUTED_CLASS}>开始时间</div>
                <div className="mt-1 text-xs text-[#4c5666]">
                  {formatTime(detail?.startTime || selectedInstance?.startTime)}
                </div>
              </div>
              <div>
                <div className={MUTED_CLASS}>结束时间</div>
                <div className="mt-1 text-xs text-[#4c5666]">
                  {formatTime(detail?.endTime)}
                </div>
              </div>
            </div>
          )}
        </div>

        <div className="min-h-0 flex-1 overflow-y-auto">
          <div className="flex items-center justify-between border-b border-[#edf0f3] px-4 py-3">
            <span className="text-xs font-semibold text-[#3b4554]">节点执行</span>
            <span className={MUTED_CLASS}>{tasks.length} 个节点</span>
          </div>
          {instanceTasksQuery.isPending ? (
            <div className="p-4 text-xs text-[#8b93a1]">正在加载节点...</div>
          ) : instanceTasksQuery.isError ? (
            <div className="flex items-center justify-between gap-2 p-4 text-xs text-[#b34d47]">
              <span>节点执行记录加载失败</span>
              <button
                type="button"
                onClick={() => void instanceTasksQuery.refetch()}
                className="text-[#315efb] hover:underline"
              >
                重试
              </button>
            </div>
          ) : tasks.length === 0 ? (
            <div className="p-4">
              <EmptyState title="暂无节点执行记录" />
            </div>
          ) : (
            <div className="divide-y divide-[#edf0f3]">
              {tasks.map((task) => (
                <button
                  key={task.id}
                  type="button"
                  onClick={() => onExecutionTaskSelect(task.id)}
                  className="flex w-full items-center gap-3 px-4 py-3 text-left transition-colors hover:bg-[#f7f9fc]"
                >
                  <div className="min-w-0 flex-1">
                    <div className="truncate text-xs font-medium text-[#3d4654]">
                      {task.name}
                    </div>
                    <div className="mt-1 text-[10px] text-[#8b93a1]">
                      {task.taskType} · #{task.id}
                      {task.duration ? " · " + task.duration : ""}
                    </div>
                  </div>
                  <span className={"shrink-0 rounded px-2 py-0.5 text-[10px] " + statusClass(task.state)}>
                    {statusLabel(task.state)}
                  </span>
                </button>
              ))}
            </div>
          )}
        </div>
      </section>
    );
  };

  const historyColumns: TableColumns<WorkflowInstanceSummary> = [
    {
      key: "instance",
      title: "实例",
      minWidth: 132,
      render: (_value, instance) => (
        <div className="min-w-0">
          <div className="truncate text-xs font-medium text-[#374151]">
            {instance.name || "工作流实例 #" + instance.id}
          </div>
          <div className="mt-0.5 text-[10px] text-[#8a93a1]">ID: {instance.id}</div>
        </div>
      ),
    },
    {
      key: "state",
      title: "状态",
      width: 72,
      align: "center",
      render: (_value, instance) => (
        <span className={"inline-flex rounded px-1.5 py-0.5 text-[10px] " + statusClass(instance.state)}>
          {statusLabel(instance.state)}
        </span>
      ),
    },
    {
      key: "execution",
      title: "开始时间 / 耗时",
      minWidth: 150,
      render: (_value, instance) => (
        <div className="min-w-0">
          <div className="truncate text-[11px] text-[#4c5666]">
            {formatTime(instance.startTime)}
          </div>
          <div className="mt-0.5 text-[10px] text-[#8a93a1]">
            {instance.duration || "-"}
          </div>
        </div>
      ),
    },
  ];

  const renderHistory = () => (
    <div className="space-y-3 p-4">
      <Table<WorkflowInstanceSummary>
        className="w-full"
        columns={historyColumns}
        dataSource={instances}
        rowKey="id"
        loading={instancesQuery.isFetching}
        size="small"
        rowHeight={56}
        scroll={{ x: 354 }}
        pagination={
          historyTotal > 0
            ? {
                current: historyPageNo,
                pageSize: historyPageSize,
                total: historyTotal,
                pageSizeOptions: [10, 20, 50, 100],
                pageSizeLabel: "每页显示：",
                showSizeChanger: true,
                disabled: instancesQuery.isFetching,
                onChange: onHistoryPageChange,
              }
            : false
        }
        emptyText={
          instancesQuery.isError
            ? "运行记录加载失败"
            : "工作流执行后，实例记录会显示在这里。"
        }
        onRow={(instance) => ({
          onClick: () => setSelectedInstanceId(instance.id),
          onKeyDown: (event) => {
            if (event.key === "Enter" || event.key === " ") {
              event.preventDefault();
              setSelectedInstanceId(instance.id);
            }
          },
          tabIndex: 0,
          title: "查看运行详情",
          className: "cursor-pointer focus-visible:outline focus-visible:outline-1 focus-visible:outline-[#8ba9ff]",
        })}
      />
      {instancesQuery.isError ? (
        <div className="flex justify-end pt-2">
          <PanelButton variant="secondary" onClick={() => void instancesQuery.refetch()}>
            <RefreshCw size={13} />
            重试
          </PanelButton>
        </div>
      ) : null}
    </div>
  );

  const renderOperations = () => {
    const attentionInstances = instances.filter((item) =>
      item.state === "FAILURE" ||
      ["SUBMITTED_SUCCESS", "RUNNING_EXECUTION", "READY_PAUSE", "READY_STOP", "SERIAL_WAIT"].includes(
        item.state,
      ),
    );

    return (
      <div className="space-y-3 p-4">
        <div className="flex items-center justify-between gap-2">
          <div>
            <div className="text-xs font-semibold text-[#303846]">运行运维概览</div>
            <div className={MUTED_CLASS}>统计范围：最近 20 条工作流实例</div>
          </div>
          <button
            type="button"
            onClick={() => void instancesQuery.refetch()}
            className="inline-flex items-center gap-1 text-[11px] text-[#6d7787] hover:text-[#315efb]"
          >
            <RefreshCw size={12} />
            刷新
          </button>
        </div>
        {instancesQuery.isPending ? (
          <div className={MUTED_CLASS}>正在加载实例...</div>
        ) : instancesQuery.isError ? (
          <PanelNotice tone="warning">实例信息加载失败，请重试。</PanelNotice>
        ) : (
          <>
            <div className="grid grid-cols-3 gap-2">
              <div className="rounded-lg border border-[#e4e9f0] bg-white p-2.5">
                <div className={MUTED_CLASS}>进行中</div>
                <div className="mt-1 text-xl font-semibold tabular-nums text-[#3568c8]">
                  {activeInstanceCount}
                </div>
              </div>
              <div className="rounded-lg border border-[#e4e9f0] bg-white p-2.5">
                <div className={MUTED_CLASS}>失败</div>
                <div className="mt-1 text-xl font-semibold tabular-nums text-[#cf4a43]">
                  {failedInstanceCount}
                </div>
              </div>
              <div className="rounded-lg border border-[#e4e9f0] bg-white p-2.5">
                <div className={MUTED_CLASS}>成功</div>
                <div className="mt-1 text-xl font-semibold tabular-nums text-[#25834b]">
                  {successInstanceCount}
                </div>
              </div>
            </div>
            <div className="text-xs font-semibold text-[#455064]">需要关注的实例</div>
            {attentionInstances.length > 0 ? (
              renderInstanceList(attentionInstances)
            ) : (
              <EmptyState title="暂无异常或运行中的实例" />
            )}
          </>
        )}
      </div>
    );
  };

  return selectedInstanceId !== null
    ? renderInstanceDetail()
    : mode === "history"
      ? renderHistory()
      : renderOperations();
}
