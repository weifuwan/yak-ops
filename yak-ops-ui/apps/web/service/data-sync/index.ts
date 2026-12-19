import { toBackendType } from "@/service/datasource/adapter";
import HttpUtils from "@/service/http/HttpUtils";
import type { PageInfo } from "@/service/http/page-info";
import { BizError } from "@/service/http/request";
import { startWorkflowInstance, type StartWorkflowOptions } from "@/service/workflow/execution";
import type {
  TaskInstanceRecord,
  TaskInstanceDefinitionRecord,
} from "@/service/task-execution/types";

import { executionSyncType } from "./pipeline/builder";
import { projectSyncTaskPage, toSyncTaskRecord } from "./definition";
import { toDataSyncInstanceRecord } from "./execution";
import { YAK_OPS_API_PREFIX } from "@/config/api";
import { requireActiveProjectCode } from "@/service/workspace/project-scope";
import type {
  DataSyncCapabilities,
  DataSyncConnectorDirection,
  DataSyncConnectorOptions,
  DataSyncInstancePageParams,
  DataSyncInstanceRecord,
  DataSyncMetricsExecutionReport,
  DataSyncInstanceSummary,
  DataSyncTaskExecutionState,
  DataSyncInstanceAction,
  DataSyncInstanceActionMetadata,
  DataSyncInstanceActionResult,
  DataSyncTaskPageParams,
  DataSyncTaskListRecord,
  DataSyncTaskRecord,
  TaskDefinitionRecord,
  PublishTaskRequest,
} from "./types";

export type * from "./types";
export {
  getLatestDataSyncWorkflow,
  getDataSyncWorkflowInstance,
  isWorkflowActive,
  canStopWorkflow,
  workflowStatusText,
} from "./workflow";
export type { DataSyncWorkflowInstance, WorkflowExecutionStatus } from "./workflow";

const qp = (params: Record<string, string | number | boolean | undefined>) => {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== "") search.set(key, String(value));
  }
  return search.toString();
};

const url = (path: string) =>
  YAK_OPS_API_PREFIX +
  "/projects/" +
  encodeURIComponent(requireActiveProjectCode()) +
  "/data-sync" +
  path;

export const getDataSyncCapabilities = (): Promise<DataSyncCapabilities> =>
  HttpUtils.getData<DataSyncCapabilities>(url("/capabilities"));

export const getDataSyncConnectorOptions = (
  direction: DataSyncConnectorDirection,
  dbType: string,
  connectorType: string,
  signal?: AbortSignal,
): Promise<DataSyncConnectorOptions> =>
  HttpUtils.getData<DataSyncConnectorOptions>(
    url("/connectors/options?" + qp({ direction, dbType: toBackendType(dbType), connectorType })),
    { signal },
  );

export const isRejectedTaskWrite = (failure: unknown) => failure instanceof BizError;

export const listDataSyncTasks = async (
  params: DataSyncTaskPageParams,
  signal?: AbortSignal,
): Promise<PageInfo<DataSyncTaskListRecord>> => {
  const page = await HttpUtils.getData<PageInfo<TaskDefinitionRecord>>(
    url(
      "/tasks?" +
        qp({
          pageNo: params.pageNo,
          pageSize: params.pageSize,
          keyword: params.keyword,
          status: params.status,
          scope: params.scope,
          syncType: params.syncType,
        }),
    ),
    { signal },
  );
  return projectSyncTaskPage(page);
};

/**
 * Resolve workflow definition codes to the user-facing data-sync task names.
 * The workflow instance name is system-generated, so run history must use this
 * lightweight task projection instead.
 */
/**
 * Load task-code/name pairs for workflow selectors.
 * DATA_SYNC workflow names are generated as data_sync_<taskCode>, so the
 * stable association is the task definition code rather than workflowCode.
 */
export const listDataSyncTaskNames = async (
  signal?: AbortSignal,
): Promise<Array<{ taskCode: string; name: string }>> => {
  const pageSize = 200;
  const firstPage = await listDataSyncTasks({ pageNo: 1, pageSize }, signal);
  const remainingPages =
    firstPage.totalPage > 1
      ? await Promise.all(
          Array.from({ length: firstPage.totalPage - 1 }, (_, index) =>
            listDataSyncTasks({ pageNo: index + 2, pageSize }, signal),
          ),
        )
      : [];

  // Use exactly the same task-list endpoint and projection as the Data Sync
  // page. Both readable and unreadable rows retain the real task code/name.
  return [firstPage, ...remainingPages].flatMap((page) =>
    page.totalList.map((task) => ({
      taskCode: String(task.id),
      name: task.name,
    })),
  );
};

