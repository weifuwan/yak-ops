import { YAK_OPS_API_PREFIX } from "@/config/api";
import { requireActiveProjectCode } from "@/service/workspace/project-scope";
import HttpUtils from "@/service/http/HttpUtils";
import type { PageInfo } from "@/service/http/page-info";
import { BizError } from "@/service/http/request";
import {
  fromBackendDataSource,
  toBackendConnectionTest,
  toBackendDataSource,
  toBackendType,
  type BackendDataSourceRecord,
} from "./adapter";
import type {
  DataSourceBatchConnectTestResult,
  DataSourceConnectTestPayload,
  DataSourceCatalogColumn,
  DataSourceCatalogQuery,
  DataSourceCatalogTable,
  DataSourceCatalogTablePath,
  CatalogCapabilities,
  CatalogChildrenPage,
  CatalogChildrenQuery,
  CatalogIndex,
  CatalogObject,
  CatalogPath,
  CatalogTreeNode,
  DataSourceDriverProperty,
  DataSourceOptionRules,
  DataSourceValidationError,
  DataSourceId,
  DataSourcePageParams,
  DataSourceRecord,
  DataSourceSavePayload,
  DataSourceTablePage,
  DataSourceTablePageQuery,
  DataSourcePreview,
  DataSourcePreviewQuery,
} from "./types";

export type * from "./types";
const GLOBAL_API = YAK_OPS_API_PREFIX + "/datasources";
const API = () =>
  YAK_OPS_API_PREFIX + "/projects/" + encodeURIComponent(requireActiveProjectCode()) + "/datasources";

type BackendOption = { label?: string; value?: string | number; disabled?: boolean };
const qs = (params: Record<string, string | number | undefined>) => {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== "") search.set(key, String(value));
  }
  return search.toString();
};

export const datasourceValidationErrors = (error: unknown): DataSourceValidationError[] => {
  if (!(error instanceof BizError) || !Array.isArray(error.response?.data)) return [];
  return error.response.data.filter(
    (issue): issue is DataSourceValidationError =>
      issue != null && typeof issue === "object" &&
      typeof issue.path === "string" && typeof issue.rule === "string",
  );
};

export async function listDataSources(
  params: DataSourcePageParams,
  signal?: AbortSignal,
): Promise<PageInfo<DataSourceRecord>> {
  const page = await HttpUtils.getData<PageInfo<BackendDataSourceRecord>>(
    API() + "?" + qs({
      pageNo: params.pageNo,
      pageSize: params.pageSize,
      searchVal: params.keyword,
      type: params.dbType ? toBackendType(params.dbType) : undefined,
    }),
    { signal },
  );
  return { ...page, totalList: page.totalList.map(fromBackendDataSource) };
}

export async function getDataSource(id: DataSourceId, signal?: AbortSignal): Promise<DataSourceRecord> {
  const raw = await HttpUtils.getData<BackendDataSourceRecord>(API() + "/" + encodeURIComponent(id), { signal });
  return fromBackendDataSource(raw);
}

/** Each datasource plugin decides whether it exposes connection property metadata. */
export const getDataSourceConnectionProperties = async (
  dbType: string,
): Promise<DataSourceDriverProperty[]> =>
  HttpUtils.getData<DataSourceDriverProperty[]>(
    GLOBAL_API + "/connection-properties?" + qs({ type: toBackendType(dbType) }),
  );

/** Driver choice is owned by the existing backend plugins, not a frontend dropdown. */
export const getDataSourceOptionRules = async (dbType: string): Promise<DataSourceOptionRules> => ({
  dbType,
  options: dbType === "MYSQL"
    ? [{ key: "driverId", type: "string", required: false, defaultValue: "AUTO",
         allowedValues: ["AUTO"], description: "使用后端已安装的 MySQL JDBC Driver" }]
    : [],
});

export async function createDataSource(payload: DataSourceSavePayload): Promise<void> {
  await HttpUtils.postData<unknown>(API(), toBackendDataSource(payload));
}

export async function updateDataSource(id: DataSourceId, payload: DataSourceSavePayload): Promise<void> {
  await HttpUtils.putData<unknown>(API() + "/" + encodeURIComponent(id), toBackendDataSource(payload));
}

export async function deleteDataSource(id: DataSourceId): Promise<void> {
  await HttpUtils.deleteData<boolean>(API() + "/" + encodeURIComponent(id));
}

/** Bound concurrency prevents a large selection from flooding the standalone server. */
async function processWithLimit<T>(
  items: readonly T[],
  worker: (item: T) => Promise<void>,
): Promise<Array<{ item: T; ok: boolean }>> {
  const output: Array<{ item: T; ok: boolean }> = new Array(items.length);
  let index = 0;
  await Promise.all(Array.from({ length: Math.min(items.length, 3) }, async () => {
    while (index < items.length) {
      const current = index++;
      try {
        await worker(items[current]);
        output[current] = { item: items[current], ok: true };
      } catch {
        output[current] = { item: items[current], ok: false };
      }
    }
  }));
  return output;
}

