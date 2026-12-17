import { YAK_OPS_API_PREFIX } from "@/config/api";
import HttpUtils from "@/service/http/HttpUtils";
import type { PageInfo } from "@/service/http/page-info";
import { requireActiveProjectCode } from "@/service/workspace/project-scope";

export interface WorkflowDefinitionRecord {
  id: number;
  code: number;
  name: string;
  version: number;
  releaseState: string;
  projectCode: number;
  description?: string | null;
  globalParams?: string | null;
  locations?: string | null;
  timeout?: number;
  createTime?: string | null;
  updateTime?: string | null;
  userId: number;
  userName?: string | null;
  modifyBy?: string | null;
  executionType?: string | null;
}

export interface WorkflowDefinitionNameRecord {
  code: number;
  name: string;
  version: number;
}

export interface WorkflowTaskRecord {
  id: number;
  code: number;
  name: string;
  version: number;
  description?: string | null;
  projectCode: number;
  userId: number;
  taskType: string;
  createTime?: string | null;
  updateTime?: string | null;
  modifyBy?: string | null;
  taskParams?: unknown;
  flag?: string | null;
  taskPriority?: string | null;
  workerGroup?: string | null;
  environmentCode?: number;
  failRetryTimes?: number;
  failRetryInterval?: number;
  timeoutFlag?: string | null;
  timeoutNotifyStrategy?: string | null;
  timeout?: number;
  delayTime?: number;
  taskGroupId?: number;
  taskGroupPriority?: number;
  cpuQuota?: number | null;
  memoryMax?: number | null;
  taskExecuteType?: string | null;
}

export interface WorkflowTaskRelationRecord {
  id: number;
  name?: string | null;
  workflowDefinitionVersion: number;
  projectCode: number;
  workflowDefinitionCode: number;
  preTaskCode: number;
  preTaskVersion: number;
  postTaskCode: number;
  postTaskVersion: number;
  conditionType?: number;
  conditionParams?: string;
}

export interface WorkflowDagRecord {
  workflowDefinition: WorkflowDefinitionRecord;
  workflowTaskRelationList: WorkflowTaskRelationRecord[];
  taskDefinitionList: WorkflowTaskRecord[];
}

export type WorkflowTaskCommonSettingsPatch = Pick<
  WorkflowTaskRecord,
  | "workerGroup" | "environmentCode" | "taskPriority"
  | "failRetryTimes" | "failRetryInterval"
  | "timeoutFlag" | "timeoutNotifyStrategy" | "timeout"
  | "delayTime" | "taskGroupId" | "taskGroupPriority"
  | "cpuQuota" | "memoryMax" | "taskExecuteType"
>;

export type WorkflowTaskDefinitionPatch = Partial<
  Pick<WorkflowTaskRecord, "taskParams"> & WorkflowTaskCommonSettingsPatch
>;

export interface WorkflowDefinitionPageParams {
  pageNo: number;
  pageSize: number;
  searchVal?: string;
  userId?: number;
}

export interface WorkflowDefinitionCreatePayload {
  name: string;
  description?: string;
}

export interface WorkflowDefinitionGraphPayload {
  taskDefinitionList: WorkflowTaskRecord[];
  workflowTaskRelationList: WorkflowTaskRelationRecord[];
  locations: string;
}

export type WorkflowDefinitionSettingsPatch = Partial<
  Pick<
    WorkflowDefinitionRecord,
    "name" | "description" | "globalParams" | "locations" | "timeout" | "executionType"
  >
>;

const qp = (params: Record<string, string | number | undefined>) => {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== "") search.set(key, String(value));
  }
  return search.toString();
};

const baseUrl = () =>
  YAK_OPS_API_PREFIX +
  "/projects/" +
  encodeURIComponent(requireActiveProjectCode()) +
  "/workflow-definition";

export const listWorkflowDefinitions = (
  params: WorkflowDefinitionPageParams,
  signal?: AbortSignal,
): Promise<PageInfo<WorkflowDefinitionRecord>> =>
  HttpUtils.getData<PageInfo<WorkflowDefinitionRecord>>(
    baseUrl() +
      "?" +
      qp({
        pageNo: params.pageNo,
        pageSize: params.pageSize,
        searchVal: params.searchVal,
        userId: params.userId,
      }),
    { signal },
  );

