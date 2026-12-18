import { useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Button } from "@yak-ops/yak-ui";

import { listAllDataSourceTables, listDataSourceSchemas } from "@/service/datasource";
import { DataSyncSearchableSelect } from "../components/searchable-select";
import {
  databaseExcludedTablePaths,
  pipelineDatabaseRoute,
  postgresDatabaseSchema,
  setPipelineDatabaseExcludedTables,
  setPipelineDatabaseScope,
  setPipelineDatabaseTables,
  setPipelineDatasource,
  sourceConnectorForDataSourceType,
  sinkConnectorForDataSourceType,
  setPipelineSinkDatabase,
  sourceTables,
} from "@/service/data-sync/native-pipeline";
import { ContentSection } from "./content-layout";
import { DataSourceSection } from "./data-source-section";
import { TaskEditorFrame } from "./task-editor-frame";
import { useTaskEditorController } from "./use-task-editor-controller";
import type { TaskEditorProps } from "./editor-types";
import { tablePathLabel } from "./table-catalog";
import { DatabaseExcludeTablesDialog } from "./database-exclude-tables-dialog";

const ANCHORS = [
  { id: "datasource", label: "数据源" },
  { id: "source", label: "同步范围" },
  { id: "target", label: "目标映射" },
];

export function DatabaseTaskEditor(props: TaskEditorProps) {
  const editor = useTaskEditorController(props, "DATABASE");
  const offline = editor.definition.source.type === "jdbc";
  const [replaceTableList, setReplaceTableList] = useState(!editor.task);
  const [excludeDialogOpen, setExcludeDialogOpen] = useState(false);
  const excludedTablePaths = databaseExcludedTablePaths(editor.definition);
  const postgres = editor.definition.source.type === "postgres";
  const schema = postgresDatabaseSchema(editor.definition.source.tables);
  const targetPattern = editor.definition.route[0]?.["sink-table"] || "";
  const schemaEncoded = targetPattern.endsWith("_$1.$2");
  const selectSchema = postgres && !schemaEncoded && !targetPattern.endsWith(".$1.$2");
  const schemasQuery = useQuery({
    queryKey: ["data-sync-schemas", editor.sourceId, editor.sourceDatasource?.database],
    queryFn: ({ signal }) =>
      listDataSourceSchemas(editor.sourceId, editor.sourceDatasource?.database, signal),
    enabled: selectSchema && Boolean(editor.sourceId && editor.sourceDatasource?.database),
  });
  const schemas = new Set([schema || "public", ...(schemasQuery.data ?? [])]);
  const tablesQuery = useQuery({
    queryKey: [
      "data-sync-offline-database-tables",
      editor.sourceId,
      editor.sourceDatasource?.database,
    ],
    queryFn: ({ signal }) =>
      listAllDataSourceTables(
        editor.sourceId,
        editor.sourceDatasource!.database!,
        signal,
      ),
    enabled: offline && replaceTableList && Boolean(
      editor.sourceId && editor.sourceDatasource?.database,
    ),
  });

  useEffect(() => {
    if (
      !offline ||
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
    const next = setPipelineDatabaseTables(
      editor.definition,
      tables,
      editor.sinkDatasource?.database || "",
      editor.sinkDatasource?.dbType,
    );
    if (next.source.tables !== editor.definition.source.tables) {
      editor.edit(next);
    }
    setReplaceTableList(false);
  }, [
    offline,
    replaceTableList,
    tablesQuery.isSuccess,
    tablesQuery.isFetching,
    tablesQuery.data,
    editor.sourceDatasource?.database,
    editor.sinkDatasource?.database,
    editor.definition.source.tables,
    editor.edit,
  ]);

  const changeSource = (value: string) => {
    setExcludeDialogOpen(false);
    const source = editor.dataSources.find((item) => item.id === value);
    const sourceConnector = editor.definition.source.type === "jdbc"
      ? "jdbc"
      : sourceConnectorForDataSourceType(source?.dbType);
    let next = setPipelineDatasource(
      editor.definition, "source", value, undefined, sourceConnector,
    );
    if (offline) {
      setReplaceTableList(true);
    } else if (source?.database) {
      next = setPipelineDatabaseScope(
        next,
        source.database,
        editor.sinkDatasource?.database || "",
        sourceConnectorForDataSourceType(source.dbType),
        editor.sinkDatasource?.dbType,
      );
    }
    editor.edit(next);
  };

  const changeSink = (value: string) => {
    const target = editor.dataSources.find((item) => item.id === value);
    let next = setPipelineDatasource(
      editor.definition,
      "sink",
      value,
      sinkConnectorForDataSourceType(target?.dbType),
    );
    if (target?.database) {
      next = setPipelineSinkDatabase(next, target.database, target.dbType);
    }
    editor.edit(next);
  };

  const selectedTables = sourceTables(editor.definition);
  const validateDatabase = () => {
    if (!editor.sourceDatasource?.database || !editor.sinkDatasource?.database) {
      throw new Error("整库同步必须配置来源数据库和目标数据库");
    }
    if (offline) {
      if (!selectedTables.length) {
        throw new Error("尚未获取离线整库的固定表清单，请先获取表清单");
      }
      if (selectedTables.length !== editor.definition.route.length) {
        throw new Error("离线整库的来源表与目标映射数量不一致");
      }
      return;
    }
    if (!pipelineDatabaseRoute(editor.definition)) {
      throw new Error("实时整库同步必须配置有效的数据库匹配规则");
    }
  };

  return (
    <>
    <TaskEditorFrame
      editor={editor}
      anchorItems={ANCHORS}
      onSave={(publish) => void editor.save(publish, validateDatabase)}
      onPreview={() => void editor.preview(validateDatabase)}
    >
      <DataSourceSection
        id={editor.task?.id}
        newTaskPath="/data-sync/new/database"
        sourceType={editor.sourceType}
        targetType={editor.sinkType}
        sourceDataSources={editor.sourceDataSources}
        targetDataSources={editor.targetDataSources}
        sourceDataSourceId={editor.sourceId}
        targetDataSourceId={editor.sinkId}
        loading={editor.dataSourcesLoading}
        onRefresh={editor.loadDataSources}
        onSourceChange={changeSource}
        onTargetChange={changeSink}
      />

      <ContentSection id="source" title="同步范围">
        {offline ? (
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
                isDisabled={!editor.sourceId || !editor.sourceDatasource?.database || tablesQuery.isFetching}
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
              <div className="text-xs text-[var(--yak-components-muted-text)]">正在读取数据库中的表...</div>
            ) : null}
            {!selectedTables.length && !tablesQuery.isFetching && editor.sourceId && !tablesQuery.isError ? (
              <div className="text-xs text-[var(--yak-components-muted-text)]">暂无表</div>
            ) : null}
            {selectedTables.length ? (
              <div className="grid max-h-56 grid-cols-1 gap-x-6 gap-y-2 overflow-y-auto rounded-sm bg-[var(--yak-color-hover)] p-3 md:grid-cols-2">
                {selectedTables.map((table) => (
                  <div key={table.database + "." + table.table} className="truncate text-xs text-[var(--yak-components-field-label)]">
                    {tablePathLabel(table)}
                  </div>
                ))}
              </div>
            ) : null}
          </div>
        ) : (
          <div className="space-y-3">
            <div className={selectSchema ? "grid grid-cols-1 gap-3 md:grid-cols-3" : "grid grid-cols-1 gap-3 md:grid-cols-2"}>
              <div className="rounded-sm border border-[var(--yak-components-panel-border)] bg-white px-4 py-3">
                <div className="text-xs text-[var(--yak-components-muted-text)]">来源数据库</div>
                <div className="mt-1 text-sm font-medium text-[var(--yak-components-field-label)]">
                  {editor.sourceDatasource?.database || "-"}
                </div>
              </div>
              {selectSchema && (
                <div className="rounded-sm border border-[var(--yak-components-panel-border)] bg-white px-4 py-3">
                  <div className="mb-1 text-xs text-[var(--yak-components-muted-text)]">来源 Schema</div>
                  <DataSyncSearchableSelect
                    ariaLabel="来源 Schema"
                    placeholder="选择 Schema"
                    value={schema || null}
                    options={Array.from(schemas).filter((name) => /^[A-Za-z0-9_-]+$/.test(name))
                      .map((name) => ({ value: name, label: name }))}
                    disabled={!editor.sourceDatasource?.database}
                    refreshing={schemasQuery.isFetching}
                    onRefresh={async () => { await schemasQuery.refetch(); }}
                    onValueChange={(value) => {
                      if (!editor.sourceDatasource?.database || value === schema) return;
                      editor.edit(setPipelineDatabaseScope(
                        editor.definition, editor.sourceDatasource.database,
                        editor.sinkDatasource?.database || "", "postgres", editor.sinkDatasource?.dbType, value,
                      ));
                    }}
                  />
                  {schemasQuery.isError && <div className="mt-1 text-xs text-red-600">Schema 加载失败，请刷新重试</div>}
                </div>
              )}
              <div className="rounded-sm border border-[var(--yak-components-panel-border)] bg-white px-4 py-3">
                <div className="text-xs text-[var(--yak-components-muted-text)]">表匹配</div>
                <div className="mt-1 font-mono text-sm text-[var(--yak-components-field-label)]">
                  {editor.definition.source.tables || "-"}
                </div>
              </div>
            </div>
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-sm border border-[var(--yak-components-panel-border)] bg-white px-4 py-3">
              <div className="min-w-0">
                <div className="text-xs text-[var(--yak-components-muted-text)]">排除表</div>
                <div className="mt-1 text-sm text-[var(--yak-components-field-label)]">
                  {excludedTablePaths.length ? `已排除 ${excludedTablePaths.length} 张表` : "未设置"}
                </div>
              </div>
              <Button
                size="sm"
                variant="secondary"
                isDisabled={!editor.sourceId || !editor.sourceDatasource?.database}
                onClick={() => setExcludeDialogOpen(true)}
              >
                {excludedTablePaths.length ? "编辑排除表" : "选择排除表"}
              </Button>
            </div>
          </div>
        )}
      </ContentSection>

      <ContentSection id="target" title="目标映射">
        <div className="rounded-sm border border-[var(--yak-components-panel-border)] bg-white px-4 py-4">
          <div className="text-xs text-[var(--yak-components-muted-text)]">
            {offline ? "离线固定表映射" : "实时整库路由"}
          </div>
          <div className="mt-1 font-mono text-sm font-medium text-[var(--yak-components-field-label)]">
            {postgres
              ? (editor.sourceDatasource?.database || "-") + "." + (schema || "<schema>") + ".<table> → " +
                (targetPattern.replace("$1", "<schema>").replace("$2", "<table>").replace("<>", "<table>") || "-")
              : selectedTables.some((table) => table.schema)
              ? (editor.sourceDatasource?.database || "-") + ".<schema>.<table> → " +
                (editor.sinkDatasource?.database || "-") + "_<schema>.<table>"
              : (editor.sourceDatasource?.database || "-") + ".* → " +
                (editor.sinkDatasource?.database || "-") + ".*"}
          </div>
        </div>
      </ContentSection>
    </TaskEditorFrame>
    {excludeDialogOpen && !offline && editor.sourceId && editor.sourceDatasource?.database ? (
      <DatabaseExcludeTablesDialog
        key={editor.sourceId + ":" + editor.sourceDatasource.database}
        dataSourceId={editor.sourceId}
        database={editor.sourceDatasource.database}
          schema={schema}
        excludedPaths={excludedTablePaths}
        onCancel={() => setExcludeDialogOpen(false)}
        onConfirm={(paths) => {
          editor.edit(setPipelineDatabaseExcludedTables(editor.definition, paths));
          setExcludeDialogOpen(false);
        }}
      />
    ) : null}
    </>
  );
}
