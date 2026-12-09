import { Button, Spinner, Switch, Tabs, TabsList, TabsPanel, TabsTab } from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import {
  workflowStatusText,
  type DataSyncInstanceAction,
  type DataSyncInstanceRecord,
  type DataSyncWorkflowInstance,
  type WorkflowExecutionStatus,
} from "@/service/data-sync";
import { dataSyncInstanceActionLabel } from "../components/instance-action-dialog";
import {
  DataSyncExecutionDetailContent,
  DataSyncExecutionDetailSkeleton,
  isActiveDataSyncInstance,
} from "../execution/execution-detail";
import { TaskInstanceLogPanel } from "./log/task-instance-log-panel";
import { OffsetTrendChart } from "../execution/offset-trend-chart";

interface Props {
  workflow?: DataSyncWorkflowInstance;
  pendingWorkflowId?: number;
  realtime: boolean;
  activeTab: string;
  onChangeTab: (value: string) => void;
  selectedInstance?: DataSyncInstanceRecord;
  selectedLoading: boolean;
  instanceCount: number;
  autoRefresh: boolean;
  onAutoRefreshChange: (value: boolean) => void;
  refreshing: boolean;
  onRefresh: () => void;
  onViewScheduleHistory?: () => void;
  activeWorkflowInstanceId?: number;
  scheduleTimeZone?: string;
  taskOnline: boolean;
  instanceActionPending: boolean;
  onRequestInstanceAction: (action: DataSyncInstanceAction) => void;
}
export function ExecutionTabs({
  workflow,
  pendingWorkflowId,
  realtime,
  activeTab,
  onChangeTab,
  selectedInstance,
  selectedLoading,
  instanceCount,
  autoRefresh,
  onAutoRefreshChange,
  refreshing,
  onRefresh,
  onViewScheduleHistory,
  activeWorkflowInstanceId,
  scheduleTimeZone,
  taskOnline,
  instanceActionPending,
  onRequestInstanceAction,
}: Props) {
  const changeTab = onChangeTab;
  const setAutoRefresh = onAutoRefreshChange;
  const refreshExecution = onRefresh;
  const instances = { length: instanceCount };
  const workflowHistory = (() => {
    if (!workflow?.stateHistory) return [];
    try {
      return JSON.parse(workflow.stateHistory) as Array<{
        time: string;
        state: WorkflowExecutionStatus;
      }>;
    } catch {
      return [];
    }
  })();
  const viewingAnotherActiveWorkflow = Boolean(
    activeWorkflowInstanceId &&
    selectedInstance &&
    selectedInstance.workflowInstanceId !== activeWorkflowInstanceId,
  );
  const selectedActions = taskOnline && !viewingAnotherActiveWorkflow
    ? (selectedInstance?.availableActions ?? []).filter((action) => action !== "STOP")
    : [];
  const controls = (
    <div className="flex flex-wrap items-center gap-3">
      {selectedActions.map((action) => (
        <Button
          key={action}
          variant="secondary"
          size="sm"
          isPending={instanceActionPending}
          isDisabled={instanceActionPending}
          onClick={() => onRequestInstanceAction(action)}
        >
          {dataSyncInstanceActionLabel(realtime ? "REALTIME" : "OFFLINE", action)}
        </Button>
      ))}
      {viewingAnotherActiveWorkflow && selectedInstance?.availableActions?.some((action) => action !== "STOP") ? (
        <span className="text-xs text-[var(--yak-components-muted-text)]">
          当前任务已有其他运行实例，历史实例暂不可操作
        </span>
      ) : null}
      <label className="flex items-center gap-2 text-xs text-[var(--yak-components-collapse-section-icon)]">
        自动刷新
        <Switch size="small" checked={autoRefresh} onCheckedChange={setAutoRefresh} />
      </label>
      <Button
        variant="secondary"
        size="sm"
        className="sync-execution-icon-button h-7 w-7"
        aria-label="刷新执行状态"
        title="刷新"
        isPending={refreshing}
        onClick={() => void refreshExecution()}
      >
        <RefreshCw size={14} />
      </Button>
    </div>
  );
  return (
    <Tabs value={!realtime && activeTab === "offset" ? "status" : activeTab} onValueChange={changeTab}>
      <TabsList>
        <TabsTab value="status">执行状态</TabsTab>
        {realtime ? <TabsTab value="offset">偏移量</TabsTab> : null}
        <TabsTab value="log">运行日志</TabsTab>
      </TabsList>

      <TabsPanel value="status" className="pt-4">
        {selectedInstance ? (
          <>
            {viewingAnotherActiveWorkflow ? (
              <div className="mb-3 rounded-md bg-[#f7f8fa] px-3 py-2 text-xs text-[var(--yak-components-muted-text)]">
                当前展示的是历史执行记录；任务已有其他实例运行，历史实例暂不可操作。
              </div>
            ) : null}
            <DataSyncExecutionDetailContent
              record={selectedInstance}
              scheduleTimeZone={scheduleTimeZone}
              onViewScheduleHistory={onViewScheduleHistory}
              controls={controls}
            />
          </>
        ) : pendingWorkflowId ? (
          <div className="rounded-lg border border-[var(--yak-components-panel-border)] p-5">
            <div className="text-sm font-medium">
              工作流 #{pendingWorkflowId} · {workflow ? workflowStatusText(workflow.state) : "启动中"}
            </div>
            <div className="mt-2 text-xs text-[var(--yak-components-muted-text)]">
              {workflow?.state === "SERIAL_WAIT"
                ? "等待串行调度，尚未创建任务执行实例"
                : "尚未创建任务执行实例"}
            </div>
            {workflowHistory.length > 0 ? (
              <div className="mt-4 space-y-2 border-t border-[var(--yak-components-panel-border)] pt-3">
                {workflowHistory.map((event, index) => (
                  <div key={index} className="flex justify-between gap-3 text-xs">
                    <span>{workflowStatusText(event.state)}</span>
                    <span className="text-[var(--yak-components-muted-text)]">{event.time}</span>
                  </div>
                ))}
              </div>
            ) : null}
          </div>
        ) : selectedLoading ? (
          <DataSyncExecutionDetailSkeleton controls={controls} />
        ) : (
          <div className="py-12 text-center text-sm text-[var(--yak-components-muted-text)]">
            {instances.length === 0 ? "暂无执行记录" : "选择左侧执行记录"}
          </div>
        )}
      </TabsPanel>

      {realtime ? (
        <TabsPanel value="offset" className="pt-4">
          {selectedInstance ? (
            <OffsetTrendChart
              points={selectedInstance.metricsReport?.offsetPoints ?? []}
              controls={controls}
            />
          ) : selectedLoading ? (
            <div className="flex min-h-40 items-center justify-center">
              <Spinner size="medium" label="加载偏移量数据" />
            </div>
          ) : (
            <div className="py-12 text-center text-sm text-[var(--yak-components-muted-text)]">
              {pendingWorkflowId
                ? "任务尚未派发到 Worker，暂无偏移量数据"
                : "选择左侧执行记录"}
            </div>
          )}
        </TabsPanel>
      ) : null}

      <TabsPanel value="log" className="pt-4">
        {selectedInstance && activeTab === "log" ? (
          <TaskInstanceLogPanel
            key={selectedInstance.id}
            instanceId={selectedInstance.id}
            active={isActiveDataSyncInstance(selectedInstance)}
            embedded
          />
        ) : selectedLoading ? (
          <div className="flex min-h-40 items-center justify-center">
            <Spinner size="medium" label="加载实例详情" />
          </div>
        ) : !selectedInstance ? (
          <div className="py-12 text-center text-sm text-[var(--yak-components-muted-text)]">
            {pendingWorkflowId
              ? "任务尚未派发到 Worker，暂无运行日志"
              : "选择左侧执行记录"}
          </div>
        ) : null}
      </TabsPanel>
    </Tabs>
  );
}
