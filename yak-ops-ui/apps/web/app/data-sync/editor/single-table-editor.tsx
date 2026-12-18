import { scopePaths } from "../routes";
import { useEffect, useState } from "react";
import { Alert, Button, Input } from "@yak-ops/yak-ui";

import {
  chunkKeyColumn,
  setPipelineChunkKeyColumn,
  setPipelineSinkDatabase,
  setPipelineSourceTable,
  setPipelineTargetTableName,
  setPipelineTransformValue,
  targetTableName,
  transformValue,
} from "@/service/data-sync/native-pipeline";
import { DataSyncSearchableSelect } from "../components/searchable-select";
import { ContentField, ContentSection } from "./content-layout";
import { DataSourceSection } from "./data-source-section";
import type { TaskEditorProps } from "./editor-types";
import { FieldMappingSection } from "./field-mapping-section";
import { TaskEditorFrame } from "./task-editor-frame";
import { useSourceTables } from "./connectors/catalog/use-source-tables";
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
  const sourceCatalog = useSourceTables(editor, {
    keyword: sourceTableKeyword, pageNo: 1, pageSize: 100, single: true,
  });
  const selectedSource = sourceCatalog.selectedTables[0];
  const sourceTableOptions = Array.from(sourceCatalog.metadata, ([value, table]) => ({
    value,
    label: table.name,
    searchText: [table.name, table.schema, table.remarks].filter(Boolean).join(" "),
  }));

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setSourceTableKeyword(sourceTableSearch.trim());
    }, 300);
    return () => window.clearTimeout(timer);
  }, [sourceTableSearch]);

  const edit = editor.edit;

  const changeSource = (value: string) => {
    setSourceTableSearch("");
    setSourceTableKeyword("");
    editor.changeSource(value);
  };

  const changeSourceTable = (tableValue: string) => {
    const database = editor.sourceDatasource?.database || "";
    if (!database) return;
    const selected = sourceCatalog.metadata.get(tableValue);
    if (!selected) return;

    let next = setPipelineSourceTable(editor.definition, {
      database: selected.database || database,
      schema: selected.schema,
      table: selected.name,
    });
    if (editor.sinkDatasource) next = setPipelineSinkDatabase(next, editor.sinkDatasource);
    edit(next);
  };

  const validateSingleTable = () => {
    if (!selectedSource) {
      throw new Error("请选择来源表");
    }
    sourceCatalog.validateChunkKeys();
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
        newTaskPath={scopePaths.SINGLE_TABLE}
        sourceType={editor.sourceType}
        targetType={editor.sinkType}
        sourceDataSources={editor.sourceDataSources}
        targetDataSources={editor.targetDataSources}
        sourceDataSourceId={editor.sourceId}
        targetDataSourceId={editor.sinkId}
        loading={editor.dataSourcesLoading}
        onRefresh={editor.loadDataSources}
        onSourceChange={changeSource}
        onTargetChange={editor.changeSink}
      />

      <ContentSection id="source" title="来源表">
        {sourceCatalog.schemaAware && (
          <ContentField label="Schema">
            <span>{selectedSource?.schema || sourceCatalog.schema || "未配置"}</span>
          </ContentField>
        )}
        <ContentField label="表" required>
          <DataSyncSearchableSelect
            value={selectedSource
              ? sourceCatalog.identity(selectedSource)
              : null}
            options={sourceTableOptions}
            placeholder={editor.sourceId ? "请选择来源表" : "请先选择来源数据源"}
            searchPlaceholder="搜索表名"
            emptyText={sourceCatalog.loading ? "正在加载表..." : "没有匹配的表"}
            disabled={!sourceCatalog.enabled}
            refreshing={sourceCatalog.loading}
            onRefresh={sourceCatalog.refresh}
            onSearchChange={setSourceTableSearch}
            onValueChange={changeSourceTable}
          />
        </ContentField>

        {sourceCatalog.error ? (
          <Alert>
            {sourceCatalog.error}
            <Button variant="secondary" size="sm" onClick={sourceCatalog.refresh}>
              刷新
            </Button>
          </Alert>
        ) : null}

        {selectedSource ? (
          <>
            {editor.sourceConnector.chunkKeyColumn ? (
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
            ) : null}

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
                    editor.sinkDatasource,
                    event.target.value,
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
