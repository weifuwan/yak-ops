import { YAK_OPS_API_PREFIX } from "@/config/api";
import HttpUtils from "@/service/http/HttpUtils";
import type { PageInfo } from "@/service/http/page-info";
import { requireActiveProjectCode } from "@/service/workspace/project-scope";

import type {
  DataQualityExecution,
  DataQualityExecutionListParams,
  DataQualityMonitor,
  DataQualityMonitorListParams,
  DataQualityMonitorPayload,
  DataQualityOverview,
  DataQualityRuleTemplate,
  DataQualityRuleTemplatePayload,
  DataQualityTable,
  DataQualityTaskParams,
  DataQualityTemplateFolder,
  DataQualityTemplateFolderPayload,
} from "./types";

export type * from "./types";

const qp = (params: Record<string, string | number | boolean | undefined | null>) => {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== "") {
      search.set(key, String(value));
    }
  }
  return search.toString();
};

const url = (path: string) =>
  YAK_OPS_API_PREFIX +
  "/projects/" +
  encodeURIComponent(requireActiveProjectCode()) +
  "/data-quality" +
  path;

const MAX_BATCH_PAGES = 50;

async function collectPages<T>(
  loadPage: (pageNo: number, signal?: AbortSignal) => Promise<PageInfo<T>>,
  signal?: AbortSignal,
): Promise<T[]> {
  const first = await loadPage(1, signal);
  const items = [...first.totalList];
  const lastPage = Math.min(first.totalPage, MAX_BATCH_PAGES);
  for (let pageNo = 2; pageNo <= lastPage; pageNo++) {
    if (signal?.aborted) break;
    const page = await loadPage(pageNo, signal);
    items.push(...page.totalList);
  }
  return items;
}

export const listQualityTables = (
  params: { pageNo: number; pageSize: number; keyword?: string },
  signal?: AbortSignal,
): Promise<PageInfo<DataQualityTable>> =>
  HttpUtils.getData<PageInfo<DataQualityTable>>(url("/tables?" + qp(params)), { signal });

export const getQualityTable = (
  dimensionTableId: string,
  signal?: AbortSignal,
): Promise<DataQualityTable> =>
  HttpUtils.getData<DataQualityTable>(url("/tables/" + encodeURIComponent(dimensionTableId)), {
    signal,
  });

export const listAllQualityTables = (signal?: AbortSignal): Promise<DataQualityTable[]> =>
  collectPages(
    (pageNo, pageSignal) => listQualityTables({ pageNo, pageSize: 200 }, pageSignal),
    signal,
  );

export const listQualityMonitors = (
  params: DataQualityMonitorListParams,
  signal?: AbortSignal,
): Promise<PageInfo<DataQualityMonitor>> =>
  HttpUtils.getData<PageInfo<DataQualityMonitor>>(
    url(
      "/monitors?" +
        qp(params as unknown as Record<string, string | number | boolean | undefined | null>),
    ),
    { signal },
  );

export const listAllQualityMonitors = (
  params: Omit<DataQualityMonitorListParams, "pageNo" | "pageSize"> = {},
  signal?: AbortSignal,
): Promise<DataQualityMonitor[]> =>
  collectPages(
    (pageNo, pageSignal) => listQualityMonitors({ ...params, pageNo, pageSize: 200 }, pageSignal),
    signal,
  );

export const getQualityMonitor = (
  monitorId: number,
  signal?: AbortSignal,
): Promise<DataQualityMonitor> =>
  HttpUtils.getData<DataQualityMonitor>(url("/monitors/" + encodeURIComponent(monitorId)), {
    signal,
  });

export const createQualityMonitor = (
  payload: DataQualityMonitorPayload,
): Promise<DataQualityMonitor> => HttpUtils.postData<DataQualityMonitor>(url("/monitors"), payload);

export const updateQualityMonitor = (
  monitorId: number,
  payload: DataQualityMonitorPayload,
): Promise<DataQualityMonitor> =>
  HttpUtils.putData<DataQualityMonitor>(url("/monitors/" + encodeURIComponent(monitorId)), payload);

