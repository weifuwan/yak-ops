import { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Button, Input } from "@yak-ops/yak-ui";

import {
  getDataSourceCatalogObject,
  listDataSourceTableMetadata,
} from "@/service/datasource";
import { normalizeDataSourceType } from "@/app/datasource/constants";
import {
  chunkKeyColumn,
  setPipelineChunkKeyColumn,
  setPipelineDatasource,
  sinkConnectorForDataSourceType,
  setPipelineSinkDatabase,
  setPipelineSourceTable,
  setPipelineTargetTableName,
  setPipelineTransformValue,
  sourceConnectorForDataSourceType,
  sourceTables,
  targetTableName,
  transformValue,
} from "@/service/data-sync/native-pipeline";
import { DataSyncSearchableSelect } from "../components/searchable-select";
import { catalogPath, tableKey } from "./table-catalog";
import { ContentField, ContentSection } from "./content-layout";
import { DataSourceSection } from "./data-source-section";
import type { TaskEditorProps } from "./editor-types";
import { FieldMappingSection } from "./field-mapping-section";
import { TaskEditorFrame } from "./task-editor-frame";
import { useCatalogOptions } from "./use-catalog-options";
import { useTaskEditorController } from "./use-task-editor-controller";

const ANCHORS = [
  { id: "datasource", label: "数据源" },
  { id: "source", label: "来源表" },
  { id: "target", label: "数据去向" },
  { id: "field-mapping", label: "去向字段映射" },
];

