import {
  listDataSourceCatalogChildren,
  listDataSourceCatalogColumns,
  listDataSourceColumns,
  pageDataSourceTables,
  getDataSourceCatalogObject,
  listDataSourceTableMetadata,
  type DataSourceCatalogTable,
} from "@/service/datasource";
import type { PipelineTable } from "@/service/data-sync/native-pipeline";

interface TableQuery {
  database: string;
  schema?: string;
  keyword: string;
  pageNo: number;
  pageSize: number;
}

export async function pageTables(
  dataSourceId: string,
  { database, schema, keyword, pageNo, pageSize }: TableQuery,
  signal: AbortSignal,
) {
  if (schema) {
    const page = await listDataSourceCatalogChildren(
      dataSourceId,
      {
        nodeType: "TABLE_GROUP",
        database,
        schema,
        keyword: keyword || undefined,
        pageNo,
        pageSize,
      },
      signal,
    );
    return {
      items: page.items
        .filter((item) => item.nodeType === "TABLE")
        .map((item) => ({
          database: item.path.database || database,
          schema: item.path.schema || schema,
          name: item.name,
          type: item.objectType || "TABLE",
          remarks: typeof item.metadata?.comment === "string" ? item.metadata.comment : undefined,
          primaryKeys: Array.isArray(item.metadata?.primaryKeys)
            ? item.metadata.primaryKeys.filter(
                (value): value is string => typeof value === "string",
              )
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
}

export function listColumns(
  id: string,
  { database, schema, table }: PipelineTable,
  signal: AbortSignal,
) {
  return schema
    ? listDataSourceCatalogColumns(
        id,
        { database, schema, objectName: table, objectType: "TABLE" },
        signal,
      )
    : listDataSourceColumns(id, { database, table }, signal);
}

export function selectedMetadata(
  id: string,
  database: string,
  tables: PipelineTable[],
  signal: AbortSignal,
): Promise<DataSourceCatalogTable[]> {
  if (!tables.some((table) => table.schema)) {
    return listDataSourceTableMetadata(
      id,
      database,
      tables.map((item) => item.table),
      signal,
    );
  }
  return Promise.all(
    tables.map(async ({ database, schema, table }) => {
      const object = await getDataSourceCatalogObject(
        id,
        { database, schema, objectName: table, objectType: "TABLE" },
        signal,
      );
      return {
        database,
        schema,
        name: table,
        remarks: object.comment || undefined,
        primaryKeys: object.primaryKeys || [],
      };
    }),
  );
}
