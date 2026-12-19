import HttpUtils from "@/service/http/HttpUtils";
import { YAK_OPS_API_PREFIX } from "@/config/api";
import { requireActiveProjectCode } from "@/service/workspace/project-scope";
import type { DataSyncScope, TaskDefinitionRecord } from "./types";
import type { SyncForm } from "./sync-form";
import { createTaskRequest, updateTaskRequest, publishTaskRequest } from "./sync-form";

const url = (suffix: string) =>
  YAK_OPS_API_PREFIX +
  "/projects/" +
  encodeURIComponent(requireActiveProjectCode()) +
  "/data-sync/tasks" +
  suffix;

export interface NativeTaskWrite {
  name: string;
  remark?: string;
  scope: DataSyncScope;
  definition: SyncForm;
}

export function previewNativeTask(value: NativeTaskWrite, signal?: AbortSignal) {
  return HttpUtils.postData<string>(
    url("/preview"),
    createTaskRequest(value.name, value.remark || "", value.definition, value.scope),
    { signal },
  );
}

export function createNativeTask(value: NativeTaskWrite, signal?: AbortSignal) {
  return HttpUtils.postData<TaskDefinitionRecord>(
    url(""),
    createTaskRequest(value.name, value.remark || "", value.definition, value.scope),
    { signal },
  );
}

export function updateNativeTask(
  taskCode: string,
  value: NativeTaskWrite,
  expectedRevision: number,
  parametersChanged: boolean,
  signal?: AbortSignal,
) {
  return HttpUtils.putData<TaskDefinitionRecord>(
    url("/" + encodeURIComponent(taskCode)),
    updateTaskRequest(
      value.name,
      value.remark || "",
      value.definition,
      value.scope,
      expectedRevision,
      parametersChanged,
    ),
    { signal },
  );
}

export function publishNativeTask(
  taskCode: string,
  version: number,
  expectedRevision: number,
  signal?: AbortSignal,
) {
  return HttpUtils.postData<TaskDefinitionRecord>(
    url("/" + encodeURIComponent(taskCode) + "/publish"),
    publishTaskRequest(version, expectedRevision),
    { signal },
  );
}
