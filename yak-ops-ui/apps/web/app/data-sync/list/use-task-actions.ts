import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { toast } from "@yak-ops/yak-ui";

import {
  deleteDataSyncTask,
  operateDataSyncInstance,
  publishDataSyncTask,
  runDataSyncTask,
  unpublishDataSyncTask,
  type DataSyncInstanceAction,
  type DataSyncInstanceActionResult,
  type DataSyncTaskRecord,
} from "@/service/data-sync";
import type { StartWorkflowOptions } from "@/service/workflow/execution";
import { dataSyncInstanceActionLabel } from "../components/instance-action-dialog";
import { listQueryKeys } from "./query-keys";

export type TaskCommand =
  | { kind: "run"; task: DataSyncTaskRecord; options?: StartWorkflowOptions }
  | { kind: "publish" | "unpublish" | "delete"; task: DataSyncTaskRecord }
  | {
      kind: "instance-action";
      task: DataSyncTaskRecord;
      instanceId: string;
      action: DataSyncInstanceAction;
    };

export function useTaskListActions(scope: string) {
  const queryClient = useQueryClient();
  const [submittedByTask, setSubmittedByTask] = useState<Record<string, number>>({});
  const mutation = useMutation({
    mutationFn: async (command: TaskCommand) => {
      switch (command.kind) {
        case "run":
          return runDataSyncTask(command.task.workflowCode, command.options);
        case "instance-action":
          return operateDataSyncInstance(command.instanceId, command.action);
        case "publish":
          await publishDataSyncTask(command.task.id, {
            version: command.task.definitionVersion,
            expectedRevision: command.task.revision,
          });
          break;
        case "unpublish":
          await unpublishDataSyncTask(command.task.id);
          break;
        case "delete":
          await deleteDataSyncTask(command.task.id);
          break;
      }
    },
    onSuccess: async (result, command) => {
      if (command.kind === "run" && result) {
        setSubmittedByTask((previous) => ({
          ...previous,
          [command.task.id]: result.workflowInstanceId,
        }));
      }
      if (command.kind === "instance-action") {
        const label = dataSyncInstanceActionLabel(command.task.syncType, command.action);
        const actionResult = result as DataSyncInstanceActionResult | undefined;
        if (command.action === "STOP" && command.task.syncType === "REALTIME") {
          toast.success("实时任务已停止，恢复点已保存");
        } else if (actionResult?.newWorkflowInstanceId) {
          toast.success(
            `${label}请求已提交，新工作流实例 #${actionResult.newWorkflowInstanceId}`,
          );
        } else {
          toast.success(`${label}请求已提交`);
        }
      } else {
        const messages = {
          run: "运行请求已提交",
          publish: "同步任务已发布",
          unpublish: "同步任务已下线",
          delete: "同步任务已删除",
        };
        toast.success(messages[command.kind]);
      }

      if (command.kind === "run" || command.kind === "instance-action") {
        await queryClient.refetchQueries(
          { queryKey: listQueryKeys.instances(scope), type: "active" },
          { cancelRefetch: false },
        );
        return;
      }

      await queryClient.refetchQueries(
        { queryKey: listQueryKeys.tasks(scope), type: "active" },
        { cancelRefetch: false },
      );
    },
    onError: (error) => {
      toast.error(error instanceof Error ? error.message : "实例操作失败，请刷新状态后重试");
    },
  });
  const actionKey =
    mutation.isPending && mutation.variables
      ? mutation.variables.task.id + ":" + mutation.variables.kind
      : undefined;
  return { actionKey, pending: mutation.isPending, submittedByTask, execute: mutation.mutate };
}
