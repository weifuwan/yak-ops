import { DeleteTaskDialog } from "./dialogs/delete-task-dialog";
import { useEffect, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";

import { Button, PageHeader, toast } from "@yak-ops/yak-ui";
import { CreateSyncTaskDialog } from "../create/dialog";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { runtimeActions, taskPolicy } from "./task-policy";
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

export function DataSyncListPage() {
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
  const [pendingInstanceAction, setPendingInstanceAction] =
    useState<Extract<TaskCommand, { kind: "instance-action" }>>();
  const [alertDefaultsByTask, setAlertDefaultsByTask] = useState<
    Record<string, WorkflowAlertOptions>
  >({});

  useEffect(() => {
    setPendingDelete(undefined);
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

  const policy = (task: DataSyncTaskRecord) =>
    taskPolicy(
      task,
      page.safeToAct && instances.stateReadyByTask.get(task.id) === true,
      instances.activeByTask.has(task.id),
      instances.workflowsByTask.get(task.id),
      commands.submittedByTask[task.id],
    );
  const canManage = (task: DataSyncTaskRecord) => policy(task).canManage;

  const selectableTaskIdsKey = page.validRecords
    .filter((task) => canManage(task))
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

  const instanceActionAllowed = (value: Extract<TaskCommand, { kind: "instance-action" }>) => {
    const task = page.validRecords.find((row) => row.id === value.task.id);
    const latest = instances.latestByTask.get(value.task.id);
    return Boolean(
      task &&
      task.revision === value.task.revision &&
      policy(task).ready &&
      latest?.id === value.instanceId &&
      runtimeActions(task, latest).includes(value.action),
    );
  };

  const command = (value: TaskCommand) => {
    const current = page.validRecords.find((row) => row.id === value.task.id);
    if (!current || current.revision !== value.task.revision) {
      toast.error("任务已变化，请刷新后重试");
      return;
    }
    value = { ...value, task: current };
    if (!scope || commands.pending || !policy(value.task).ready) return;
    if (value.kind === "instance-action") {
      if (!instanceActionAllowed(value)) return;
      setPendingInstanceAction(value);
      return;
    } else if (value.kind === "unpublish") {
      if (!policy(value.task).canUnpublish) return;
    } else if (value.kind === "run") {
      if (!policy(value.task).canRun) return;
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
    if (!instanceActionAllowed(pendingInstanceAction)) {
      setPendingInstanceAction(undefined);
      instances.refresh();
      return;
    }
    commands.execute(
      {
        ...pendingInstanceAction,
        savepoint:
          pendingInstanceAction.action === "STOP" &&
          pendingInstanceAction.task.syncType === "REALTIME"
            ? savepoint
            : undefined,
      },
      {
        onSuccess: () => setPendingInstanceAction(undefined),
      },
    );
  };

  const confirmBatchDelete = () => {
    if (!selectedTaskIds.length || commands.pending || !page.safeToAct) return;
    const selectedTasks = page.validRecords.filter((task) => selectedTaskIds.includes(task.id));
    const deletableTasks = selectedTasks.filter((task) => canManage(task));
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
        <PageHeader title="数据同步" bordered className="bg-white px-6 max-md:px-4" />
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
                  policy,
                  workflowsByTask: instances.workflowsByTask,
                  submittedByTask: commands.submittedByTask,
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
            if (policy(pendingRun).canRun) {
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

      {createOpen && scope ? (
        <CreateSyncTaskDialog
          key={scope}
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

      {pendingBatchDelete && (
        <DeleteTaskDialog
          selection={{ kind: "batch", count: selectedTaskIds.length }}
          pending={commands.batchDeletePending}
          disabled={commands.pending || !selectedTaskIds.length || !page.safeToAct}
          onClose={() => setPendingBatchDelete(false)}
          onConfirm={confirmBatchDelete}
        />
      )}
      {pendingDelete && (
        <DeleteTaskDialog
          selection={{ kind: "single", name: pendingDelete.name }}
          pending={commands.actionKey === pendingDelete.id + ":delete"}
          disabled={commands.pending || !canManage(pendingDelete)}
          onClose={() => setPendingDelete(undefined)}
          onConfirm={() => command({ kind: "delete", task: pendingDelete })}
        />
      )}
    </>
  );
}
