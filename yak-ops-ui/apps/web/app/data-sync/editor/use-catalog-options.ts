import { useQuery } from "@tanstack/react-query";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { normalizeDataSourceType } from "@/app/datasource/constants";
import {
  listDataSourceCatalogChildren,
  pageDataSourceTables,
  type DataSourceCatalogTable,
} from "@/service/datasource";

export interface CatalogOptions {
  tables: DataSourceCatalogTable[];
  total: number;
  loading: boolean;
  error: string;
  refresh: () => void;
}

export function useCatalogOptions(
  dataSourceId: string,
  database: string,
  keyword: string,
  pageNo: number,
  pageSize: number,
  active = true,
  dbType?: string,
  schema?: string,
): CatalogOptions {
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const postgres = normalizeDataSourceType(dbType) === "POSTGRE_SQL";
  const enabled = active && Boolean(
    currentUser?.id && currentWorkspace?.id && dataSourceId && database,
  );

  const tablesQuery = useQuery({
    queryKey: [
      "data-sync-catalog",
      currentUser?.id,
      currentWorkspace?.id,
      dataSourceId,
      database,
      postgres ? schema : "",
      keyword,
      pageNo,
      pageSize,
    ],
    queryFn: async ({ signal }) => {
      if (postgres) {
        if (!schema) return { items: [], total: 0 };
        const page = await listDataSourceCatalogChildren(dataSourceId, {
          nodeType: "TABLE_GROUP",
          database,
          schema,
          keyword: keyword || undefined,
          pageNo,
          pageSize,
        }, signal);
        return {
          items: page.items
            .filter((item) => item.nodeType === "TABLE")
            .map((item) => ({
              database: item.path.database || database,
              schema: item.path.schema || schema,
              name: item.name,
              type: item.objectType || "TABLE",
              remarks: typeof item.metadata?.comment === "string"
                ? item.metadata.comment
                : undefined,
              primaryKeys: Array.isArray(item.metadata?.primaryKeys)
                ? item.metadata.primaryKeys.filter((value): value is string => typeof value === "string")
                : [],
            })),
          total: page.total,
        };
      }
      const page = await pageDataSourceTables(
        dataSourceId,
        {
          database,
          keyword: keyword || undefined,
          limit: pageSize,
          offset: (pageNo - 1) * pageSize,
        },
        signal,
      );
      return { items: page.items, total: page.total };
    },
    enabled: enabled && (!postgres || Boolean(schema)),
  });

  return {
    tables: tablesQuery.data?.items ?? [],
    total: tablesQuery.data?.total ?? 0,
    loading: enabled && tablesQuery.isLoading,
    error: tablesQuery.isError ? "Catalog 元数据加载失败" : "",
    refresh: () => { void tablesQuery.refetch(); },
  };
}
