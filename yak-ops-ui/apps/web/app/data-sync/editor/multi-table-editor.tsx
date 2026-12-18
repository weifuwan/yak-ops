import { scopePaths } from "../routes";
import { useEffect, useState } from "react";
import { Alert, Button } from "@yak-ops/yak-ui";

import {
  addPipelineSourceTables,
} from "@/service/data-sync/native-pipeline";
import { catalogPath, tableKey } from "./connectors/catalog/table-catalog";
import { ContentSection } from "./content-layout";
import { DataSourceSection } from "./data-source-section";
import type { TaskEditorProps } from "./editor-types";
import { MultiTableMapping } from "./multi-table-mapping";
import { TableTransferPanel } from "./table-transfer-panel";
import { TaskEditorFrame } from "./task-editor-frame";
import { useSourceTables } from "./connectors/catalog/use-source-tables";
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
  const sourceCatalog = useSourceTables(editor, {
    keyword: sourceTableKeyword, pageNo: sourcePageNo, pageSize: sourcePageSize,
  });
  const catalogTables = sourceCatalog.tables.map(catalogPath);
  const { selectedTables } = sourceCatalog;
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
    setCatalogError("");
    editor.changeSource(value);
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
        editor.sinkDatasource,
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

    sourceCatalog.validateChunkKeys();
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
        newTaskPath={scopePaths.MULTI_TABLE}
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
          <div className="mb-3 text-sm">来源 Schema　{sourceCatalog.schema || "未配置"}</div>
        )}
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

        {sourceCatalog.error || catalogError ? (
          <Alert>
            {sourceCatalog.error || catalogError}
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
        showChunkKey={editor.sourceConnector.chunkKeyColumn}
        sink={editor.sinkDatasource}
        onChange={edit}
      />
    </TaskEditorFrame>
  );
}
