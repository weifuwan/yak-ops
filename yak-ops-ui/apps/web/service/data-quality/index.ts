import { YAK_OPS_API_PREFIX } from "@/config/api";
import HttpUtils from "@/service/http/HttpUtils";
import type { PageInfo } from "@/service/http/page-info";
import { requireActiveProjectCode } from "@/service/workspace/project-scope";

import type {
  DataQualityExecution,
  DataQualityExecutionListParams,
  DataQualityIssueHandlingPayload,
  DataQualityMonitor,
  DataQualityMonitorListParams,
  DataQualityMonitorPayload,
  DataQualityOverview,
  DataQualityOverviewParams,
  DataQualityRule,
  DataQualityRuleBatchGeneratePayload,
  DataQualityRuleBatchGenerateResult,
  DataQualityRuleExecution,
  DataQualityRuleListParams,
  DataQualityRulePayload,
  DataQualityRuleTemplate,
  DataQualityRunRecord,
  DataQualityRunRecordListParams,
  DataQualityTable,
  DataQualityTableListParams,
  DataQualityTag,
  DataQualityTagAssignmentPayload,
  DataQualityTagPayload,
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

/** Current project's Doris targets for successfully published models. */
export const listPublishedQualitySources = (signal?: AbortSignal) =>
  HttpUtils.getData<Array<{ id: number; name: string }>>(url("/datasources"), { signal });

export const listQualityTables = (
  params: DataQualityTableListParams,
  signal?: AbortSignal,
): Promise<PageInfo<DataQualityTable>> =>
  HttpUtils.getData<PageInfo<DataQualityTable>>(
    url(
      "/tables?" +
        qp(params as unknown as Record<string, string | number | boolean | undefined | null>),
    ),
    { signal },
  );

export const getQualityTable = (
  dimensionTableId: string,
  signal?: AbortSignal,
): Promise<DataQualityTable> =>
  HttpUtils.getData<DataQualityTable>(url("/tables/" + encodeURIComponent(dimensionTableId)), {
    signal,
  });

export const listQualityRuleTemplates = (
  signal?: AbortSignal,
): Promise<DataQualityRuleTemplate[]> =>
  HttpUtils.getData<DataQualityRuleTemplate[]>(url("/rule-templates"), { signal });

export const listQualityTags = (signal?: AbortSignal): Promise<DataQualityTag[]> =>
  HttpUtils.getData<DataQualityTag[]>(url("/tags"), { signal });

export const createQualityTag = (payload: DataQualityTagPayload): Promise<DataQualityTag> =>
  HttpUtils.postData<DataQualityTag>(url("/tags"), payload);

export const deleteQualityTag = (tagId: number): Promise<void> =>
  HttpUtils.deleteData<void>(url("/tags/" + encodeURIComponent(tagId)));

export const listQualityRules = (
  params: DataQualityRuleListParams,
  signal?: AbortSignal,
): Promise<PageInfo<DataQualityRule>> =>
  HttpUtils.getData<PageInfo<DataQualityRule>>(
    url(
      "/rules?" +
        qp(params as unknown as Record<string, string | number | boolean | undefined | null>),
    ),
    { signal },
  );

export const getQualityRule = (ruleId: number, signal?: AbortSignal): Promise<DataQualityRule> =>
  HttpUtils.getData<DataQualityRule>(url("/rules/" + encodeURIComponent(ruleId)), { signal });

export const createQualityRule = (payload: DataQualityRulePayload): Promise<DataQualityRule> =>
  HttpUtils.postData<DataQualityRule>(url("/rules"), payload);

export const updateQualityRule = (
  ruleId: number,
  payload: DataQualityRulePayload,
): Promise<DataQualityRule> =>
  HttpUtils.putData<DataQualityRule>(url("/rules/" + encodeURIComponent(ruleId)), payload);

export const deleteQualityRule = (ruleId: number): Promise<void> =>
  HttpUtils.deleteData<void>(url("/rules/" + encodeURIComponent(ruleId)));

export const updateQualityRuleStatus = (ids: number[], enabled: boolean): Promise<void> =>
  HttpUtils.postData<void>(url("/rules/batch-status"), { ids, enabled });

export const updateQualityRuleTags = (payload: DataQualityTagAssignmentPayload): Promise<void> =>
  HttpUtils.postData<void>(url("/rules/batch-tags"), payload);

export const updateQualityMonitorTags = (payload: DataQualityTagAssignmentPayload): Promise<void> =>
  HttpUtils.postData<void>(url("/monitors/batch-tags"), payload);

export const batchGenerateQualityRules = (
  payload: DataQualityRuleBatchGeneratePayload,
): Promise<DataQualityRuleBatchGenerateResult> =>
  HttpUtils.postData<DataQualityRuleBatchGenerateResult>(url("/rules/batch-generate"), payload);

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

export const deleteQualityMonitor = (monitorId: number): Promise<void> =>
  HttpUtils.deleteData<void>(url("/monitors/" + encodeURIComponent(monitorId)));

export const runQualityMonitor = (
  monitorId: number,
  businessDate?: string,
): Promise<DataQualityExecution> =>
  HttpUtils.postData<DataQualityExecution>(
    url(
      "/monitors/" +
        encodeURIComponent(monitorId) +
        "/run" +
        (businessDate ? "?" + qp({ businessDate }) : ""),
    ),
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

export const listQualityRuleExecutions = (
  params: DataQualityRunRecordListParams,
  signal?: AbortSignal,
): Promise<PageInfo<DataQualityRunRecord>> =>
  HttpUtils.getData<PageInfo<DataQualityRunRecord>>(
    url(
      "/rule-executions?" +
        qp(params as unknown as Record<string, string | number | boolean | undefined | null>),
    ),
    { signal },
  );

export const handleQualityIssue = (
  ruleExecutionId: number,
  payload: DataQualityIssueHandlingPayload,
): Promise<DataQualityRuleExecution> =>
  HttpUtils.postData<DataQualityRuleExecution>(
    url("/rule-executions/" + encodeURIComponent(ruleExecutionId) + "/handling"),
    payload,
  );

export const listQualityRuleHistory = (
  ruleId: number,
  params: { pageNo: number; pageSize: number; startTime?: string; endTime?: string },
  signal?: AbortSignal,
): Promise<PageInfo<DataQualityRunRecord>> =>
  HttpUtils.getData<PageInfo<DataQualityRunRecord>>(
    url("/rules/" + encodeURIComponent(ruleId) + "/executions?" + qp(params)),
    { signal },
  );

export const getQualityOverview = (
  params: DataQualityOverviewParams = {},
  signal?: AbortSignal,
): Promise<DataQualityOverview> =>
  HttpUtils.getData<DataQualityOverview>(
    url(
      "/overview?" +
        qp(params as unknown as Record<string, string | number | boolean | undefined | null>),
    ),
    { signal },
  );
const MAX_BATCH_PAGES = 50;

export const listAllQualityTables = async (
  params: Omit<DataQualityTableListParams, "pageNo" | "pageSize"> = {},
  signal?: AbortSignal,
): Promise<DataQualityTable[]> => {
  const first = await listQualityTables({ ...params, pageNo: 1, pageSize: 100 }, signal);
  const items = [...first.totalList];
  const lastPage = Math.min(first.totalPage, MAX_BATCH_PAGES);
  for (let pageNo = 2; pageNo <= lastPage; pageNo++) {
    if (signal?.aborted) break;
    const page = await listQualityTables({ ...params, pageNo, pageSize: 100 }, signal);
    items.push(...page.totalList);
  }
  return items;
};

export const listAllQualityRules = async (
  params: Omit<DataQualityRuleListParams, "pageNo" | "pageSize"> = {},
  signal?: AbortSignal,
): Promise<DataQualityRule[]> => {
  const first = await listQualityRules({ ...params, pageNo: 1, pageSize: 100 }, signal);
  const items = [...first.totalList];
  const lastPage = Math.min(first.totalPage, MAX_BATCH_PAGES);
  for (let pageNo = 2; pageNo <= lastPage; pageNo++) {
    if (signal?.aborted) break;
    const page = await listQualityRules({ ...params, pageNo, pageSize: 100 }, signal);
    items.push(...page.totalList);
  }
  return items;
};

export const listAllQualityMonitors = async (
  params: Omit<DataQualityMonitorListParams, "pageNo" | "pageSize"> = {},
  signal?: AbortSignal,
): Promise<DataQualityMonitor[]> => {
  const first = await listQualityMonitors({ ...params, pageNo: 1, pageSize: 100 }, signal);
  const items = [...first.totalList];
  const lastPage = Math.min(first.totalPage, MAX_BATCH_PAGES);
  for (let pageNo = 2; pageNo <= lastPage; pageNo++) {
    if (signal?.aborted) break;
    const page = await listQualityMonitors({ ...params, pageNo, pageSize: 100 }, signal);
    items.push(...page.totalList);
  }
  return items;
};
