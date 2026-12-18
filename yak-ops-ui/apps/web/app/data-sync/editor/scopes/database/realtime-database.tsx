import { useState } from "react";
import { Button } from "@yak-ops/yak-ui";
import {
  databaseExcludedTablePaths,
  databaseScope,
  setPipelineDatabaseExcludedTables,
} from "@/service/data-sync/native-pipeline";
import type { EditorSession } from "../../core/use-editor-session";
import { DatabaseExcludeTablesDialog } from "./database-exclude-tables-dialog";

export function RealtimeDatabase({ editor }: { editor: EditorSession }) {
  const [excludeDialogOpen, setExcludeDialogOpen] = useState(false);
  const excludedTablePaths = databaseExcludedTablePaths(editor.definition);
  const scope = databaseScope(editor.definition.source.tables);
  return (
    <>
      <div className="space-y-3">
        <div className="rounded-sm border border-[var(--yak-components-panel-border)] bg-white px-4 py-3">
          <div className="text-xs text-[var(--yak-components-muted-text)]">来源范围</div>
          <div className="mt-1 text-sm font-medium text-[var(--yak-components-field-label)]">
            {scope
              ? scope.namespace + (scope.legacy ? " 下所有 Schema 的表" : " 下的全部表")
              : "请选择来源数据源"}
          </div>
        </div>
        {editor.source?.excludeTables && (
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
              isDisabled={!scope || !editor.sourceId}
              onClick={() => setExcludeDialogOpen(true)}
            >
              {excludedTablePaths.length ? "编辑排除表" : "选择排除表"}
            </Button>
          </div>
        )}
      </div>
      {excludeDialogOpen && editor.sourceId && editor.sourceDatasource?.database ? (
        <DatabaseExcludeTablesDialog
          key={editor.sourceId + ":" + editor.sourceDatasource.database}
          dataSourceId={editor.sourceId}
          database={scope?.database || editor.sourceDatasource.database}
          schema={scope?.schema}
          excludedPaths={excludedTablePaths}
          onCancel={() => setExcludeDialogOpen(false)}
          onConfirm={(paths) => {
            editor.edit(setPipelineDatabaseExcludedTables(editor.definition, paths, editor.source));
            setExcludeDialogOpen(false);
          }}
        />
      ) : null}
    </>
  );
}
