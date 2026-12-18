import { useState } from "react";
import { toast } from "@yak-ops/yak-ui";
import { copyTextToClipboard } from "@/utils/clipboard";
import { previewNativeTask, type NativeTaskWrite } from "@/service/data-sync/native-definition";

export function useEditorPreview() {
  const [previewing, setPreviewing] = useState(false);
  const [previewYaml, setPreviewYaml] = useState<string>();
  const preview = async (value: NativeTaskWrite) => {
    setPreviewing(true);
    try {
      setPreviewYaml(await previewNativeTask(value));
    } finally {
      setPreviewing(false);
    }
  };
  const copyPreviewYaml = async () => {
    if (!previewYaml) return;
    try {
      await copyTextToClipboard(previewYaml);
      toast.success("YAML 已复制");
    } catch {
      toast.error("复制失败");
    }
  };

  return { preview, previewing, previewYaml, setPreviewYaml, copyPreviewYaml };
}