/** Lightweight code/name lookup used to label workflow execution history. */
export const listWorkflowDefinitionNames = (
  signal?: AbortSignal,
): Promise<WorkflowDefinitionNameRecord[]> =>
  HttpUtils.getData<WorkflowDefinitionNameRecord[]>(
    baseUrl() + "/query-workflow-definition-list",
    { signal },
  );

export const createWorkflowDefinition = (
  payload: WorkflowDefinitionCreatePayload,
): Promise<WorkflowDefinitionRecord> =>
  HttpUtils.postData<WorkflowDefinitionRecord>(baseUrl(), undefined, {
    body: new URLSearchParams({
      name: payload.name,
      description: payload.description ?? "",
      globalParams: "[]",
      locations: "[]",
      timeout: "0",
      taskRelationJson: "[]",
      taskDefinitionJson: "[]",
      executionType: "PARALLEL",
    }),
  });

export const listWorkflowTasks = (
  workflowCode: number,
  signal?: AbortSignal,
): Promise<WorkflowTaskRecord[]> =>
  HttpUtils.getData<WorkflowTaskRecord[]>(
    baseUrl() + "/" + encodeURIComponent(String(workflowCode)) + "/tasks",
    { signal },
  );

export const listWorkflowTaskMap = (
  workflowCodes: number[],
  signal?: AbortSignal,
): Promise<Record<string, WorkflowTaskRecord[]>> =>
  HttpUtils.getData<Record<string, WorkflowTaskRecord[]>>(
    baseUrl() + "/batch-query-tasks?" + qp({ codes: workflowCodes.join(",") }),
    { signal },
  );

export const getWorkflowDefinition = (
  workflowCode: number,
  signal?: AbortSignal,
): Promise<WorkflowDagRecord> =>
  HttpUtils.getData<WorkflowDagRecord>(
    baseUrl() + "/" + encodeURIComponent(String(workflowCode)),
    { signal },
  );

export const generateWorkflowTaskCode = async (): Promise<number> => {
  const projectCode = requireActiveProjectCode();
  const codes = await HttpUtils.getData<number[]>(
    YAK_OPS_API_PREFIX +
      "/projects/" +
      encodeURIComponent(projectCode) +
      "/task-definition/gen-task-codes?genNum=1",
  );
  const code = codes?.[0];
  if (!Number.isSafeInteger(code) || Number(code) <= 0) {
    throw new Error("未能生成有效的节点编码");
  }
  return Number(code);
};

export const releaseWorkflowDefinition = (
  workflowCode: number,
  releaseState: "ONLINE" | "OFFLINE",
): Promise<boolean> =>
  HttpUtils.postData<boolean>(
    baseUrl() +
      "/" +
      encodeURIComponent(String(workflowCode)) +
      "/release?" +
      qp({ releaseState }),
  );

const updateWorkflowDefinitionGraph = (
  dag: WorkflowDagRecord,
  patch: WorkflowDefinitionSettingsPatch,
  taskDefinitionList: WorkflowTaskRecord[] = dag.taskDefinitionList,
  workflowTaskRelationList: WorkflowTaskRelationRecord[] = dag.workflowTaskRelationList,
): Promise<unknown> => {
  const workflow = dag.workflowDefinition;
  const body = new URLSearchParams({
    name: patch.name ?? workflow.name,
    code: String(workflow.code),
    description: patch.description ?? workflow.description ?? "",
    globalParams: patch.globalParams ?? workflow.globalParams ?? "[]",
    locations: patch.locations ?? workflow.locations ?? "",
    timeout: String(patch.timeout ?? workflow.timeout ?? 0),
    taskRelationJson: JSON.stringify(workflowTaskRelationList ?? []),
    taskDefinitionJson: JSON.stringify(taskDefinitionList ?? []),
    executionType: patch.executionType ?? workflow.executionType ?? "PARALLEL",
  });

  return HttpUtils.putData<unknown>(
    baseUrl() + "/" + encodeURIComponent(String(workflow.code)),
    undefined,
    { body },
  );
};

