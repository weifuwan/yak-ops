import { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Button } from "@yak-ops/yak-ui";
import { DataSyncSearchableSelect } from "../components/searchable-select";

import {
  getDataSourceCatalogObject,
  listDataSourceTableMetadata,
} from "@/service/datasource";
import { normalizeDataSourceType } from "@/app/datasource/constants";
import {
  addPipelineSourceTables,
  chunkKeyColumn,
  setPipelineDatasource,
  sinkConnectorForDataSourceType,
  setPipelineSinkDatabase,
  sourceConnectorForDataSourceType,
  sourceTables,
} from "@/service/data-sync/native-pipeline";
import { catalogPath, tableKey } from "./table-catalog";
import { ContentSection } from "./content-layout";
import { DataSourceSection } from "./data-source-section";
import type { TaskEditorProps } from "./editor-types";
import { MultiTableMapping } from "./multi-table-mapping";
import { TableTransferPanel } from "./table-transfer-panel";
import { TaskEditorFrame } from "./task-editor-frame";
import { useCatalogOptions } from "./use-catalog-options";
import { useTaskEditorController } from "./use-task-editor-controller";

const ANCHORS = [
  { id: "datasource", label: "数据源" },
  { id: "source", label: "来源表" },
  { id: "target", label: "目标映射" },
];

