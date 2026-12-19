import { DatabaseTaskEditor } from "./scopes/database";
import { MultiTableTaskEditor } from "./scopes/multi-table";
import { SingleTableTaskEditor } from "./scopes/single-table";
import type { TaskEditorProps } from "./core/editor-types";

export function TaskEditor(props: TaskEditorProps) {
  const definition = props.initialDefinition || props.initialDraft!.definition;
  const scope =
    props.initialDraft?.scope ||
    props.initialTask?.parameters?.scope ||
    inferScope(definition.tables.length);

  const Editor = editors[scope];
  return <Editor {...props} />;
}

const editors = {
  DATABASE: DatabaseTaskEditor,
  MULTI_TABLE: MultiTableTaskEditor,
  SINGLE_TABLE: SingleTableTaskEditor,
};

function inferScope(count: number) {
  if (count === 0) return "DATABASE";
  if (count > 1) return "MULTI_TABLE";
  return "SINGLE_TABLE";
}