export const saveWorkflowDefinitionGraph = async (
  workflowCode: number,
  payload: WorkflowDefinitionGraphPayload,
): Promise<WorkflowDagRecord> => {
  const dag = await getWorkflowDefinition(workflowCode);
  await updateWorkflowDefinitionGraph(
    dag,
    { locations: payload.locations },
    payload.taskDefinitionList,
    payload.workflowTaskRelationList,
  );
  return getWorkflowDefinition(workflowCode);
};

export const updateWorkflowDefinitionSettings = async (
  workflowCode: number,
  patch: WorkflowDefinitionSettingsPatch,
): Promise<void> => {
  const dag = await getWorkflowDefinition(workflowCode);
  await updateWorkflowDefinitionGraph(dag, patch);
};

export const renameWorkflowDefinition = async (
  workflowCode: number,
  name: string,
): Promise<void> => {
  const dag = await getWorkflowDefinition(workflowCode);
  await updateWorkflowDefinitionGraph(dag, { name });
};

export const renameWorkflowTask = async (
  workflowCode: number,
  taskCode: number,
  name: string,
): Promise<void> => {
  const dag = await getWorkflowDefinition(workflowCode);
  const task = dag.taskDefinitionList.find((item) => item.code === taskCode);
  if (!task) throw new Error("工作流节点不存在或已被删除");

  const taskDefinitionList = dag.taskDefinitionList.map((item) =>
    item.code === taskCode ? { ...item, name } : item,
  );
  await updateWorkflowDefinitionGraph(dag, { name: dag.workflowDefinition.name }, taskDefinitionList);
};

export const updateWorkflowTaskDefinition = async (
  workflowCode: number,
  taskCode: number,
  patch: WorkflowTaskDefinitionPatch,
): Promise<void> => {
  const dag = await getWorkflowDefinition(workflowCode);
  const taskExists = dag.taskDefinitionList.some(
    (item) => item.code === taskCode,
  );

  if (!taskExists) {
    throw new Error("工作流节点不存在或已被删除");
  }

  const taskDefinitionList = dag.taskDefinitionList.map((item) =>
    item.code === taskCode ? { ...item, ...patch } : item,
  );

  await updateWorkflowDefinitionGraph(
    dag,
    { name: dag.workflowDefinition.name },
    taskDefinitionList,
  );
};

export const removeWorkflowTask = async (
  workflowCode: number,
  taskCode: number,
): Promise<void> => {
  const dag = await getWorkflowDefinition(workflowCode);
  const taskExists = dag.taskDefinitionList.some(
    (task) => task.code === taskCode,
  );

  if (!taskExists) {
    throw new Error("工作流节点不存在或已被移除");
  }
  if (dag.taskDefinitionList.length <= 1) {
    throw new Error("工作流至少需要保留一个节点");
  }

  const taskDefinitionList = dag.taskDefinitionList.filter(
    (task) => task.code !== taskCode,
  );
  const nextDag: WorkflowDagRecord = {
    ...dag,
    taskDefinitionList,
    workflowTaskRelationList: dag.workflowTaskRelationList.filter(
      (relation) =>
        relation.preTaskCode !== taskCode &&
        relation.postTaskCode !== taskCode,
    ),
  };

  await updateWorkflowDefinitionGraph(
    nextDag,
    { name: dag.workflowDefinition.name },
    taskDefinitionList,
  );
};

export const copyWorkflowDefinition = (
  workflowCode: number,
  targetProjectCode: number,
): Promise<void> =>
  HttpUtils.postData<void>(
    baseUrl() +
      "/batch-copy?" +
      qp({ codes: workflowCode, targetProjectCode }),
  );

export const moveWorkflowDefinition = (
  workflowCode: number,
  targetProjectCode: number,
): Promise<void> =>
  HttpUtils.postData<void>(
    baseUrl() +
      "/batch-move?" +
      qp({ codes: workflowCode, targetProjectCode }),
  );

export const deleteWorkflowDefinition = (workflowCode: number): Promise<void> =>
  HttpUtils.deleteData<void>(
    baseUrl() + "/" + encodeURIComponent(String(workflowCode)),
  );