export const enableQualityMonitor = (monitorId: number): Promise<DataQualityMonitor> =>
  HttpUtils.postData<DataQualityMonitor>(
    url("/monitors/" + encodeURIComponent(monitorId) + "/enable"),
  );

export const disableQualityMonitor = (monitorId: number): Promise<DataQualityMonitor> =>
  HttpUtils.postData<DataQualityMonitor>(
    url("/monitors/" + encodeURIComponent(monitorId) + "/disable"),
  );

export const runQualityMonitor = (monitorId: number): Promise<DataQualityExecution> =>
  HttpUtils.postData<DataQualityExecution>(
    url("/monitors/" + encodeURIComponent(monitorId) + "/run"),
  );

export const deleteQualityMonitor = (monitorId: number): Promise<void> =>
  HttpUtils.deleteData<void>(url("/monitors/" + encodeURIComponent(monitorId)));

export const getQualityMonitorTaskParams = (
  monitorId: number,
  signal?: AbortSignal,
): Promise<DataQualityTaskParams> =>
  HttpUtils.getData<DataQualityTaskParams>(
    url("/monitors/" + encodeURIComponent(monitorId) + "/task-params"),
    { signal },
  );

export const listQualityExecutions = (
  params: DataQualityExecutionListParams,
  signal?: AbortSignal,
): Promise<PageInfo<DataQualityExecution>> =>
  HttpUtils.getData<PageInfo<DataQualityExecution>>(
    url(
      "/executions?" +
        qp(params as unknown as Record<string, string | number | boolean | undefined | null>),
    ),
    { signal },
  );

export const getQualityExecution = (
  executionNo: string,
  signal?: AbortSignal,
): Promise<DataQualityExecution> =>
  HttpUtils.getData<DataQualityExecution>(url("/executions/" + encodeURIComponent(executionNo)), {
    signal,
  });

export const getQualityOverview = (signal?: AbortSignal): Promise<DataQualityOverview> =>
  HttpUtils.getData<DataQualityOverview>(url("/overview"), { signal });

export const listQualityTemplates = (
  params: { folderId?: number; keyword?: string; enabled?: boolean; unfiled?: boolean } = {},
  signal?: AbortSignal,
): Promise<DataQualityRuleTemplate[]> =>
  HttpUtils.getData<DataQualityRuleTemplate[]>(url("/templates?" + qp(params)), { signal });

export const createQualityTemplate = (
  payload: DataQualityRuleTemplatePayload,
): Promise<DataQualityRuleTemplate> =>
  HttpUtils.postData<DataQualityRuleTemplate>(url("/templates"), payload);

export const updateQualityTemplate = (
  templateId: number,
  payload: DataQualityRuleTemplatePayload,
): Promise<DataQualityRuleTemplate> =>
  HttpUtils.putData<DataQualityRuleTemplate>(
    url("/templates/" + encodeURIComponent(templateId)),
    payload,
  );

export const deleteQualityTemplate = (templateId: number): Promise<void> =>
  HttpUtils.deleteData<void>(url("/templates/" + encodeURIComponent(templateId)));

export const listQualityTemplateFolders = (
  signal?: AbortSignal,
): Promise<DataQualityTemplateFolder[]> =>
  HttpUtils.getData<DataQualityTemplateFolder[]>(url("/template-folders"), { signal });

export const createQualityTemplateFolder = (
  payload: DataQualityTemplateFolderPayload,
): Promise<DataQualityTemplateFolder> =>
  HttpUtils.postData<DataQualityTemplateFolder>(url("/template-folders"), payload);

export const updateQualityTemplateFolder = (
  folderId: number,
  payload: DataQualityTemplateFolderPayload,
): Promise<DataQualityTemplateFolder> =>
  HttpUtils.putData<DataQualityTemplateFolder>(
    url("/template-folders/" + encodeURIComponent(folderId)),
    payload,
  );

export const deleteQualityTemplateFolder = (folderId: number): Promise<void> =>
  HttpUtils.deleteData<void>(url("/template-folders/" + encodeURIComponent(folderId)));