export function MultiTableTaskEditor(props: TaskEditorProps) {
  const editor = useTaskEditorController(props, "MULTI_TABLE");
  const [catalogError, setCatalogError] = useState("");
  const [sourceTableFilter, setSourceTableFilter] = useState("");
  const [sourceTableKeyword, setSourceTableKeyword] = useState("");
  const [sourcePageNo, setSourcePageNo] = useState(1);
  const [sourcePageSize, setSourcePageSize] = useState(100);
  const [sourceChecked, setSourceChecked] = useState<string[]>([]);
  const [sourceSchema, setSourceSchema] = useState(
    () => sourceTables(editor.definition)[0]?.schema || "",
  );

  const sources = sourceTables(editor.definition);
  const postgresSource = normalizeDataSourceType(editor.sourceDatasource?.dbType) === "POSTGRE_SQL";
  const sourceCatalog = useCatalogOptions(
    editor.sourceId,
    editor.sourceDatasource?.database || "",
    sourceTableKeyword,
    sourcePageNo,
    sourcePageSize,
    Boolean(editor.sourceId),
    editor.sourceDatasource?.dbType,
    sourceSchema,
  );

  useEffect(() => {
    if (!postgresSource || sourceSchema || !sourceCatalog.schemas.length) return;
    const preferredSchema = editor.sourceDatasource?.schema;
    setSourceSchema(
      preferredSchema && sourceCatalog.schemas.includes(preferredSchema)
        ? preferredSchema
        : sourceCatalog.schemas.includes("public") ? "public" : sourceCatalog.schemas[0],
    );
  }, [postgresSource, sourceSchema, sourceCatalog.schemas, editor.sourceDatasource?.schema]);

  const selectedTableNames = useMemo(
    () => sources.map((source) => source.table).sort(),
    [editor.definition.source.tables],
  );

  const selectedMetadataQuery = useQuery({
    queryKey: [
      "data-sync-selected-table-metadata",
      editor.sourceId,
      editor.sourceDatasource?.database,
      sources.map((source) => [source.database, source.schema || "", source.table]).sort(),
    ],
    queryFn: async ({ signal }) => {
      if (postgresSource) {
        return Promise.all(sources.map(async (source) => {
          const object = await getDataSourceCatalogObject(editor.sourceId, {
            database: source.database,
            schema: source.schema,
            objectName: source.table,
            objectType: "TABLE",
          }, signal);
          return {
            database: source.database,
            schema: source.schema,
            name: source.table,
            primaryKeys: object.primaryKeys || [],
          };
        }));
      }
      return listDataSourceTableMetadata(
        editor.sourceId,
        editor.sourceDatasource?.database || "",
        selectedTableNames,
        signal,
      );
    },
    enabled: Boolean(
      editor.sourceId &&
        editor.sourceDatasource?.database &&
        sources.length &&
        (!postgresSource || sources.every((source) => source.schema)),
    ),
  });

  const sourceMetadata = new Map(
    [...sourceCatalog.tables, ...(selectedMetadataQuery.data ?? [])].map(
      (table) => [tableKey(catalogPath(table)), table],
    ),
  );
  const catalogTables = sourceCatalog.tables.map(catalogPath);
  const selectedTables = sources.map((source) => ({
    ...source,
    primaryKeys: sourceMetadata.get(tableKey(source))?.primaryKeys,
  }));
  const selectedTableKeys = new Set(selectedTables.map(tableKey));

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setSourceTableKeyword(sourceTableFilter.trim());
      setSourcePageNo(1);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [sourceTableFilter]);

  const edit = (next: Parameters<typeof editor.edit>[0]) => {
    editor.edit(next);
    setCatalogError("");
  };

  const changeSource = (value: string) => {
    setSourceTableFilter("");
    setSourceTableKeyword("");
    setSourcePageNo(1);
    setSourceChecked([]);
    setSourceSchema("");
    const source = editor.dataSources.find((item) => item.id === value);
    const sourceConnector = editor.definition.source.type === "jdbc"
      ? "jdbc"
      : sourceConnectorForDataSourceType(source?.dbType);
    edit(setPipelineDatasource(editor.definition, "source", value, undefined, sourceConnector));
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
    edit(next);
  };

  const addSelectedSources = () => {
    try {
      const selected = sourceCatalog.tables
        .filter((item) => sourceChecked.includes(tableKey(catalogPath(item))))
        .map((item) => {
          const location = catalogPath(item);
          return {
            database: location.database || editor.sourceDatasource?.database || "",
            schema: location.schema,
            table: location.table,
          };
        });

      if (!selected.length) return;

      const next = addPipelineSourceTables(
        editor.definition,
        selected,
        editor.sinkDatasource?.database || "",
        editor.sinkDatasource?.dbType,
      );
      edit(next);
      setSourceChecked([]);
    } catch (failure) {
      setCatalogError(
        failure instanceof Error ? failure.message : "来源表无效",
      );
    }
  };

  const validateMultiTable = () => {
    if (selectedTables.length < 2) {
      throw new Error("多表同步至少选择两张来源表");
    }

    for (const table of selectedTables) {
      if (
        editor.definition.source.type !== "jdbc" &&
        table.primaryKeys !== undefined &&
        table.primaryKeys.length === 0 &&
        !chunkKeyColumn(editor.definition, table)
      ) {
        throw new Error(
          "来源表 " + table.table + " 无主键，请配置快照切分列",
        );
      }
    }
  };

  return (
    <TaskEditorFrame
      editor={editor}
      anchorItems={ANCHORS}
      onSave={(publish) => void editor.save(publish, validateMultiTable)}
      onPreview={() => void editor.preview(validateMultiTable)}
    >
      <DataSourceSection
        id={editor.task?.id}
        newTaskPath="/data-sync/new/multi-table"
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

      <ContentSection id="source" title="来源表">
        {postgresSource ? (
          <div className="mb-3 max-w-sm">
            <label className="mb-1 block text-xs text-[var(--yak-components-field-label)]">Schema</label>
            <DataSyncSearchableSelect
              value={sourceSchema || null}
              options={sourceCatalog.schemas.map((schema) => ({ value: schema, label: schema }))}
              placeholder={sourceCatalog.loading ? "正在加载 Schema" : "请选择 Schema"}
              disabled={!editor.sourceId || !sourceCatalog.schemas.length}
              onValueChange={(schema) => {
                setSourceSchema(schema);
                setSourceChecked([]);
              }}
            />
          </div>
        ) : null}
        <div className="grid grid-cols-1 items-center gap-3 lg:grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)]">
          <TableTransferPanel
            title="来源库表"
            tables={catalogTables}
            checked={sourceChecked}
            onCheckedChange={setSourceChecked}
            filter={sourceTableFilter}
            onFilterChange={setSourceTableFilter}
            loading={sourceCatalog.loading}
            pageNo={sourcePageNo}
            pageSize={sourcePageSize}
            total={sourceCatalog.total}
            onPageChange={(pageNo, pageSize) => {
              setSourcePageNo(pageNo);
              setSourcePageSize(pageSize);
              setSourceChecked([]);
            }}
            onRefresh={sourceCatalog.refresh}
            disabled={(table) => selectedTableKeys.has(tableKey(table))}
          />
          <Button
            variant="secondary"
            size="sm"
            isDisabled={!sourceChecked.length || !editor.sourceId}
            onClick={addSelectedSources}
          >
            添加 →
          </Button>
          <TableTransferPanel
            title="已选来源表"
            tables={selectedTables}
            checked={[]}
            onCheckedChange={() => undefined}
            hideFilters
            selectable={false}
          />
        </div>

        {sourceCatalog.error ||
        selectedMetadataQuery.isError ||
        catalogError ? (
          <Alert>
            {sourceCatalog.error ||
              (selectedMetadataQuery.isError ? "主键元数据加载失败" : "") ||
              catalogError}
            <Button
              variant="secondary"
              size="sm"
              onClick={sourceCatalog.refresh}
            >
              刷新
            </Button>
          </Alert>
        ) : null}
      </ContentSection>

      <MultiTableMapping
        definition={editor.definition}
        sources={selectedTables}
        targetDatabase={editor.sinkDatasource?.database || ""}
        targetDatabaseType={editor.sinkDatasource?.dbType || ""}
        onChange={edit}
      />
    </TaskEditorFrame>
  );
}