export const listDataSyncWorkflowNames = async (
  signal?: AbortSignal,
  syncType?: "OFFLINE" | "REALTIME",
): Promise<Array<{ workflowCode: string; name: string }>> => {
  const pageSize = 200;
  const fetchPage = (pageNo: number) =>
    HttpUtils.getData<PageInfo<TaskDefinitionRecord>>(
      url("/tasks?" + qp({ pageNo, pageSize, syncType })),
      { signal },
    );

  // Read the lightweight task projection directly. Do not pass it through
  // projectSyncTaskPage/toSyncTaskRecord: an invalid or legacy Pipeline must
  // not hide the task name needed by workflow selectors and run history.
  const firstPage = await fetchPage(1);
  const remainingPages =
    firstPage.totalPage > 1
      ? await Promise.all(
          Array.from({ length: firstPage.totalPage - 1 }, (_, index) => fetchPage(index + 2)),
        )
      : [];

  return [firstPage, ...remainingPages].flatMap((page) =>
    page.totalList.flatMap((task) =>
      task.workflowCode ? [{ workflowCode: String(task.workflowCode), name: task.name }] : [],
    ),
  );
};

export const getDataSyncTask = async (
  id: string,
  signal?: AbortSignal,
): Promise<DataSyncTaskRecord> =>
  toSyncTaskRecord(
    await HttpUtils.getData<TaskDefinitionRecord>(url("/tasks/" + encodeURIComponent(id)), {
      signal,
    }),
  );

export const updateDataSyncTaskAlert = async (
  task: DataSyncTaskRecord,
  alert: import("@/service/workflow/execution").WorkflowAlertOptions,
): Promise<DataSyncTaskRecord> =>
  toSyncTaskRecord(
    await HttpUtils.putData<TaskDefinitionRecord>(
      url("/tasks/" + encodeURIComponent(task.id)),
      {
        name: task.name,
        remark: task.remark ?? "",
        expectedRevision: task.revision,
        expectedAlertRevision: task.alertRevision ?? 0,
        warningType: alert.warningType,
        warningGroupId: alert.warningType === "NONE" ? undefined : alert.warningGroupId,
      },
    ),
  );

export const deleteDataSyncTask = async (id: string) => {
  await HttpUtils.deleteData<void>(url("/tasks/" + encodeURIComponent(id)));
};

export const deleteDataSyncTasks = async (taskCodes: string[]) => {
  await HttpUtils.postData<void>(
    url("/tasks/batch-delete?" + qp({ taskCodes: taskCodes.join(",") })),
  );
};

export const publishDataSyncTask = async (
  id: string,
  payload: PublishTaskRequest,
  signal?: AbortSignal,
  locallyHandled = false,
): Promise<DataSyncTaskRecord> =>
  toSyncTaskRecord(
    await HttpUtils.postData<TaskDefinitionRecord>(
      url("/tasks/" + encodeURIComponent(id) + "/publish"),
      payload,
      { signal, skipErrorHandler: locallyHandled },
    ),
  );

export const unpublishDataSyncTask = async (id: string): Promise<DataSyncTaskRecord> =>
  toSyncTaskRecord(
    await HttpUtils.postData<TaskDefinitionRecord>(
      url("/tasks/" + encodeURIComponent(id) + "/unpublish"),
    ),
  );

export const getTaskDefinition = async (id: string, signal?: AbortSignal) =>
  HttpUtils.getData<TaskDefinitionRecord>(url("/tasks/" + encodeURIComponent(id)), {
    signal,
  });

export const runDataSyncTask = async (
  workflowCode: string,
  options?: StartWorkflowOptions,
): Promise<{ workflowInstanceId: number }> => startWorkflowInstance(workflowCode, options);

const instanceUrl = (id: string, base = url("")) => base + "/instances/" + encodeURIComponent(id);

const instanceDefinition = async (
  id: string,
  base: string,
  signal?: AbortSignal,
): Promise<TaskInstanceDefinitionRecord> =>
  HttpUtils.getData<TaskInstanceDefinitionRecord>(instanceUrl(id, base) + "/definition", {
    signal,
  });

