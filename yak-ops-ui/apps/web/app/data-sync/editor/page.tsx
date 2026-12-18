import { useQuery } from "@tanstack/react-query";
import { Alert, Button } from "@yak-ops/yak-ui";
import { Navigate, useLocation, useParams } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import {
  getTaskDefinition,
  listLatestDataSyncTaskInstances,
  type TaskDefinitionRecord,
} from "@/service/data-sync";
import { nativeDraftKey, readNativeDraft } from "@/service/data-sync/native-draft";
import {
  readPipelineDefinition,
  type PipelineDefinition,
} from "@/service/data-sync/native-pipeline";
import { isTaskInstanceActive } from "@/service/data-sync/execution";
import { getDataSource, type DataSourceRecord } from "@/service/datasource";
import { TaskEditor } from "./task-editor";
import { useWorkspace } from "@/hooks/use-workspace";
import { scopePaths } from "../routes";
import { ReadonlyTaskEditor } from "./readonly-editor";
import { TaskEditorSkeleton } from "./layout/task-editor-skeleton";

interface EditPayload {
  kind: "editable";
  task: TaskDefinitionRecord;
  definition: PipelineDefinition;
  connections: DataSourceRecord[];
}

interface ReadonlyPayload {
  kind: "readonly";
  definition: TaskDefinitionRecord;
  error: string;
}

export function DataSyncTaskEditorPage() {
  const { id } = useParams();
  const { pathname } = useLocation();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  if (!currentUser || !currentWorkspace) return <TaskEditorSkeleton />;
  const key = nativeDraftKey(currentUser.id);
  if (id)
    return (
      <ExistingTask key={currentWorkspace.id + ":" + id} id={id} projectId={currentWorkspace.id} />
    );
  const draft = readNativeDraft(key);
  if (!draft) return <Navigate replace to="/data-sync?create=1" />;
  const path = scopePaths[draft.scope];
  if (pathname !== path) return <Navigate replace to={path} />;
  return <TaskEditor key={currentWorkspace.id + key + path} initialDraft={draft} />;
}

function ExistingTask({ id, projectId }: { id: string; projectId: string }) {
  const { currentUser } = useAuth();
  const activeQuery = useQuery({
    queryKey: ["data-sync-editor-active", currentUser?.id, projectId, id],
    queryFn: ({ signal }) => listLatestDataSyncTaskInstances([id], false, signal),
    enabled: Boolean(id && currentUser?.id),
    refetchInterval: (query) =>
      query.state.data?.some((instance) => isTaskInstanceActive(instance.status)) ? 2000 : 15000,
    refetchOnWindowFocus: true,
    refetchOnReconnect: true,
  });
  const activeInstance = activeQuery.data?.find(
    (instance) => instance.definitionId === id && isTaskInstanceActive(instance.status),
  );
  const executionLocked = Boolean(id) && (!activeQuery.isSuccess || Boolean(activeInstance));
  const executionLockMessage = activeQuery.isError
    ? "运行状态获取失败，暂不可修改配置。"
    : activeInstance
      ? "任务正在执行，完成或停止后才能修改配置。"
      : "正在确认任务运行状态，暂不可修改配置。";

  const query = useQuery<EditPayload | ReadonlyPayload>({
    queryKey: ["data-sync-editor", currentUser?.id, projectId, id],
    enabled: Boolean(id && currentUser?.id),
    gcTime: 0,
    refetchOnWindowFocus: false,
    queryFn: async ({ signal }) => {
      const task = await getTaskDefinition(id, signal);
      let definition: PipelineDefinition;
      try {
        definition = readPipelineDefinition(task.parameters);
      } catch (error) {
        return {
          kind: "readonly",
          definition: task,
          error: error instanceof Error ? error.message : "无法解析 Pipeline",
        };
      }
      const connections = await Promise.all([
        getDataSource(definition.source["datasource-id"], signal),
        getDataSource(definition.sink["datasource-id"], signal),
      ]);
      return { kind: "editable", task, definition, connections };
    },
  });

  if (query.isError) {
    return (
      <div className="p-6">
        <Alert>
          {query.error instanceof Error ? query.error.message : "任务加载失败"}
          <Button variant="secondary" size="sm" onClick={() => void query.refetch()}>
            重试
          </Button>
        </Alert>
      </div>
    );
  }
  if (!query.data || (query.data.kind === "editable" && activeQuery.isPending)) {
    return <TaskEditorSkeleton />;
  }
  if (query.data.kind === "readonly") {
    return (
      <ReadonlyTaskEditor key={id} definition={query.data.definition} error={query.data.error} />
    );
  }

  return (
    <TaskEditor
      key={id}
      initialTask={query.data.task}
      initialDefinition={query.data.definition}
      connections={query.data.connections}
      executionLocked={executionLocked}
      executionLockMessage={executionLockMessage}
    />
  );
}
