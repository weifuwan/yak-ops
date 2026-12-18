import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import { toast } from "@yak-ops/yak-ui";
import { clearNativeDraft } from "@/service/data-sync/native-draft";
import {
  createNativeTask,
  updateNativeTask,
  publishNativeTask,
  type NativeTaskWrite,
} from "@/service/data-sync/native-definition";
import type { TaskDefinitionRecord } from "@/service/data-sync";
import { pipelineFingerprint } from "@/service/data-sync/versions";
import type { AuthoredTask } from "./editor-types";

export function useEditorSubmit(
  initialTask: TaskDefinitionRecord | undefined,
  authored: AuthoredTask,
  draftKey: string,
) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [task, setTask] = useState(initialTask);
  const [baseline, setBaseline] = useState(authored);
  const [saving, setSaving] = useState(false);
  const definitionDirty =
    pipelineFingerprint(authored.definition) !== pipelineFingerprint(baseline.definition);
  const dirty =
    !task ||
    definitionDirty ||
    authored.name !== baseline.name ||
    authored.remark !== baseline.remark;
  const save = async (value: NativeTaskWrite, publish: boolean) => {
    setSaving(true);
    let saved: TaskDefinitionRecord | undefined;
    try {
      saved = task
        ? dirty
          ? await updateNativeTask(task.id, value, task.revision, definitionDirty)
          : task
        : await createNativeTask(value);
      setTask(saved);
      setBaseline(authored);
      if (!initialTask) clearNativeDraft(draftKey);
      if (publish) {
        try {
          setTask(await publishNativeTask(saved.id, saved.definitionVersion, saved.revision));
        } catch (error) {
          const message =
            "任务已保存，发布失败：" + (error instanceof Error ? error.message : "请稍后重试");
          if (!initialTask) toast.error(message);
          throw new Error(message);
        }
      }
      toast.success(publish ? "任务已发布" : "同步任务已保存");
    } finally {
      setSaving(false);
      if (saved) {
        for (const key of ["data-sync-list", "data-sync-detail", "data-sync-editor"])
          void queryClient.invalidateQueries({ queryKey: [key] });
        if (!initialTask) navigate("/data-sync/" + saved.id + "/edit", { replace: true });
      }
    }
  };
  return { task, dirty, save, saving };
}