export async function batchDeleteDataSources(ids: readonly DataSourceId[]): Promise<void> {
  const outcomes = await processWithLimit(ids, deleteDataSource);
  const failed = outcomes.filter((item) => !item.ok).length;
  if (failed) throw new Error("批量删除部分失败：" + failed + "/" + ids.length + "，请刷新列表后重试");
}

export async function batchTestDataSourceConnections(
  ids: readonly DataSourceId[],
): Promise<DataSourceBatchConnectTestResult[]> {
  const outcomes = await processWithLimit(ids, async (id) => {
    await HttpUtils.getData<boolean>(API() + "/" + encodeURIComponent(id) + "/connect-test", {
      skipErrorHandler: true,
    });
  });
  return outcomes.map(({ item, ok }) => ({ dataSourceId: item, connected: ok }));
}

export const testDataSourceConnectionWithParams = (
  payload: DataSourceConnectTestPayload,
  signal?: AbortSignal,
): Promise<boolean> =>
  HttpUtils.postData<boolean>(
    GLOBAL_API + "/connect",
    toBackendConnectionTest(payload.dbType, payload.connectionParams),
    { signal },
  );

export const testSavedDataSourceConnection = (
  id: DataSourceId,
  signal?: AbortSignal,
): Promise<boolean> =>
  HttpUtils.getData<boolean>(
    API() + "/" + encodeURIComponent(id) + "/connect-test",
    { signal },
  );

const toOptions = (options: BackendOption[]) =>
  options.filter((option) => !option.disabled).map((option) => String(option.value ?? option.label ?? "")).filter(Boolean);

export const listDataSourceDatabases = async (id: DataSourceId): Promise<string[]> =>
  toOptions(await HttpUtils.getData<BackendOption[]>(API() + "/databases?" + qs({ datasourceId: id })));

export async function listDataSourceSchemas(
  id: DataSourceId, database?: string, signal?: AbortSignal,
): Promise<string[]> {
  if (!database) return [];
  const schemas: string[] = [];
  for (let pageNo = 1; ; pageNo += 1) {
    const page = await listDataSourceCatalogChildren(id, {
      nodeType: "DATABASE", database, pageNo, pageSize: 500,
    }, signal);
    for (const item of page.items) {
      if (item.nodeType === "SCHEMA") schemas.push(item.path.schema || item.name);
    }
    if (!page.hasMore || !page.items.length) return schemas;
  }
}

export const listDataSourceTables = async (
  id: DataSourceId, query: DataSourceCatalogQuery, signal?: AbortSignal,
): Promise<DataSourceCatalogTable[]> => {
  if (!query.database) return [];
  const page = await pageDataSourceTables(
    id,
    { ...query, offset: 0, limit: query.limit ?? 100 },
    signal,
  );
  return page.items;
};

export const listDataSourceColumns = async (
  id: DataSourceId, path: DataSourceCatalogTablePath, signal?: AbortSignal,
): Promise<DataSourceCatalogColumn[]> => {
  if (!path.database || !path.table) return [];
  return HttpUtils.getData<DataSourceCatalogColumn[]>(API() + "/tableColumns?" +
    qs({ datasourceId: id, database: path.database, tableName: path.table }), { signal });
};

export const pageDataSourceTables = async (
  id: DataSourceId, query: DataSourceTablePageQuery, signal?: AbortSignal,
): Promise<DataSourceTablePage> => {
  if (!query.database) return { items: [], total: 0, nextOffset: null };
  const offset = Math.max(0, query.offset ?? 0);
  const limit = Math.max(1, query.limit ?? 100);
  const pageNo = Math.floor(offset / limit) + 1;
  const page = await HttpUtils.getData<PageInfo<DataSourceCatalogTable>>(API() + "/tables?" +
    qs({
      datasourceId: id,
      database: query.database,
      keyword: query.keyword,
      pageNo,
      pageSize: limit,
    }), { signal });
  const items = page.totalList.map((table) => ({
    ...table,
    primaryKeys: table.primaryKeys ?? [],
    database: query.database,
    schema: query.schema,
  }));
  return {
    items,
    total: page.total,
    nextOffset: offset + items.length < page.total ? offset + limit : null,
  };
};

export async function listAllDataSourceTables(
  id: DataSourceId,
  database: string,
  signal?: AbortSignal,
  pageSize = 200,
  schema?: string,
): Promise<DataSourceCatalogTable[]> {
  if (!database) return [];
  if (schema) return listAllDataSourceCatalogTables(id, database, signal, pageSize, schema);
  try {
    const capabilities = await getDataSourceCatalogCapabilities(id, signal);
    if (capabilities.namespaceLevels.includes("SCHEMA")) {
      return listAllDataSourceCatalogTables(id, database, signal, pageSize);
    }
  } catch {
    // Older datasource plugins may expose only the legacy database/table endpoint.
  }
  const tables: DataSourceCatalogTable[] = [];
  let offset = 0;
  while (true) {
    const page = await pageDataSourceTables(
      id,
      { database, offset, limit: pageSize },
      signal,
    );
    tables.push(...page.items);
    if (page.nextOffset === null) return tables;
    if (page.nextOffset <= offset || page.items.length === 0) {
      throw new Error("无法完整读取数据库表清单，请刷新后重试");
    }
    offset = page.nextOffset;
  }
}

