import { scopeLabels } from "../../routes";
import { useEffect, useMemo, useState } from "react";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { useUnsavedChanges } from "@/hooks/use-unsaved-changes";
import { nativeDraftKey, writeNativeDraft } from "@/service/data-sync/native-draft";
import {
  pipelineSteps,
  validatePipelineDefinition,
  type PipelineDefinition,
} from "@/service/data-sync/native-pipeline";
import type { DataSyncScope } from "@/service/data-sync";
import type { AuthoredTask, EditorValidator, TaskEditorProps } from "./editor-types";
import { useEditorSubmit } from "./use-editor-submit";
import { useEditorPreview } from "./use-editor-preview";
import { useEditorEndpoints } from "./use-editor-endpoints";

export function useEditorSession(props: TaskEditorProps, scope: DataSyncScope) {
  const {
    initialDraft,
    initialTask,
    initialDefinition,
    executionLocked = false,
    executionLockMessage,
  } = props;
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const draftKey = nativeDraftKey(currentUser!.id, currentWorkspace!.id);
  const [authored, setAuthored] = useState<AuthoredTask>(() => ({
    name: initialTask?.name || initialDraft?.name || "",
    remark: initialTask?.remark || initialDraft?.remark || "",
    definition: structuredClone(initialDefinition || initialDraft!.definition),
  }));
  const [propertiesOpen, setPropertiesOpen] = useState<boolean | undefined>();
  const [advancedOpen, setAdvancedOpen] = useState<boolean | undefined>();
  const [drawerDirty, setDrawerDirty] = useState(false);

  const [error, setError] = useState("");
  const definition = authored.definition;
  const steps = useMemo(() => pipelineSteps(definition), [definition]);
  const edit = (value: PipelineDefinition) => {
    setAuthored((current) => ({ ...current, definition: value }));
    setError("");
  };
  const endpoints = useEditorEndpoints(props, definition, scope, edit, setError);
  const { source, sink, sourceType, sinkType, syncType, mode } = endpoints;
  const { task, saving, dirty, save } = useEditorSubmit(
    initialTask,
    authored,
    draftKey,
    currentUser!.id,
    currentWorkspace!.id,
  );
  const { preview, ...previewState } = useEditorPreview();
  const scopeLabel = scopeLabels[scope];
  const syncPlan = [
    source?.label ?? definition.source.type,
    scopeLabel,
    mode.strategyLabel(steps),
  ].join(" · ");
  const locked =
    saving ||
    !source ||
    !sink ||
    executionLocked ||
    (task != null && "archived" in task && Boolean(task.archived)) ||
    task?.status === "ONLINE";

  useUnsavedChanges(dirty || drawerDirty);

  useEffect(() => {
    if (task || saving) return;
    writeNativeDraft(draftKey, {
      name: authored.name,
      remark: authored.remark,
      sourceType,
      targetType: sinkType,
      scope,
      steps,
      syncType,
      definition: authored.definition,
    });
  }, [task, saving, draftKey, syncType, authored, sourceType, sinkType, scope, steps]);

  const openAdvanced = () => setAdvancedOpen(true);
  const closeAdvanced = () => {
    setAdvancedOpen(false);
    setDrawerDirty(false);
  };
  const advancedClosed = () =>
    setAdvancedOpen((current) => (current === false ? undefined : current));

  const openProperties = () => setPropertiesOpen(true);
  const closeProperties = () => {
    setPropertiesOpen(false);
    setDrawerDirty(false);
  };
  const propertiesClosed = () =>
    setPropertiesOpen((current) => (current === false ? undefined : current));

  const submit = async (action: "preview" | "save" | "publish", validateScope: EditorValidator) => {
    if (saving || previewState.previewing || (action !== "preview" && locked)) return;
    setError("");
    if (!authored.name.trim()) {
      setError("请输入任务名称");
      openProperties();
      return;
    }
    if (!source || !sink || endpoints.dataSourcesError) {
      setError(endpoints.dataSourcesError || "正在获取连接器能力");
      return;
    }
    try {
      validateScope();
      validatePipelineDefinition(definition, scope, { source, sink });
      const value = {
        name: authored.name.trim(),
        remark: authored.remark.trim(),
        scope,
        definition,
      };
      if (action === "preview") await preview(value);
      else await save(value, action === "publish");
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "操作失败");
    }
  };
  return {
    scope,
    ...endpoints,
    ...previewState,
    task,
    authored,
    setAuthored,
    definition,
    syncPlan,
    dirty,
    locked,
    saving,
    error,
    executionLocked,
    executionLockMessage,
    propertiesOpen,
    advancedOpen,
    setDrawerDirty,
    edit,
    openAdvanced,
    closeAdvanced,
    advancedClosed,
    openProperties,
    closeProperties,
    propertiesClosed,
    submit,
  };
}
export type EditorSession = ReturnType<typeof useEditorSession>;
