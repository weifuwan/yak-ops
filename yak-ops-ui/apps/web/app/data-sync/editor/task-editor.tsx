import { pipelineScope } from "@/service/data-sync/native-pipeline";
import { DatabaseTaskEditor } from "./scopes/database";
import { MultiTableTaskEditor } from "./scopes/multi-table";
import { SingleTableTaskEditor } from "./scopes/single-table";
import type { TaskEditorProps } from "./core/editor-types";

export function TaskEditor(props: TaskEditorProps) {
  const definition = props.initialDefinition || props.initialDraft!.definition;
  const scope =
    props.initialDraft?.scope || props.initialTask?.parameters?.scope || pipelineScope(definition);

  const Editor = editors[scope];
  return <Editor {...props} />;
}

const editors = {
  DATABASE: DatabaseTaskEditor,
  MULTI_TABLE: MultiTableTaskEditor,
  SINGLE_TABLE: SingleTableTaskEditor,
};
