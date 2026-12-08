import { useEffect, useState } from "react";
import { toast } from "@yak-ops/yak-ui";
import {
  getCancelableDataSyncWorkflowInstanceId,
  isTaskInstanceActive,
} from "@/service/data-sync/execution";
import {
  getLatestDataSyncWorkflow,
  operateDataSyncInstance,
  isWorkflowActive,
  runDataSyncTask,
  type DataSyncInstanceAction,
  type DataSyncTaskRecord,
  type DataSyncWorkflowInstance,
} from "@/service/data-sync";
import { listLatestDataSyncTaskInstances } from "@/service/data-sync";
import type { TaskInstanceRecord } from "@/service/task-execution/types";
import { copyTextToClipboard } from "@/utils/clipboard";
import type { StartWorkflowOptions } from "@/service/workflow/execution";
import { dataSyncInstanceActionLabel } from "../components/instance-action-dialog";

interface ActionsInput {
  taskId?: string;
  task?: DataSyncTaskRecord;
  canStart: boolean;
  activeInstance?: TaskInstanceRecord;
  workflow?: DataSyncWorkflowInstance;
  refreshActiveInstances: () => Promise<void>;
  refreshAfterCancel: () => Promise<void>;
  selectSubmitted: (id: string) => void;
  selectWorkflowSubmitted: (id: number) => void;
}
export function useExecutionActions({
  taskId,
  task,
  canStart,
  activeInstance,
  workflow,
  refreshActiveInstances,
  refreshAfterCancel,
  selectSubmitted,
  selectWorkflowSubmitted,
}: ActionsInput) {
  const [running, setRunning] = useState(false);
  const [canceling, setCanceling] = useState(false);
  const [instanceActionPending, setInstanceActionPending] = useState(false);
  const [pendingWorkflowInstanceId, setPendingWorkflowInstanceId] = useState<number>();
  useEffect(() => {
    if (pendingWorkflowInstanceId &&
        (activeInstance?.workflowInstanceId === pendingWorkflowInstanceId ||
          (workflow && workflow.id >= pendingWorkflowInstanceId))) {
      setPendingWorkflowInstanceId(undefined);
    }
  }, [activeInstance?.workflowInstanceId, workflow, pendingWorkflowInstanceId]);
  const run = async (options?: StartWorkflowOptions): Promise<boolean> => {
    if (!taskId || running || pendingWorkflowInstanceId || !canStart
        || task?.configurationError || task?.status !== "ONLINE") {
      return false;
    }
    setRunning(true);
    try {
      const [latestInstances, latestWorkflow] = await Promise.all([
        listLatestDataSyncTaskInstances([taskId], false),
        getLatestDataSyncWorkflow(task!.workflowCode),
      ]);
      if (latestInstances.some((instance) => isTaskInstanceActive(instance.status)) ||
          (latestWorkflow && isWorkflowActive(latestWorkflow.state))) {
        toast.error("任务正在执行，请先停止");
        await refreshActiveInstances();
        return false;
      }

      const submitted = await runDataSyncTask(task!.workflowCode, options);
      setPendingWorkflowInstanceId(submitted.workflowInstanceId);
      selectWorkflowSubmitted(submitted.workflowInstanceId);
      toast.success("运行请求已提交");
      try {
        await refreshActiveInstances();
        const latest = await listLatestDataSyncTaskInstances([taskId], false);
        const launched = latest.find(
          (instance) =>
            instance.workflowInstanceId === submitted.workflowInstanceId &&
            isTaskInstanceActive(instance.status),
        );
        if (launched) {
          selectSubmitted(launched.id);
          setPendingWorkflowInstanceId(undefined);
        }
      } catch {
        toast.error("运行请求已提交，但执行状态刷新失败，请稍后手动刷新");
      }
      return true;
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "运行失败，请刷新状态后重试");
      return false;
    } finally {
      setRunning(false);
    }
  };

  const performInstanceAction = async (
    instanceId: string,
    workflowInstanceId: number | undefined,
    action: DataSyncInstanceAction,
  ): Promise<boolean> => {
    if (!task || instanceActionPending) return false;
    setInstanceActionPending(true);
    try {
      const result = await operateDataSyncInstance(instanceId, action);
      const targetWorkflowInstanceId = result.newWorkflowInstanceId ?? workflowInstanceId;
      if (targetWorkflowInstanceId) {
        selectWorkflowSubmitted(targetWorkflowInstanceId);
      }
      toast.success(dataSyncInstanceActionLabel(task.syncType, action) + "请求已提交");
      try {
        await Promise.all([refreshAfterCancel(), refreshActiveInstances()]);
      } catch {
        toast.error("操作请求已提交，但执行状态刷新失败，请稍后手动刷新");
      }
      return true;
    } catch (error) {
      toast.error(error instanceof Error
        ? error.message
        : dataSyncInstanceActionLabel(task.syncType, action) + "失败，请刷新状态后重试");
      return false;
    } finally {
      setInstanceActionPending(false);
    }
  };
  const cancel = async (savepoint: boolean): Promise<boolean> => {
    const workflowId = getCancelableDataSyncWorkflowInstanceId(workflow, activeInstance);
    if (!workflowId || canceling) return false;
    setCanceling(true);
    try {
      if (!activeInstance?.id) {
        toast.error("当前实例信息尚未加载，请稍后重试");
        return false;
      }
      await operateDataSyncInstance(
        activeInstance.id,
        "STOP",
        task?.syncType === "REALTIME" ? savepoint : undefined,
      );
      setPendingWorkflowInstanceId(undefined);
      toast.success(task?.syncType === "REALTIME"
        ? savepoint
          ? "实时任务已停止，Savepoint 已保存"
          : "停止请求已提交，未生成新的 Savepoint"
        : "停止请求已提交");
      try {
        await Promise.all([refreshAfterCancel(), refreshActiveInstances()]);
      } catch {
        toast.error("停止请求已提交，但实例状态刷新失败，请稍后手动刷新");
      }
      return true;
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "停止失败，请刷新状态后重试");
      return false;
    } finally {
      setCanceling(false);
    }
  };
  const copyTaskId = async () => {
    if (!task) return;
    try {
      await copyTextToClipboard(task.id);
      toast.success("已复制任务 ID");
    } catch {
      toast.error("复制失败");
    }
  };
  return { run, cancel, performInstanceAction, copyTaskId, running, canceling, instanceActionPending, pendingWorkflowInstanceId };
}
