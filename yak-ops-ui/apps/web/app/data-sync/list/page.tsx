import { useEffect, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";

import { Button, Modal, PageHeader, toast } from "@yak-ops/yak-ui";
import { openDataAgentAssistant } from "@/app/data-agent/components/FloatingDataAgentAssistant";
import { CreateSyncTaskDialog } from "../create/dialog";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { canManageTaskDefinition } from "@/service/data-sync/execution";
import { isWorkflowActive } from "@/service/data-sync";
import type { DataSyncInstanceAction, DataSyncTaskRecord } from "@/service/data-sync";
import { InstanceActionConfirmDialog } from "../components/instance-action-dialog";
import { TaskFilters } from "./task-filters";
import { DataSyncAlertConfigDialog } from "./alert-config-dialog";
import { RunDataSyncTaskDialog } from "../components/run-task-dialog";
import { TaskTable } from "./task-table";
import { useTaskListFilters } from "./use-list-filters";
import {
  useTaskPage,
  useListDataSources,
  useListUpdateUsers,
  useListInstances,
} from "./use-list-queries";
import { useTaskListActions, type TaskCommand } from "./use-task-actions";
import type { WorkflowAlertOptions } from "@/service/workflow/execution";

export function DataSyncPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? currentUser.id + ":" + currentWorkspace.id : "";
  const filters = useTaskListFilters();
  const page = useTaskPage(scope, filters);
  const sources = useListDataSources(scope);
  const users = useListUpdateUsers(scope, page.validRecords);
  const instances = useListInstances(scope, page.validRecords, page.safeToAct);
  const commands = useTaskListActions(scope);

  const [createOpen, setCreateOpen] = useState(
    new URLSearchParams(location.search).get("create") === "1",
  );
  const [pendingDelete, setPendingDelete] = useState<DataSyncTaskRecord>();
  const [selectedTaskIds, setSelectedTaskIds] = useState<string[]>([]);
  const [pendingBatchDelete, setPendingBatchDelete] = useState(false);
  const [pendingRun, setPendingRun] = useState<DataSyncTaskRecord>();
  const [pendingAlertConfig, setPendingAlertConfig] = useState<DataSyncTaskRecord>();
  const [pendingInstanceAction, setPendingInstanceAction] = useState<
    Extract<TaskCommand, { kind: "instance-action" }>
  >();
  const [alertDefaultsByTask, setAlertDefaultsByTask] = useState<Record<string, WorkflowAlertOptions>>({});

  useEffect(() => {
    setPendingAlertConfig(undefined);
    setPendingRun(undefined);
    setSelectedTaskIds([]);
    setPendingBatchDelete(false);
    setPendingInstanceAction(undefined);
    setAlertDefaultsByTask({});
  }, [scope]);

  useEffect(() => {
    setSelectedTaskIds([]);
    setPendingBatchDelete(false);
  }, [scope, filters.pageNo, filters.keyword, filters.status, filters.scope, filters.syncType]);

  const isWorkflowActiveForTask = (taskId: string) => {
    const workflow = instances.workflowsByTask.get(taskId);
    const submittedId = commands.submittedByTask[taskId];
    return Boolean(
      (submittedId && (!workflow || workflow.id < submittedId)) ||
        (workflow && isWorkflowActive(workflow.state)),
    );
  };

  const isStateReadyForTask = (taskId: string) =>
    instances.stateReadyByTask.get(taskId) === true;

  const canRun = (task: DataSyncTaskRecord) =>
    page.safeToAct &&
    isStateReadyForTask(task.id) &&
    task.status === "ONLINE" &&
    !isWorkflowActiveForTask(task.id) &&
    !instances.activeByTask.has(task.id);

  const canManage = (task: DataSyncTaskRecord) =>
    page.safeToAct &&
    task.status === "OFFLINE" &&
    !isWorkflowActiveForTask(task.id) &&
    canManageTaskDefinition(
      isStateReadyForTask(task.id),
      instances.activeByTask.get(task.id),
    );

  const selectableTaskIdsKey = page.validRecords
    .filter((task) => task.status === "OFFLINE" && canManage(task))
    .map((task) => task.id)
    .sort()
    .join(",");

  useEffect(() => {
    const selectableIds = new Set(selectableTaskIdsKey ? selectableTaskIdsKey.split(",") : []);
    setSelectedTaskIds((current) => {
      const next = current.filter((id) => selectableIds.has(id));
      return next.length === current.length ? current : next;
    });
  }, [selectableTaskIdsKey]);

  const command = (value: TaskCommand) => {
    if (!scope || commands.pending || !page.safeToAct || !isStateReadyForTask(value.task.id)) return;
    if (value.kind === "instance-action") {
      const latest = instances.latestByTask.get(value.task.id);
      if (
        !latest ||
        latest.id !== value.instanceId ||
        !latest.availableActions?.includes(value.action) ||
        (value.action !== "STOP" && value.task.status !== "ONLINE")
      ) {
        return;
      }
      setPendingInstanceAction(value);
      return;
    } else if (value.kind === "unpublish") {
      const active = instances.activeByTask.get(value.task.id);
      if (isWorkflowActiveForTask(value.task.id) || active) return;
    } else if (value.kind === "run") {
      if (!canRun(value.task)) return;
    } else if (!canManage(value.task)) {
      return;
    }

    if (value.kind === "run" && !value.options) {
      setPendingRun(value.task);
      return;
    }

    commands.execute(value, {
      onSuccess: () => {
        if (value.kind === "delete") setPendingDelete(undefined);
        if (value.kind === "run") setPendingRun(undefined);
      },
    });
  };

  const confirmInstanceAction = (savepoint: boolean) => {
    if (!pendingInstanceAction || commands.pending) return;
    const latest = instances.latestByTask.get(pendingInstanceAction.task.id);
    if (
      !latest ||
      latest.id !== pendingInstanceAction.instanceId ||
      !latest.availableActions?.includes(pendingInstanceAction.action) ||
      (pendingInstanceAction.action !== "STOP" && pendingInstanceAction.task.status !== "ONLINE")
    ) {
      setPendingInstanceAction(undefined);
      instances.refresh();
      return;
    }
    commands.execute({
      ...pendingInstanceAction,
      savepoint: pendingInstanceAction.action === "STOP"
        && pendingInstanceAction.task.syncType === "REALTIME"
        ? savepoint
        : undefined,
    }, {
      onSuccess: () => setPendingInstanceAction(undefined),
    });
  };

  const confirmBatchDelete = () => {
    if (!selectedTaskIds.length || commands.pending || !page.safeToAct) return;
    const selectedTasks = page.validRecords.filter((task) => selectedTaskIds.includes(task.id));
    const deletableTasks = selectedTasks.filter(
      (task) => task.status === "OFFLINE" && canManage(task),
    );
    if (deletableTasks.length !== selectedTaskIds.length) {
      setSelectedTaskIds(deletableTasks.map((task) => task.id));
      setPendingBatchDelete(false);
      instances.refresh();
      toast.error("部分任务状态已变化，请重新选择后删除");
      return;
    }
    commands.batchDelete(selectedTaskIds, {
      onSuccess: () => {
        setPendingBatchDelete(false);
        setSelectedTaskIds([]);
      },
    });
  };

  return (
    <>
      <div className="flex min-h-full flex-col bg-[var(--yak-color-hover)] text-[var(--yak-components-panel-text)]">
        <PageHeader
          title="数据同步"
          bordered
          className="bg-white px-6 max-md:px-4"
          extra={
            <Button
              size="sm"
              variant="secondary"
              onClick={() => openDataAgentAssistant({
                prompt: "请概览当前工作空间的数据同步任务，分析任务分布、运行状态和需要关注的异常。",
                objectName: "全部同步任务",
                pageContext: {
                  page: "data-sync.task.list",
                  objectType: "data-sync-task",
                  objectName: "全部同步任务",
                  tab: "list",
                },
              })}
            >
              AI 分析
            </Button>
          }
        />
        <div className="flex min-h-0 min-w-0 flex-1 px-6 pb-4 pt-5 max-md:px-4">
          <div className="flex min-h-0 min-w-0 flex-1 flex-col bg-white p-4">
            <TaskFilters
              filters={filters}
              keyword={filters.keywordInput}
              onKeywordChange={filters.setKeywordInput}
              onFilterChange={filters.update}
              onCreate={() => setCreateOpen(true)}
              onRefresh={() => {
                setSelectedTaskIds([]);
                instances.refresh();
              }}
              refreshing={instances.refreshing}
              refreshDisabled={!page.safeToAct || page.validRecords.length === 0}
              selectedCount={selectedTaskIds.length}
              batchDeletePending={commands.batchDeletePending}
              batchDeleteDisabled={commands.pending}
              onBatchDelete={() => setPendingBatchDelete(true)}
            />
            {page.error ? (
              <div className="mt-3 flex items-center gap-2 text-sm text-[var(--yak-components-danger-text)]">
                任务列表加载失败
                <Button variant="secondary" size="sm" onClick={page.retry}>
                  重试
                </Button>
              </div>
            ) : null}
            {instances.error ? (
              <div className="mt-3 flex items-center gap-2 text-sm text-[var(--yak-components-danger-text)]">
                执行状态获取失败，当前页任务操作暂不可用
                <Button variant="secondary" size="sm" onClick={instances.refresh}>
                  重试
                </Button>
              </div>
            ) : null}
            {page.invalidCount > 0 ? (
              <div className="mt-3 text-sm text-[var(--yak-components-danger-text)]">
                {page.invalidCount} 个任务配置无法解析，请查看对应行
              </div>
            ) : null}
            <div className="mt-4 min-h-0 min-w-0 flex-1">
              <TaskTable
                records={page.records}
                pageNo={filters.pageNo}
                total={page.total}
                loading={page.loading}
                failed={page.error}
                selectedTaskIds={selectedTaskIds}
                selectionDisabled={commands.pending || !page.safeToAct}
                onSelectionChange={setSelectedTaskIds}
                data={{
                  dataSourceMap: sources.dataSourceMap,
                  dataSourcesLoading: sources.loading,
                  updateUserMap: users.users,
                  updateUsersLoading: users.loading,
                  latestByTask: instances.latestByTask,
                  activeByTask: instances.activeByTask,
                  workflowsByTask: instances.workflowsByTask,
                  submittedByTask: commands.submittedByTask,
                  stateReadyByTask: instances.stateReadyByTask,
                  stateLoadingByTask: instances.stateLoadingByTask,
                  stateErrorByTask: instances.stateErrorByTask,
                  actionKey: commands.actionKey,
                }}
                actions={{
                  command,
                  alert: (task) => setPendingAlertConfig(task),
                  delete: (task) => {
                    if (canManage(task)) setPendingDelete(task);
                  },
                  page: (pageNo) => filters.update({ pageNo }),
                }}
              />
            </div>
          </div>
        </div>
      </div>

      {pendingAlertConfig ? (
        <DataSyncAlertConfigDialog
          key={pendingAlertConfig.id}
          task={pendingAlertConfig}
          value={alertDefaultsByTask[pendingAlertConfig.id] ?? { warningType: "NONE" }}
          onClose={() => setPendingAlertConfig(undefined)}
          onSave={(value) => {
            setAlertDefaultsByTask((current) => ({
              ...current,
              [pendingAlertConfig.id]: value,
            }));
            setPendingAlertConfig(undefined);
            toast.success("告警配置已应用到当前会话的手动运行");
          }}
        />
      ) : null}

      {pendingRun ? (
        <RunDataSyncTaskDialog
          key={pendingRun.id}
          task={pendingRun}
          initialAlert={alertDefaultsByTask[pendingRun.id] ?? { warningType: "NONE" }}
          pending={commands.actionKey === pendingRun.id + ":run"}
          onClose={() => {
            if (!commands.pending) setPendingRun(undefined);
          }}
          onRun={(options) => {
            if (canRun(pendingRun)) {
              setAlertDefaultsByTask((current) => ({
                ...current,
                [pendingRun.id]: {
                  warningType: options.warningType ?? "NONE",
                  warningGroupId: options.warningGroupId,
                },
              }));
              command({ kind: "run", task: pendingRun, options });
            }
          }}
        />
      ) : null}

      {createOpen ? (
        <CreateSyncTaskDialog
          onClose={() => {
            setCreateOpen(false);
            const query = new URLSearchParams(location.search);
            if (query.has("create")) {
              query.delete("create");
              navigate({ pathname: "/data-sync", search: query.toString() }, { replace: true });
            }
          }}
        />
      ) : null}

      <InstanceActionConfirmDialog
        open={Boolean(pendingInstanceAction)}
        syncType={pendingInstanceAction?.task.syncType ?? "OFFLINE"}
        action={pendingInstanceAction?.action as DataSyncInstanceAction | undefined}
        taskName={pendingInstanceAction?.task.name}
        instanceId={pendingInstanceAction?.instanceId}
        pending={commands.pending}
        onCancel={() => setPendingInstanceAction(undefined)}
        onConfirm={confirmInstanceAction}
      />

      <Modal
        open={pendingBatchDelete}
        centered
        width={440}
        title="批量删除同步任务"
        onClose={() => {
          if (!commands.pending) setPendingBatchDelete(false);
        }}
        footer={
          <>
            <Button
              variant="secondary"
              size="sm"
              isDisabled={commands.pending}
              onClick={() => setPendingBatchDelete(false)}
            >
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              isPending={commands.batchDeletePending}
              isDisabled={commands.pending || !selectedTaskIds.length || !page.safeToAct}
              onClick={confirmBatchDelete}
            >
              确认删除
            </Button>
          </>
        }
      >
        <div className="space-y-2 text-sm leading-6 text-[var(--yak-components-collapse-section-icon)]">
          <p>
            确定删除选中的{" "}
            <span className="font-medium text-[var(--yak-components-panel-text)]">
              {selectedTaskIds.length}
            </span>{" "}
            个同步任务吗？
          </p>
          <div className="rounded-md bg-[#f7f8fa] px-3 py-2 text-xs text-[var(--yak-components-muted-text)]">
            仅允许删除已下线且没有运行中实例的任务。执行实例、工作流实例、指标报告、Offset 和恢复点记录将一并删除，执行日志文件会尝试清理；该操作不可恢复。
          </div>
        </div>
      </Modal>

      <Modal
        open={Boolean(pendingDelete)}
        centered
        width={420}
        title="删除同步任务"
        onClose={() => {
          if (!commands.pending) setPendingDelete(undefined);
        }}
        footer={
          <>
            <Button
              variant="secondary"
              size="sm"
              isDisabled={commands.pending}
              onClick={() => setPendingDelete(undefined)}
            >
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              isPending={commands.actionKey === (pendingDelete?.id || "") + ":delete"}
              onClick={() => {
                if (pendingDelete && canManage(pendingDelete)) {
                  command({ kind: "delete", task: pendingDelete });
                }
              }}
            >
              删除
            </Button>
          </>
        }
      >
        <div className="text-sm leading-6 text-[var(--yak-components-collapse-section-icon)]">
          确定删除任务“{pendingDelete?.name}”吗？关联的执行实例、指标报告、Offset 和恢复点记录也将一并删除，执行日志文件会尝试清理；该操作不可恢复。
        </div>
      </Modal>
    </>
  );
}

export default DataSyncPage;
