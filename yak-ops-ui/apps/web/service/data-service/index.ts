import { YAK_OPS_API_PREFIX } from "@/config/api";
import HttpUtils from "@/service/http/HttpUtils";
import type { PageInfo } from "@/service/http/page-info";
import { requireActiveProjectCode } from "@/service/workspace/project-scope";

import type {
  CreatedDataServiceKey,
  DataServiceAccessOverviewItem,
  DataServiceAlertEvent,
  DataServiceAlertEventQuery,
  DataServiceAlertRule,
  DataServiceAlertRulePayload,
  DataServiceApi,
  DataServiceApiPayload,
  DataServiceAuthMode,
  DataServiceConsumer,
  DataServiceConsumerAccessPayload,
  DataServiceConsumerPayload,
  DataServiceConsumerUsage,
  DataServiceDocumentation,
  DataServiceDocumentationPayload,
  DataServiceInvocationRecord,
  DataServiceIpAccessMode,
  DataServiceIpAccessPolicy,
  DataServiceIpAccessRule,
  DataServiceIpAccessRulePayload,
  DataServiceKey,
  DataServiceKeyPayload,
  DataServiceLogQuery,
  DataServiceMaskPolicy,
  DataServiceMaskPolicyPayload,
  DataServiceOverview,
  DataServiceQueryResult,
  DataServiceRuntimePolicyPayload,
  DataServiceRuntimeStatus,
  DataServiceSqlPrecheckResult,
  DataServiceVersion,
  DataServiceVersionDiff,
} from "./types";

export type * from "./types";

const qp = (params: Record<string, string | number | boolean | undefined | null>) => {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== "") {
      search.set(key, String(value));
    }
  }
  const value = search.toString();
  return value ? `?${value}` : "";
};

const apiUrl = (path: string) =>
  `${YAK_OPS_API_PREFIX}/projects/${encodeURIComponent(requireActiveProjectCode())}/data-service${path}`;

export const listDataServices = (
  params: {
    keyword?: string;
    enabled?: boolean;
    authMode?: string;
    directory?: string;
    pageNo?: number;
    pageSize?: number;
  } = {},
  signal?: AbortSignal,
): Promise<PageInfo<DataServiceApi>> =>
  HttpUtils.getData<PageInfo<DataServiceApi>>(apiUrl(qp(params)), { signal });

export const listDataServiceDirectories = (signal?: AbortSignal): Promise<string[]> =>
  HttpUtils.getData<string[]>(apiUrl("/directories"), { signal });

export const listDataServiceMaskPolicies = (
  signal?: AbortSignal,
): Promise<DataServiceMaskPolicy[]> =>
  HttpUtils.getData<DataServiceMaskPolicy[]>(apiUrl("/mask-policies"), { signal });

export const createDataServiceMaskPolicy = (
  payload: DataServiceMaskPolicyPayload,
): Promise<DataServiceMaskPolicy> =>
  HttpUtils.postData<DataServiceMaskPolicy>(apiUrl("/mask-policies"), payload);

export const updateDataServiceMaskPolicy = (
  id: number,
  payload: DataServiceMaskPolicyPayload,
): Promise<DataServiceMaskPolicy> =>
  HttpUtils.putData<DataServiceMaskPolicy>(apiUrl(`/mask-policies/${id}`), payload);

export const deleteDataServiceMaskPolicy = (id: number): Promise<boolean> =>
  HttpUtils.deleteData<boolean>(apiUrl(`/mask-policies/${id}`));

export const getDataService = (id: number, signal?: AbortSignal): Promise<DataServiceApi> =>
  HttpUtils.getData<DataServiceApi>(apiUrl(`/${id}`), { signal });

export const precheckDataServiceSql = (payload: {
  dataSourceId: number;
  sql: string;
}): Promise<DataServiceSqlPrecheckResult> =>
  HttpUtils.postData<DataServiceSqlPrecheckResult>(apiUrl("/precheck"), payload);

