import { useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Button } from "@yak-ops/yak-ui";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { listAllDataSourceTables } from "@/service/datasource";
import {
  endpointNamespace,
  setPipelineDatabaseTables,
  sourceTables,
} from "@/service/data-sync/native-pipeline";
import type { TaskEditorController } from "../../use-task-editor-controller";
import { tableKey, tablePathLabel } from "../../connectors/catalog/table-catalog";
export function OfflineDatabase({ editor }: { editor: TaskEditorController }) {
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const source = editor.sourceDatasource;
  const selectedTables = sourceTables(editor.definition);
  const [replaceTableList, setReplaceTableList] = useState(!editor.definition.source.tables);
  const tablesQuery = useQuery({
    queryKey: [
      "data-sync-offline-database-tables",
      currentUser?.id,
      currentWorkspace?.id,
      editor.sourceId,
      source?.database,
      source?.schema,
    ],
    queryFn: ({ signal }) =>
      listAllDataSourceTables(
        editor.sourceId,
        editor.sourceDatasource!.database!,
        signal,
        200,
        source?.schema,
      ),
    enabled: replaceTableList && Boolean(editor.sourceId && endpointNamespace(source)),
  });

  useEffect(() => {
    if (
      editor.locked ||
      !replaceTableList ||
      !tablesQuery.isSuccess ||
      tablesQuery.isFetching ||
      !editor.sourceDatasource?.database ||
      !tablesQuery.data?.length
    ) {
      return;
    }
    const tables = tablesQuery.data.map((table) => ({
      database: table.database || editor.sourceDatasource!.database!,
      schema: table.schema,
      table: table.name,
    }));
    const next = setPipelineDatabaseTables(editor.definition, tables, editor.sinkDatasource);
    if (next.source.tables !== editor.definition.source.tables) editor.edit(next);
    setReplaceTableList(false);
  }, [
    editor.locked,
    replaceTableList,
    tablesQuery.isSuccess,
    tablesQuery.isFetching,
    tablesQuery.data,
    editor.sourceDatasource?.database,
    editor.sinkDatasource,
    editor.definition.source.tables,
    editor.edit,
  ]);

  return (
    <div className="space-y-3 rounded-sm border border-[var(--yak-components-panel-border)] bg-white p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <div className="text-sm font-medium text-[var(--yak-components-field-label)]">
            当前数据库表清单
          </div>
          <div className="mt-1 text-xs text-[var(--yak-components-muted-text)]">
            {selectedTables.length} 张表
          </div>
        </div>
        <Button
          size="sm"
          variant="secondary"
          isDisabled={!endpointNamespace(source) || tablesQuery.isFetching}
          onClick={() => {
            setReplaceTableList(true);
            void tablesQuery.refetch();
          }}
        >
          {tablesQuery.isFetching ? "正在获取" : "重新获取表清单"}
        </Button>
      </div>
      {tablesQuery.isError ? (
        <Alert>
          {tablesQuery.error instanceof Error ? tablesQuery.error.message : "获取数据库表清单失败"}
        </Alert>
      ) : null}
      {!selectedTables.length && tablesQuery.isFetching ? (
        <div className="text-xs text-[var(--yak-components-muted-text)]">
          正在读取数据库中的表...
        </div>
      ) : null}
      {!selectedTables.length &&
      !tablesQuery.isFetching &&
      editor.sourceId &&
      !tablesQuery.isError ? (
        <div className="text-xs text-[var(--yak-components-muted-text)]">暂无表</div>
      ) : null}
      {selectedTables.length ? (
        <div className="grid max-h-56 grid-cols-1 gap-x-6 gap-y-2 overflow-y-auto rounded-sm bg-[var(--yak-color-hover)] p-3 md:grid-cols-2">
          {selectedTables.map((table) => (
            <div
              key={tableKey(table)}
              className="truncate text-xs text-[var(--yak-components-field-label)]"
            >
              {tablePathLabel(table)}
            </div>
          ))}
        </div>
      ) : null}
    </div>
  );
}
