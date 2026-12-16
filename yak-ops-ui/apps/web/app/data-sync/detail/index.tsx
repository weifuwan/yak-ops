import { Button, PageHeader, Spinner } from "@yak-ops/yak-ui";
import { useEffect, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useLocation, useNavigate, useParams } from "react-router-dom";
import { Sparkles } from "lucide-react";
import { useWorkspace } from "@/hooks/use-workspace";
import { ScheduleDialog } from "@/app/schedule/dialog/schedule-dialog";
import {
  getWorkflowSchedule,
  workflowScheduleQueryKey,
} from "@/service/workflow/management";
import {
  getCancelableDataSyncWorkflowInstanceId,
  canManageTaskDefinition,
} from "@/service/data-sync/execution";
import {
  getDataSyncWorkflowInstance, isWorkflowActive, workflowStatusText,
  type DataSyncInstanceAction,
} from "@/service/data-sync";
import { useActiveTaskInstance } from "./use-active-task-instance";
import { ExecutionSidebar } from "./execution-sidebar";
import { TaskSummary } from "./task-summary";
import { ExecutionTabs } from "./execution-tabs";
import { useTaskInformation, useDetailScope } from "./use-task-information";
import { useExecutionHistory } from "./use-execution-history";
import { useExecutionActions } from "./use-execution-actions";
import { dataSyncInstanceStatusMeta } from "../execution/execution-detail";
import { InstanceActionConfirmDialog } from "../components/instance-action-dialog";
import { RunDataSyncTaskDialog } from "../components/run-task-dialog";
import type { WorkflowAlertOptions } from "@/service/workflow/execution";

