import { useQuery } from "@tanstack/react-query";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { usesSchema } from "@/service/data-sync/connectors/catalog";
import { sourceTables, chunkKeyColumn } from "@/service/data-sync/sync-form";
import type { useEditorSession } from "../../core/use-editor-session";
import { pageTables, selectedMetadata } from "./catalog";
import { catalogPath, tableKey, type DataSyncTablePath } from "./table-catalog";

type Editor = Pick<
  ReturnType<typeof useEditorSession>,
  "sourceId" | "sourceDatasource" | "source" | "definition"
>;

export function useSourceTables(
  { sourceId, sourceDatasource, source: sourceConnector, definition }: Editor,
  {
    keyword,
    pageNo,
    pageSize,
    single = false,
  }: { keyword: string; pageNo: number; pageSize: number; single?: boolean },
) {
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const database = sourceDatasource?.database || "";
  const schemaAware =
    usesSchema(sourceDatasource?.dbType, sourceConnector?.schemaTypes) ||
    (!sourceConnector?.schemaTypes && Boolean(sourceDatasource?.schema));
  const schema = schemaAware ? sourceDatasource?.schema?.trim() : undefined;
  const enabled = Boolean(
    currentUser?.id && currentWorkspace?.id && sourceId && database && (!schemaAware || schema),
  );
  const key = [currentUser?.id, currentWorkspace?.id, sourceId, database, schema];
  const tablesQuery = useQuery({
    queryKey: ["data-sync-catalog", ...key, keyword, pageNo, pageSize],
    queryFn: ({ signal }) =>
      pageTables(sourceId, { database, schema, keyword, pageNo, pageSize }, signal),
    enabled,
  });

  const sources = sourceTables(definition);
  // Multi-table mapping only needs extra metadata for connectors that can split by column.
  const loadSelected =
    enabled &&
    (single || sourceConnector?.chunkKeyColumn) &&
    sources.length > 0 &&
    (!schemaAware || sources.every((source) => source.schema));
  const selectedQuery = useQuery({
    queryKey: ["data-sync-selected-table-metadata", ...key, sources],
    queryFn: ({ signal }) => selectedMetadata(sourceId, database, sources, signal),
    enabled: loadSelected,
  });
  const identity = (path: DataSyncTablePath) => (schemaAware ? tableKey(path) : path.table);
  const tables = tablesQuery.data?.items ?? [];
  const metadata = new Map(
    [...tables, ...(selectedQuery.data ?? [])].map((table) => [
      identity(catalogPath(table)),
      table,
    ]),
  );
  const selectedTables = sources.map((source) => ({
    ...source,
    primaryKeys: metadata.get(identity(source))?.primaryKeys,
  }));

  function validateChunkKeys() {
    if (!sourceConnector?.chunkKeyColumn) return;
    for (const table of selectedTables) {
      if (table.primaryKeys?.length === 0 && !chunkKeyColumn(definition, table)) {
        throw new Error("来源表 " + table.table + " 无主键，请配置快照切分列");
      }
    }
  }

  return {
    tables,
    selectedTables,
    metadata,
    identity,
    validateChunkKeys,
    enabled,
    schema,
    schemaAware,
    total: tablesQuery.data?.total ?? 0,
    loading: tablesQuery.isLoading,
    error: tablesQuery.isError
      ? "Catalog 元数据加载失败"
      : selectedQuery.isError
        ? "来源表元数据加载失败"
        : "",
    refresh: () => {
      if (enabled) void tablesQuery.refetch();
      if (loadSelected) void selectedQuery.refetch();
    },
  };
}