export async function listDataSourceTableMetadata(
  id: DataSourceId,
  database: string,
  tableNames: string[],
  signal?: AbortSignal,
): Promise<DataSourceCatalogTable[]> {
  if (!database || !tableNames.length) return [];
  const search = new URLSearchParams();
  search.set("datasourceId", id);
  search.set("database", database);
  tableNames.forEach((tableName) => search.append("tableName", tableName));
  const tables = await HttpUtils.getData<DataSourceCatalogTable[]>(
    API() + "/table-metadata?" + search.toString(),
    { signal },
  );
  return tables.map((table) => ({
    ...table,
    primaryKeys: table.primaryKeys ?? [],
    database,
  }));
}

export const previewDataSourceTable = async (
  _id: DataSourceId, _query: DataSourcePreviewQuery, _signal?: AbortSignal,
): Promise<DataSourcePreview> => {
  throw new Error("当前 Yak Ops 后端尚未提供数据预览接口");
};


const catalogAPI = (id: DataSourceId) => API() + "/" + encodeURIComponent(id) + "/catalog";

const catalogPathParams = (path: CatalogPath): Record<string, string | number | undefined> => ({
  catalog: path.catalog || undefined,
  database: path.database || undefined,
  schema: path.schema || undefined,
  objectName: path.objectName || undefined,
  objectType: path.objectType || undefined,
});

export const getDataSourceCatalogCapabilities = (
  id: DataSourceId,
  signal?: AbortSignal,
): Promise<CatalogCapabilities> =>
  HttpUtils.getData<CatalogCapabilities>(catalogAPI(id) + "/capabilities", { signal });

export const listDataSourceCatalogChildren = (
  id: DataSourceId,
  query: CatalogChildrenQuery,
  signal?: AbortSignal,
): Promise<CatalogChildrenPage> =>
  HttpUtils.getData<CatalogChildrenPage>(
    catalogAPI(id) + "/children?" + qs({
      ...catalogPathParams(query),
      nodeType: query.nodeType,
      keyword: query.keyword,
      pageNo: query.pageNo ?? 1,
      pageSize: query.pageSize ?? 100,
    }),
    { signal },
  );

export async function listAllDataSourceCatalogTables(
  id: DataSourceId,
  database: string,
  signal?: AbortSignal,
  pageSize = 200,
  selectedSchema?: string,
): Promise<DataSourceCatalogTable[]> {
  const schemas = selectedSchema ? [selectedSchema] : await listDataSourceSchemas(id, database, signal);
  const tables: DataSourceCatalogTable[] = [];
  for (const schema of schemas) {
    let pageNo = 1;
    while (true) {
      const page = await listDataSourceCatalogChildren(id, {
        nodeType: "TABLE_GROUP",
        database,
        schema,
        pageNo,
        pageSize,
      }, signal);
      tables.push(...page.items
        .filter((item) => item.nodeType === "TABLE")
        .map((item) => ({
          database: item.path.database || database,
          schema: item.path.schema || schema,
          name: item.name,
          type: item.objectType || "TABLE",
          remarks: typeof item.metadata?.comment === "string" ? item.metadata.comment : undefined,
          primaryKeys: Array.isArray(item.metadata?.primaryKeys)
            ? item.metadata.primaryKeys.filter((value): value is string => typeof value === "string")
            : [],
        })));
      if (!page.hasMore) break;
      pageNo += 1;
    }
  }
  return tables;
}

export const searchDataSourceCatalog = (
  id: DataSourceId,
  keyword: string,
  limit = 100,
  signal?: AbortSignal,
): Promise<CatalogTreeNode[]> =>
  HttpUtils.getData<CatalogTreeNode[]>(
    catalogAPI(id) + "/search?" + qs({ keyword, limit }),
    { signal },
  );

export const getDataSourceCatalogObject = (
  id: DataSourceId,
  path: CatalogPath,
  signal?: AbortSignal,
): Promise<CatalogObject> =>
  HttpUtils.getData<CatalogObject>(
    catalogAPI(id) + "/object?" + qs(catalogPathParams(path)),
    { signal },
  );

export const listDataSourceCatalogColumns = (
  id: DataSourceId,
  path: CatalogPath,
  signal?: AbortSignal,
): Promise<DataSourceCatalogColumn[]> =>
  HttpUtils.getData<DataSourceCatalogColumn[]>(
    catalogAPI(id) + "/columns?" + qs(catalogPathParams(path)),
    { signal },
  );

export const listDataSourceCatalogIndexes = (
  id: DataSourceId,
  path: CatalogPath,
  signal?: AbortSignal,
): Promise<CatalogIndex[]> =>
  HttpUtils.getData<CatalogIndex[]>(
    catalogAPI(id) + "/indexes?" + qs(catalogPathParams(path)),
    { signal },
  );