export function SingleTableTaskEditor(props: TaskEditorProps) {
  const editor = useTaskEditorController(props, "SINGLE_TABLE");
  const [sourceTableSearch, setSourceTableSearch] = useState("");
  const [sourceTableKeyword, setSourceTableKeyword] = useState("");
  const [sourceSchema, setSourceSchema] = useState(
    () => sourceTables(editor.definition)[0]?.schema || "",
  );

  const sources = sourceTables(editor.definition);
  const postgresSource = normalizeDataSourceType(editor.sourceDatasource?.dbType) === "POSTGRE_SQL";
  const selectedTableNames = useMemo(
    () => sources.map((source) => source.table),
    [editor.definition.source.tables],
  );

  const sourceCatalog = useCatalogOptions(
    editor.sourceId,
    editor.sourceDatasource?.database || "",
    sourceTableKeyword,
    1,
    100,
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

  const selectedMetadataQuery = useQuery({
    queryKey: [
      "data-sync-selected-table-metadata",
      editor.sourceId,
      editor.sourceDatasource?.database,
      sources.map((source) => [source.database, source.schema || "", source.table]),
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
            remarks: object.comment || undefined,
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
      (table) => [postgresSource ? tableKey(catalogPath(table)) : table.name, table],
    ),
  );

  const selectedSourceBase = sources[0];
  const selectedSource = selectedSourceBase
    ? {
        ...selectedSourceBase,
        primaryKeys: sourceMetadata.get(
          postgresSource ? tableKey(selectedSourceBase) : selectedSourceBase.table,
        )?.primaryKeys,
      }
    : undefined;

  const sourceTableOptions = useMemo(() => {
    const tables = new Map(
      [...sourceCatalog.tables, ...(selectedMetadataQuery.data ?? [])].map(
        (table) => [postgresSource ? tableKey(catalogPath(table)) : table.name, table],
      ),
    );
    return Array.from(tables.values()).map((table) => ({
      value: postgresSource ? tableKey(catalogPath(table)) : table.name,
      label: table.name,
      searchText: [table.name, table.schema, table.remarks].filter(Boolean).join(" "),
    }));
  }, [sourceCatalog.tables, selectedMetadataQuery.data, postgresSource]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setSourceTableKeyword(sourceTableSearch.trim());
    }, 300);
    return () => window.clearTimeout(timer);
  }, [sourceTableSearch]);

  const edit = (next: Parameters<typeof editor.edit>[0]) => {
    editor.edit(next);
  };

  const changeSource = (value: string) => {
    setSourceTableSearch("");
    setSourceTableKeyword("");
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

  const changeSourceTable = (tableValue: string) => {
    const database = editor.sourceDatasource?.database || "";
    if (!database) return;
    const selected = sourceCatalog.tables.find((table) =>
      postgresSource
        ? tableKey(catalogPath(table)) === tableValue
        : table.name === tableValue,
    );
    if (!selected) return;

    let next = setPipelineSourceTable(editor.definition, {
      database: selected.database || database,
      schema: selected.schema,
      table: selected.name,
    });
    next = setPipelineSinkDatabase(
      next,
      editor.sinkDatasource?.database || "",
      editor.sinkDatasource?.dbType,
    );
    edit(next);
  };

  const validateSingleTable = () => {
    if (!selectedSource) {
      throw new Error("请选择来源表");
    }
    if (
      editor.definition.source.type !== "jdbc" &&
      selectedSource.primaryKeys !== undefined &&
      selectedSource.primaryKeys.length === 0 &&
      !chunkKeyColumn(editor.definition, selectedSource)
    ) {
      throw new Error(
        "来源表 " + selectedSource.table + " 无主键，请配置快照切分列",
      );
    }
  };

  return (
    <TaskEditorFrame
      editor={editor}
      anchorItems={ANCHORS}
      onSave={(publish) => void editor.save(publish, validateSingleTable)}
      onPreview={() => void editor.preview(validateSingleTable)}
    >
      <DataSourceSection
        id={editor.task?.id}
        newTaskPath="/data-sync/new/single-table"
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
          <ContentField label="Schema" required>
            <DataSyncSearchableSelect
              value={sourceSchema || null}
              options={sourceCatalog.schemas.map((schema) => ({ value: schema, label: schema }))}
              placeholder={sourceCatalog.loading ? "正在加载 Schema" : "请选择 Schema"}
              disabled={!editor.sourceId || !sourceCatalog.schemas.length}
              onValueChange={(schema) => {
                setSourceSchema(schema);
                edit(setPipelineDatasource(editor.definition, "source", editor.sourceId));
              }}
            />
          </ContentField>
        ) : null}
        <ContentField label="表" required>
          <DataSyncSearchableSelect
            value={selectedSource
              ? postgresSource ? tableKey(selectedSource) : selectedSource.table
              : null}
            options={sourceTableOptions}
            placeholder={editor.sourceId ? "请选择来源表" : "请先选择来源数据源"}
            searchPlaceholder="搜索表名"
            emptyText={sourceCatalog.loading ? "正在加载表..." : "没有匹配的表"}
            disabled={!editor.sourceId || !editor.sourceDatasource?.database ||
              (postgresSource && !sourceSchema)}
            refreshing={sourceCatalog.loading}
            onRefresh={sourceCatalog.refresh}
            onSearchChange={setSourceTableSearch}
            onValueChange={changeSourceTable}
          />
        </ContentField>

        {sourceCatalog.error || selectedMetadataQuery.isError ? (
          <Alert>
            {sourceCatalog.error ||
              (selectedMetadataQuery.isError ? "来源表元数据加载失败" : "")}
            <Button
              variant="secondary"
              size="sm"
              onClick={() => {
                sourceCatalog.refresh();
                void selectedMetadataQuery.refetch();
              }}
            >
              刷新
            </Button>
          </Alert>
        ) : null}

        {selectedSource ? (
          <>
{editor.definition.source.type !== "jdbc" ? (
              <ContentField label="快照切分列">
                <Input
                  size="small"
                  variant="outlined"
                  value={chunkKeyColumn(editor.definition, selectedSource)}
                  placeholder={
                    selectedSource.primaryKeys?.length
                      ? "自动使用主键"
                      : "请输入切分列"
                  }
                  onChange={(event) =>
                    edit(
                      setPipelineChunkKeyColumn(
                        editor.definition,
                        selectedSource,
                        event.target.value,
                      ),
                    )
                  }
                />
              </ContentField>
            ) : (
              <div className="text-xs text-[var(--yak-components-muted-text)]">
                JDBC Source 使用自身的 Split 策略，无需配置 MySQL CDC 快照切分列。
              </div>
            )}


            <ContentField label="数据过滤" wide>
              <Input
                size="small"
                variant="outlined"
                value={transformValue(
                  editor.definition,
                  selectedSource,
                  "filter",
                )}
                placeholder="如 id > 0"
                onChange={(event) =>
                  edit(
                    setPipelineTransformValue(
                      editor.definition,
                      selectedSource,
                      "filter",
                      event.target.value,
                    ),
                  )
                }
              />
            </ContentField>
          </>
        ) : null}
      </ContentSection>

      <ContentSection id="target" title="数据去向">
        {selectedSource ? (
          <ContentField label="目标表" required>
            <Input
              size="small"
              variant="outlined"
              value={targetTableName(editor.definition, selectedSource)}
              placeholder={selectedSource.table}
              disabled={!editor.sinkDatasource?.database}
              onChange={(event) =>
                edit(
                  setPipelineTargetTableName(
                    editor.definition,
                    selectedSource,
                    editor.sinkDatasource?.database || "",
                    event.target.value,
                    editor.sinkDatasource?.dbType,
                  ),
                )
              }
            />
          </ContentField>
        ) : (
          <Alert>请先选择来源表</Alert>
        )}
      </ContentSection>

      {selectedSource ? (
        <FieldMappingSection
          definition={editor.definition}
          source={selectedSource}
          targetDatabase={editor.sinkDatasource?.database || ""}
          onChange={edit}
        />
      ) : (
        <ContentSection id="field-mapping" title="去向字段映射">
          <Alert>请先选择来源表并配置去向表</Alert>
        </ContentSection>
      )}
    </TaskEditorFrame>
  );
}