export const getDataSyncInstance = async (
  id: string,
  signal?: AbortSignal,
): Promise<DataSyncInstanceRecord> => {
  const base = url("");
  const [instance, definition] = await Promise.all([
    HttpUtils.getData<TaskInstanceRecord & DataSyncInstanceActionMetadata>(instanceUrl(id, base), {
      signal,
    }),
    instanceDefinition(id, base, signal),
  ]);
  return toDataSyncInstanceRecord(instance, definition);
};

/** Returns the independent Flink CDC metrics snapshot for one task instance. */
export const getDataSyncInstanceReport = async (
  id: string,
  signal?: AbortSignal,
): Promise<DataSyncMetricsExecutionReport | null> =>
  HttpUtils.getData<DataSyncMetricsExecutionReport | null>(instanceUrl(id) + "/report", { signal });

export const listDataSyncInstances = async (
  params: DataSyncInstancePageParams,
): Promise<PageInfo<DataSyncInstanceSummary>> => {
  const page = await HttpUtils.getData<
    PageInfo<TaskInstanceRecord & { taskName: string } & DataSyncInstanceActionMetadata>
  >(
    url(
      "/instances?" +
        qp({
          pageNo: params.pageNo,
          pageSize: params.pageSize,
          taskCode: params.taskId,
          status: params.status,
          syncType: params.syncType,
        }),
    ),
  );
  return {
    ...page,
    totalList: page.totalList.map((instance) => ({
      id: instance.id,
      taskId: instance.definitionId,
      taskName: instance.taskName,
      taskVersion: instance.definitionVersion,
      workflowInstanceId: instance.workflowInstanceId,
      syncType: executionSyncType(instance.executeType),
      triggerType: instance.triggerType,
      status: instance.status,
      startTime: instance.startTime ?? undefined,
      finishTime: instance.endTime ?? undefined,
      createTime: instance.createTime ?? undefined,
      workflowStatus: instance.workflowStatus,
      currentAttempt: instance.currentAttempt !== false,
      availableActions: instance.availableActions ?? [],
      recoveryPointAvailable: instance.recoveryPointAvailable ?? false,
      recoveryPointTime: instance.recoveryPointTime,
      recoveryPointUsedByWorkflowInstanceId: instance.recoveryPointUsedByWorkflowInstanceId,
      recoveryUnavailableReason: instance.recoveryUnavailableReason,
    })),
  };
};

export const listLatestDataSyncTaskInstances = async (
  taskIds: string[],
  activeOnly = false,
  signal?: AbortSignal,
): Promise<TaskInstanceRecord[]> => {
  if (taskIds.length === 0) return [];
  return HttpUtils.getData<TaskInstanceRecord[]>(
    url("/instances/latest?" + qp({ taskCodes: taskIds.join(","), activeOnly })),
    { signal },
  );
};

export const listDataSyncTaskExecutionStates = async (
  taskIds: string[],
  signal?: AbortSignal,
): Promise<DataSyncTaskExecutionState[]> => {
  if (taskIds.length === 0) return [];
  return HttpUtils.getData<DataSyncTaskExecutionState[]>(
    url("/execution-states/latest?" + qp({ taskCodes: taskIds.join(",") })),
    { signal },
  );
};

export const operateDataSyncInstance = async (
  instanceId: string,
  action: DataSyncInstanceAction,
  savepoint?: boolean,
): Promise<DataSyncInstanceActionResult> =>
  HttpUtils.postData<DataSyncInstanceActionResult>(instanceUrl(instanceId) + "/actions", {
    action,
    ...(savepoint === undefined ? {} : { savepoint }),
  });

export const getDataSyncInstanceLogs = async (
  id: string,
  skipLineNum = 0,
  limit = 200,
): Promise<{ message: string; lineNum: number }> => {
  try {
    return await HttpUtils.getData<{ message: string; lineNum: number }>(
      YAK_OPS_API_PREFIX + "/log/detail?" + qp({ taskInstanceId: id, skipLineNum, limit }),
      { skipErrorHandler: true },
    );
  } catch (error) {
    if (error instanceof BizError && error.code === 10191) {
      return { message: "", lineNum: 0 };
    }
    throw error;
  }
};

export const downloadDataSyncInstanceLogs = (id: string): Promise<Blob> =>
  HttpUtils.download(YAK_OPS_API_PREFIX + "/log/download-log?" + qp({ taskInstanceId: id }));