export const createDataService = (payload: DataServiceApiPayload): Promise<DataServiceApi> =>
  HttpUtils.postData<DataServiceApi>(apiUrl(""), payload);

export const updateDataService = (
  id: number,
  payload: DataServiceApiPayload,
): Promise<DataServiceApi> => HttpUtils.putData<DataServiceApi>(apiUrl(`/${id}`), payload);

export const deleteDataService = (id: number): Promise<boolean> =>
  HttpUtils.deleteData<boolean>(apiUrl(`/${id}`));

export const setDataServiceEnabled = (id: number, enabled: boolean): Promise<DataServiceApi> =>
  HttpUtils.putData<DataServiceApi>(apiUrl(`/${id}/enabled${qp({ enabled })}`), {});

export const getDataServiceDocumentation = (
  id: number,
  signal?: AbortSignal,
): Promise<DataServiceDocumentation> =>
  HttpUtils.getData<DataServiceDocumentation>(apiUrl(`/${id}/documentation`), { signal });

export const saveDataServiceDocumentation = (
  id: number,
  payload: DataServiceDocumentationPayload,
): Promise<DataServiceDocumentation> =>
  HttpUtils.putData<DataServiceDocumentation>(apiUrl(`/${id}/documentation`), payload);

export const getDataServiceOpenApi = (id: number): Promise<Record<string, unknown>> =>
  HttpUtils.getData<Record<string, unknown>>(apiUrl(`/${id}/openapi`));

export const listDataServiceVersions = (
  id: number,
  signal?: AbortSignal,
): Promise<DataServiceVersion[]> =>
  HttpUtils.getData<DataServiceVersion[]>(apiUrl(`/${id}/versions`), { signal });

export const getDataServiceVersion = (id: number, versionId: number): Promise<DataServiceVersion> =>
  HttpUtils.getData<DataServiceVersion>(apiUrl(`/${id}/versions/${versionId}`));

export const publishDataService = (id: number): Promise<DataServiceVersion> =>
  HttpUtils.postData<DataServiceVersion>(apiUrl(`/${id}/publish`), {});

export const rollbackDataServiceVersion = (
  id: number,
  versionId: number,
): Promise<DataServiceVersion> =>
  HttpUtils.postData<DataServiceVersion>(apiUrl(`/${id}/versions/${versionId}/rollback`), {});

export const offlineDataService = (id: number): Promise<boolean> =>
  HttpUtils.postData<boolean>(apiUrl(`/${id}/offline`), {});

export const onlineDataService = (id: number): Promise<boolean> =>
  HttpUtils.postData<boolean>(apiUrl(`/${id}/online`), {});

export const diffDataServiceVersions = (
  id: number,
  params: { fromVersionId?: number; toVersionId?: number } = {},
  signal?: AbortSignal,
): Promise<DataServiceVersionDiff[]> =>
  HttpUtils.getData<DataServiceVersionDiff[]>(apiUrl(`/${id}/versions/diff${qp(params)}`), {
    signal,
  });

export const getDataServiceRuntime = (id: number): Promise<DataServiceRuntimeStatus> =>
  HttpUtils.getData<DataServiceRuntimeStatus>(apiUrl(`/${id}/runtime`));

export const updateDataServiceRuntime = (
  id: number,
  payload: DataServiceRuntimePolicyPayload,
): Promise<DataServiceRuntimeStatus> =>
  HttpUtils.putData<DataServiceRuntimeStatus>(apiUrl(`/${id}/runtime`), payload);

export const testDataService = (
  id: number,
  parameters: Record<string, string>,
): Promise<DataServiceQueryResult> =>
  HttpUtils.postData<DataServiceQueryResult>(apiUrl(`/${id}/test`), parameters);