export function DataSyncTaskDetailPage() {
  const basePath = "/data-sync";
  const { id: taskId } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();
  const { currentWorkspace } = useWorkspace();
  const scope = useDetailScope();
  const { task, taskLoading, dataSources, updatedBy } = useTaskInformation(taskId, scope);
  const realtime = task?.syncType === "REALTIME";
  const supportsScheduling = task?.syncType === "OFFLINE" && !task?.archived;
  const [scheduleOpen, setScheduleOpen] = useState(false);
  const [stopConfirmOpen, setStopConfirmOpen] = useState(false);
  const [runDialogOpen, setRunDialogOpen] = useState(false);
  const [runAlert, setRunAlert] = useState<WorkflowAlertOptions>({ warningType: "NONE" });
  const [pendingInstanceAction, setPendingInstanceAction] = useState<DataSyncInstanceAction>();
  const [scheduleInitialTab, setScheduleInitialTab] = useState<"config" | "history">("config");
  const workflowCode = task?.workflowCode ? Number(task.workflowCode) : undefined;
  const validWorkflowCode = workflowCode && Number.isFinite(workflowCode) ? workflowCode : undefined;
  const workspaceId = currentWorkspace?.id ? String(currentWorkspace.id) : "";
  const scheduleQueryKey = workflowScheduleQueryKey(workspaceId, validWorkflowCode ?? 0);
  const scheduleQuery = useQuery({
    queryKey: scheduleQueryKey,
    queryFn: ({ signal }) => getWorkflowSchedule(validWorkflowCode!, signal),
    enabled: Boolean(scope && workspaceId && validWorkflowCode),
    retry: false,
    refetchInterval: (query) =>
      supportsScheduling && query.state.data?.releaseState === "ONLINE" ? 5000 : false,
  });
  const hasEnabledSchedule = supportsScheduling && scheduleQuery.data?.releaseState === "ONLINE";
  const {
    workflow,
    activeInstance,
    ready: instancesReady,
    refresh: refreshActiveInstances,
  } = useActiveTaskInstance(scope, taskId, task?.workflowCode);
  const activeWorkflow = Boolean(workflow && isWorkflowActive(workflow.state));
  const canStart =
    !task?.archived && !task?.configurationError && !activeWorkflow &&
    canManageTaskDefinition(instancesReady, activeInstance);
  const {
    executionId,
    workflowInstanceId,
    activeTab,
    instances,
    instancesLoading,
    status,
    pageNo,
    total,
    selectedInstance,
    selectedLoading,
    autoRefresh,
    setAutoRefresh,
    refreshing,
    loadInstances,
    refreshExecution,
    selectInstance,
    changeTab,
    changePage,
    changeStatus,
    selectSubmitted,
    selectWorkflowSubmitted,
    refreshAfterCancel,
    listError,
  } = useExecutionHistory(scope, taskId, activeInstance, hasEnabledSchedule, activeWorkflow);
  const workflowDetailQuery = useQuery({
    queryKey: ["data-sync-workflow-detail", scope, workflowInstanceId],
    queryFn: ({ signal }) => getDataSyncWorkflowInstance(Number(workflowInstanceId), signal),
    enabled: Boolean(scope && workflowInstanceId),
    refetchInterval: (result) =>
      result.state.data && isWorkflowActive(result.state.data.state) ? 2000 : false,
  });
  const selectedWorkflow = workflowDetailQuery.data ??
    (workflow && String(workflow.id) === workflowInstanceId ? workflow : undefined);
  const cancelWorkflowInstanceId = getCancelableDataSyncWorkflowInstanceId(workflow, activeInstance);
  const { run, cancel, performInstanceAction, copyTaskId, running, canceling, instanceActionPending, pendingWorkflowInstanceId } = useExecutionActions({
    taskId,
    task,
    canStart,
    activeInstance,
    workflow,
    refreshActiveInstances,
    refreshAfterCancel,
    selectSubmitted,
    selectWorkflowSubmitted,
  });
  useEffect(() => {
    if (workflowInstanceId && activeInstance?.workflowInstanceId === Number(workflowInstanceId)) {
      selectSubmitted(activeInstance.id);
    }
  }, [workflowInstanceId, activeInstance?.workflowInstanceId, activeInstance?.id, selectSubmitted]);

  if (taskLoading || !task) {
    return (
      <div className="flex h-full items-center justify-center bg-white">
        <Spinner size="large" label="加载任务详情" />
      </div>
    );
  }

  return (
    <div className="flex h-full min-h-0 flex-col overflow-hidden bg-white text-[var(--yak-components-panel-text)] md:flex-row">
      <ExecutionSidebar
        realtime={realtime}
        status={status}
        onStatusChange={changeStatus}
        instances={instances}
        instancesLoading={instancesLoading}
        listError={listError}
        selectedId={executionId}
        onSelect={selectInstance}
        total={total}
        pageNo={pageNo}
        onPageChange={changePage}
        onRefresh={() => void loadInstances()}
      />
      <div className="flex min-h-0 min-w-0 flex-1 flex-col">
        <PageHeader
          title={task.name}
          bordered
          className="shrink-0 bg-white px-6 max-md:px-4"
          extra={
            <>
              <Button
                variant="secondary"
                size="sm"
                onClick={() =>
                  navigate("/data-agent/new", {
                    state: {
                      initialPrompt:
                        activeTab === "log"
                          ? "请分析当前同步任务最近的运行日志，定位异常并给出处理建议。"
                          : "请分析当前同步任务的配置和运行状态，指出问题、风险与优化建议。",
                      pageContext: {
                        page: "data-sync.task.detail",
                        objectType: "data-sync-task",
                        objectId: taskId!,
                        objectName: task.name,
                        tab: activeTab === "log"
                          ? "logs"
                          : activeTab === "offset"
                            ? "definition"
                            : "instances",
                      },
                      returnTo: location.pathname + location.search,
                    },
                  })
                }
              >
                <Sparkles aria-hidden="true" size={14} />
                询问 Agent
              </Button>
              {supportsScheduling ? (
                <Button variant="secondary"
                  size="sm"
                  isDisabled={Boolean(task.configurationError)}
                  onClick={() => {
                    setScheduleInitialTab("config");
                    setScheduleOpen(true);
                  }}
                >
                  调度设置
                </Button>
              ) : null}
              {task.archived ? (
                <span className="text-sm text-[var(--yak-components-muted-text)]">已归档 · 仅可查看历史</span>
              ) : task.status === "ONLINE" ? (
                activeWorkflow || activeInstance || pendingWorkflowInstanceId ? (
                  <div className="flex items-center gap-2">
                    <span className="text-sm text-[var(--yak-components-muted-text)]">
                      {pendingWorkflowInstanceId
                        ? "启动中"
                        : activeInstance
                          ? dataSyncInstanceStatusMeta(activeInstance.status, realtime).label
                          : workflow
                            ? workflowStatusText(workflow.state)
                            : "启动中"}
                    </span>
                    {cancelWorkflowInstanceId && activeInstance?.id ? (
                      <Button variant="secondary" size="sm" isPending={canceling} onClick={() => setStopConfirmOpen(true)}>
                        停止
                      </Button>
                    ) : null}
                  </div>
                ) : (
                  <Button variant="secondary"
                    size="sm"
                    isPending={running}
                    isDisabled={!canStart}
                    onClick={() => setRunDialogOpen(true)}
                  >
                    {realtime ? "启动" : "运行"}
                  </Button>
                )
              ) : (
                <Button variant="secondary"
                  size="sm"
                  isDisabled={!canStart}
                  onClick={() => navigate(basePath + "/" + task.id + "/edit")}
                >
                  编辑
                </Button>
              )}
              <Button variant="secondary" size="sm" onClick={() => navigate(basePath)}>
                返回任务列表
              </Button>
            </>
          }
        />

        <div className="min-h-0 flex-1 overflow-y-auto px-6 pb-5 pt-5 max-md:px-4">
          {task.configurationError ? (
            <div className="mb-4 text-sm text-[var(--yak-components-danger-text)]">
              任务配置无法执行：{task.configurationError}
            </div>
          ) : null}
          <div className="space-y-8">
            <TaskSummary
              task={task}
              updatedBy={updatedBy}
              dataSources={dataSources}
              onCopyTaskId={() => void copyTaskId()}
            />
            <ExecutionTabs
              workflow={workflowInstanceId ? selectedWorkflow : undefined}
              pendingWorkflowId={workflowInstanceId ? Number(workflowInstanceId) : undefined}
              realtime={realtime}
              activeTab={activeTab}
              onChangeTab={changeTab}
              selectedInstance={selectedInstance}
              selectedLoading={selectedLoading}
              instanceCount={instances.length}
              autoRefresh={autoRefresh}
              onAutoRefreshChange={setAutoRefresh}
              refreshing={refreshing}
              onRefresh={() => void refreshExecution()}
              activeWorkflowInstanceId={activeWorkflow ? workflow?.id : undefined}
              scheduleTimeZone={scheduleQuery.data?.timezoneId}
              taskOnline={task.status === "ONLINE" && !task.archived && !task.configurationError}
              instanceActionPending={instanceActionPending}
              onRequestInstanceAction={setPendingInstanceAction}
              onViewScheduleHistory={validWorkflowCode ? () => {
                setScheduleInitialTab("history");
                setScheduleOpen(true);
              } : undefined}
            />
          </div>
        </div>
      </div>
      {validWorkflowCode ? (
        <ScheduleDialog
          workflowCode={validWorkflowCode}
          workspaceId={workspaceId}
          published={task.status === "ONLINE" && !task.configurationError}
          editable={supportsScheduling}
          open={scheduleOpen}
          initialTab={scheduleInitialTab}
          onClose={() => setScheduleOpen(false)}
          onChanged={() => void queryClient.invalidateQueries({ queryKey: scheduleQueryKey })}
          onViewInstance={selectWorkflowSubmitted}
        />
      ) : null}
      {runDialogOpen ? (
        <RunDataSyncTaskDialog
          task={task}
          initialAlert={runAlert}
          pending={running}
          onClose={() => {
            if (!running) setRunDialogOpen(false);
          }}
          onRun={async (options) => {
            const started = await run(options);
            if (started) {
              setRunAlert({
                warningType: options.warningType ?? "NONE",
                warningGroupId: options.warningGroupId,
              });
              setRunDialogOpen(false);
            }
          }}
        />
      ) : null}
      <InstanceActionConfirmDialog
        open={Boolean(pendingInstanceAction)}
        syncType={realtime ? "REALTIME" : "OFFLINE"}
        action={pendingInstanceAction}
        taskName={task.name}
        instanceId={selectedInstance?.id}
        pending={instanceActionPending}
        onCancel={() => setPendingInstanceAction(undefined)}
        onConfirm={() => {
          if (!pendingInstanceAction || !selectedInstance) return;
          void performInstanceAction(
            selectedInstance.id,
            selectedInstance.workflowInstanceId,
            pendingInstanceAction,
          ).then((success) => {
            if (success) setPendingInstanceAction(undefined);
          });
        }}
      />
      <InstanceActionConfirmDialog
        open={stopConfirmOpen}
        syncType={realtime ? "REALTIME" : "OFFLINE"}
        action="STOP"
        taskName={task.name}
        instanceId={activeInstance?.id}
        pending={canceling}
        onCancel={() => setStopConfirmOpen(false)}
        onConfirm={(savepoint) => {
          void cancel(savepoint).then((stopped) => {
            if (stopped) setStopConfirmOpen(false);
          });
        }}
      />
    </div>
  );
}
