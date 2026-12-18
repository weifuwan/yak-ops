import { databaseScope, endpointNamespace, sourceTables } from "@/service/data-sync/native-pipeline";
import { OfflineDatabase } from "./offline-database";
import { RealtimeDatabase } from "./realtime-database";
import { ContentSection } from "../../layout/content-layout";
import { TaskEditorFrame } from "../../layout/task-editor-frame";
import { useTaskEditorController } from "../../use-task-editor-controller";
import type { TaskEditorProps } from "../../editor-types";
const ANCHORS = [
  { id: "datasource", label: "数据源" },
  { id: "source", label: "同步范围" },
  { id: "target", label: "目标映射" },
];

export function DatabaseTaskEditor(props: TaskEditorProps) {
  const editor = useTaskEditorController(props, "DATABASE");
  const offline = editor.mode.database === "fixed";
  const source = editor.sourceDatasource;
  const scope = databaseScope(editor.definition.source.tables);
  const targetPattern = editor.definition.route[0]?.["sink-table"] || "";
  const targetLabel = targetPattern
    .replace("$1", "<schema>")
    .replace("$2", "<table>")
    .replace("<>", "<table>");
  const validateDatabase = () => {
    if (!editor.sourceDatasource?.database || !editor.sinkDatasource?.database) {
      throw new Error("整库同步必须配置来源数据库和目标数据库");
    }
    if (offline && !sourceTables(editor.definition).length) {
      throw new Error("尚未获取离线整库的固定表清单，请先获取表清单");
    }
  };

  return (
    <TaskEditorFrame
      editor={editor}
      anchorItems={ANCHORS}
      onSourceChange={editor.changeSource}
      validate={validateDatabase}
    >
      <ContentSection id="source" title="同步范围">
        {offline ? (
          <OfflineDatabase key={editor.sourceId} editor={editor} />
        ) : (
          <RealtimeDatabase key={editor.sourceId} editor={editor} />
        )}
      </ContentSection>

      <ContentSection id="target" title="目标映射">
        <div className="rounded-sm border border-[var(--yak-components-panel-border)] bg-white px-4 py-4">
          <div className="text-xs text-[var(--yak-components-muted-text)]">
            {offline ? "离线固定表映射" : "实时整库路由"}
          </div>
          <div className="mt-1 font-mono text-sm font-medium text-[var(--yak-components-field-label)]">
            {offline
              ? (endpointNamespace(source) || "-") +
                ".* → " +
                (endpointNamespace(editor.sinkDatasource) || "-") +
                ".*"
              : (scope?.namespace || "-") +
                (scope?.legacy ? ".<schema>" : "") +
                ".<table> → " +
                (targetLabel || "-")}
          </div>
        </div>
      </ContentSection>
    </TaskEditorFrame>
  );
}