export const pageDataServiceLogs = (
  params: DataServiceLogQuery = {},
  signal?: AbortSignal,
): Promise<PageInfo<DataServiceInvocationRecord>> =>
  HttpUtils.getData<PageInfo<DataServiceInvocationRecord>>(
    apiUrl(
      `/logs${qp({
        apiId: params.apiId,
        consumerId: params.consumerId,
        callerType: params.callerType,
        success: params.success,
        keyword: params.keyword,
        minDurationMs: params.minDurationMs,
        startDate: params.startDate,
        endDate: params.endDate,
        pageNo: params.pageNo,
        pageSize: params.pageSize,
      })}`,
    ),
    { signal },
  );

export const listRecentDataServiceLogs = (
  params: { limit?: number } = {},
  signal?: AbortSignal,
): Promise<DataServiceInvocationRecord[]> =>
  HttpUtils.getData<DataServiceInvocationRecord[]>(apiUrl(`/logs/recent${qp(params)}`), { signal });

export const listDataServiceLogs = (
  id: number,
  params: { limit?: number } = {},
  signal?: AbortSignal,
): Promise<DataServiceInvocationRecord[]> =>
  HttpUtils.getData<DataServiceInvocationRecord[]>(apiUrl(`/${id}/logs${qp(params)}`), { signal });

export const getDataServiceOverview = (
  range: "24h" | "7d" | "30d",
  signal?: AbortSignal,
): Promise<DataServiceOverview> =>
  HttpUtils.getData<DataServiceOverview>(apiUrl(`/overview${qp({ range })}`), { signal });

export const getDataServiceMetrics = (
  id: number,
  range: "24h" | "7d" | "30d",
  signal?: AbortSignal,
): Promise<DataServiceOverview> =>
  HttpUtils.getData<DataServiceOverview>(apiUrl(`/${id}/metrics${qp({ range })}`), { signal });

export const listDataServiceAccessOverview = (
  signal?: AbortSignal,
): Promise<DataServiceAccessOverviewItem[]> =>
  HttpUtils.getData<DataServiceAccessOverviewItem[]>(apiUrl("/access-overview"), { signal });

export const setDataServiceAuthMode = (
  id: number,
  mode: DataServiceAuthMode,
): Promise<DataServiceAuthMode> =>
  HttpUtils.putData<DataServiceAuthMode>(apiUrl(`/${id}/auth-mode${qp({ mode })}`), {});

export const listDataServiceKeys = (id: number): Promise<DataServiceKey[]> =>
  HttpUtils.getData<DataServiceKey[]>(apiUrl(`/${id}/keys`));

export const createDataServiceKey = (
  id: number,
  payload: DataServiceKeyPayload,
): Promise<CreatedDataServiceKey> =>
  HttpUtils.postData<CreatedDataServiceKey>(apiUrl(`/${id}/keys`), payload);

export const updateDataServiceKey = (
  id: number,
  keyId: number,
  payload: DataServiceKeyPayload,
): Promise<DataServiceKey> =>
  HttpUtils.putData<DataServiceKey>(apiUrl(`/${id}/keys/${keyId}`), payload);

export const setDataServiceKeyEnabled = (
  id: number,
  keyId: number,
  enabled: boolean,
): Promise<DataServiceKey> =>
  HttpUtils.putData<DataServiceKey>(apiUrl(`/${id}/keys/${keyId}/enabled${qp({ enabled })}`), {});

export const rotateDataServiceKey = (id: number, keyId: number): Promise<CreatedDataServiceKey> =>
  HttpUtils.postData<CreatedDataServiceKey>(apiUrl(`/${id}/keys/${keyId}/rotate`), {});

export const deleteDataServiceKey = (id: number, keyId: number): Promise<boolean> =>
  HttpUtils.deleteData<boolean>(apiUrl(`/${id}/keys/${keyId}`));

export const getDataServiceIpAccess = (id: number): Promise<DataServiceIpAccessPolicy> =>
  HttpUtils.getData<DataServiceIpAccessPolicy>(apiUrl(`/${id}/ip-access`));

export const setDataServiceIpAccessMode = (
  id: number,
  mode: DataServiceIpAccessMode,
): Promise<DataServiceIpAccessPolicy> =>
  HttpUtils.putData<DataServiceIpAccessPolicy>(apiUrl(`/${id}/ip-access/mode${qp({ mode })}`), {});

export const createDataServiceIpAccessRule = (
  id: number,
  payload: DataServiceIpAccessRulePayload,
): Promise<DataServiceIpAccessRule> =>
  HttpUtils.postData<DataServiceIpAccessRule>(apiUrl(`/${id}/ip-access/rules`), payload);

export const updateDataServiceIpAccessRule = (
  id: number,
  ruleId: number,
  payload: DataServiceIpAccessRulePayload,
): Promise<DataServiceIpAccessRule> =>
  HttpUtils.putData<DataServiceIpAccessRule>(apiUrl(`/${id}/ip-access/rules/${ruleId}`), payload);

export const deleteDataServiceIpAccessRule = (id: number, ruleId: number): Promise<boolean> =>
  HttpUtils.deleteData<boolean>(apiUrl(`/${id}/ip-access/rules/${ruleId}`));

const consumerUrl = (path = "") => apiUrl(`/consumers${path}`);

export const listDataServiceConsumers = (signal?: AbortSignal): Promise<DataServiceConsumer[]> =>
  HttpUtils.getData<DataServiceConsumer[]>(consumerUrl(), { signal });

export const getDataServiceConsumer = (
  id: number,
  signal?: AbortSignal,
): Promise<DataServiceConsumer> =>
  HttpUtils.getData<DataServiceConsumer>(consumerUrl(`/${id}`), { signal });

export const getDataServiceConsumerUsage = (
  id: number,
  range: "24h" | "7d" | "30d",
  signal?: AbortSignal,
): Promise<DataServiceConsumerUsage> =>
  HttpUtils.getData<DataServiceConsumerUsage>(consumerUrl(`/${id}/usage${qp({ range })}`), {
    signal,
  });

export const createDataServiceConsumer = (
  payload: DataServiceConsumerPayload,
): Promise<DataServiceConsumer> => HttpUtils.postData<DataServiceConsumer>(consumerUrl(), payload);

export const updateDataServiceConsumer = (
  id: number,
  payload: DataServiceConsumerPayload,
): Promise<DataServiceConsumer> =>
  HttpUtils.putData<DataServiceConsumer>(consumerUrl(`/${id}`), payload);

export const deleteDataServiceConsumer = (id: number): Promise<boolean> =>
  HttpUtils.deleteData<boolean>(consumerUrl(`/${id}`));

export const updateDataServiceConsumerAccess = (
  id: number,
  payload: DataServiceConsumerAccessPayload,
): Promise<DataServiceConsumer> =>
  HttpUtils.putData<DataServiceConsumer>(consumerUrl(`/${id}/access`), payload);

export const listDataServiceConsumerKeys = (id: number): Promise<DataServiceKey[]> =>
  HttpUtils.getData<DataServiceKey[]>(consumerUrl(`/${id}/keys`));

export const createDataServiceConsumerKey = (
  id: number,
  payload: DataServiceKeyPayload,
): Promise<CreatedDataServiceKey> =>
  HttpUtils.postData<CreatedDataServiceKey>(consumerUrl(`/${id}/keys`), payload);

export const updateDataServiceConsumerKey = (
  id: number,
  keyId: number,
  payload: DataServiceKeyPayload,
): Promise<DataServiceKey> =>
  HttpUtils.putData<DataServiceKey>(consumerUrl(`/${id}/keys/${keyId}`), payload);

export const setDataServiceConsumerKeyEnabled = (
  id: number,
  keyId: number,
  enabled: boolean,
): Promise<DataServiceKey> =>
  HttpUtils.putData<DataServiceKey>(
    consumerUrl(`/${id}/keys/${keyId}/enabled${qp({ enabled })}`),
    {},
  );

export const rotateDataServiceConsumerKey = (
  id: number,
  keyId: number,
): Promise<CreatedDataServiceKey> =>
  HttpUtils.postData<CreatedDataServiceKey>(consumerUrl(`/${id}/keys/${keyId}/rotate`), {});

export const deleteDataServiceConsumerKey = (id: number, keyId: number): Promise<boolean> =>
  HttpUtils.deleteData<boolean>(consumerUrl(`/${id}/keys/${keyId}`));

export const getDataServiceConsumerIpAccess = (id: number): Promise<DataServiceIpAccessPolicy> =>
  HttpUtils.getData<DataServiceIpAccessPolicy>(consumerUrl(`/${id}/ip-access`));

export const setDataServiceConsumerIpAccessMode = (
  id: number,
  mode: DataServiceIpAccessMode,
): Promise<DataServiceIpAccessPolicy> =>
  HttpUtils.putData<DataServiceIpAccessPolicy>(
    consumerUrl(`/${id}/ip-access/mode${qp({ mode })}`),
    {},
  );

export const createDataServiceConsumerIpAccessRule = (
  id: number,
  payload: DataServiceIpAccessRulePayload,
): Promise<DataServiceIpAccessRule> =>
  HttpUtils.postData<DataServiceIpAccessRule>(consumerUrl(`/${id}/ip-access/rules`), payload);

export const updateDataServiceConsumerIpAccessRule = (
  id: number,
  ruleId: number,
  payload: DataServiceIpAccessRulePayload,
): Promise<DataServiceIpAccessRule> =>
  HttpUtils.putData<DataServiceIpAccessRule>(
    consumerUrl(`/${id}/ip-access/rules/${ruleId}`),
    payload,
  );

export const deleteDataServiceConsumerIpAccessRule = (
  id: number,
  ruleId: number,
): Promise<boolean> =>
  HttpUtils.deleteData<boolean>(consumerUrl(`/${id}/ip-access/rules/${ruleId}`));

export const listDataServiceAlertRules = (
  id: number,
  signal?: AbortSignal,
): Promise<DataServiceAlertRule[]> =>
  HttpUtils.getData<DataServiceAlertRule[]>(apiUrl(`/${id}/alert-rules`), { signal });

export const createDataServiceAlertRule = (
  id: number,
  payload: DataServiceAlertRulePayload,
): Promise<DataServiceAlertRule> =>
  HttpUtils.postData<DataServiceAlertRule>(apiUrl(`/${id}/alert-rules`), payload);

export const updateDataServiceAlertRule = (
  id: number,
  ruleId: number,
  payload: DataServiceAlertRulePayload,
): Promise<DataServiceAlertRule> =>
  HttpUtils.putData<DataServiceAlertRule>(apiUrl(`/${id}/alert-rules/${ruleId}`), payload);

export const deleteDataServiceAlertRule = (id: number, ruleId: number): Promise<boolean> =>
  HttpUtils.deleteData<boolean>(apiUrl(`/${id}/alert-rules/${ruleId}`));

export const pageDataServiceAlertEvents = (
  params: DataServiceAlertEventQuery = {},
  signal?: AbortSignal,
): Promise<PageInfo<DataServiceAlertEvent>> =>
  HttpUtils.getData<PageInfo<DataServiceAlertEvent>>(
    apiUrl(
      `/alert-events${qp({
        apiId: params.apiId,
        acknowledged: params.acknowledged,
        pageNo: params.pageNo,
        pageSize: params.pageSize,
      })}`,
    ),
    { signal },
  );

export const getDataServiceAlertUnreadCount = (
  apiId?: number,
  signal?: AbortSignal,
): Promise<number> =>
  HttpUtils.getData<number>(apiUrl(`/alert-events/unread-count${qp({ apiId })}`), { signal });

export const acknowledgeDataServiceAlertEvent = (eventId: number): Promise<boolean> =>
  HttpUtils.putData<boolean>(apiUrl(`/alert-events/${eventId}/acknowledge`), {});

export const acknowledgeAllDataServiceAlertEvents = (apiId?: number): Promise<number> =>
  HttpUtils.putData<number>(apiUrl(`/alert-events/acknowledge-all${qp({ apiId })}`), {});
