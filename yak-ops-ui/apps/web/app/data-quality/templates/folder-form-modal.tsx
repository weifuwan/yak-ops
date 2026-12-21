import {
  Alert,
  Button,
  Field,
  FieldLabel,
  Input,
  Modal,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";
import { useState } from "react";

import type {
  DataQualityTemplateFolder,
  DataQualityTemplateFolderPayload,
} from "@/service/data-quality";
import {
  buildFolderPayload,
  createFolderDraft,
  folderToDraft,
  validateFolderDraft,
  type FolderDraft,
} from "./model";

export function FolderFormModal({
  folder,
  initialParentId,
  folderItems,
  pending,
  onClose,
  onSubmit,
}: {
  folder?: DataQualityTemplateFolder;
  initialParentId?: number;
  folderItems: Record<string, string>;
  pending: boolean;
  onClose: () => void;
  onSubmit: (payload: DataQualityTemplateFolderPayload) => void;
}) {
  const [draft, setDraft] = useState<FolderDraft>(() =>
    folder ? folderToDraft(folder) : createFolderDraft(initialParentId),
  );
  const [error, setError] = useState<string>();
  const update = (patch: Partial<FolderDraft>) => {
    setDraft((current) => ({ ...current, ...patch }));
    setError(undefined);
  };

  const submit = () => {
    const validationError = validateFolderDraft(draft);
    if (validationError) {
      setError(validationError);
      return;
    }
    onSubmit(buildFolderPayload(draft));
  };

  return (
    <Modal
      open
      centered
      width={480}
      title={folder ? "编辑模板目录" : "新建模板目录"}
      onClose={() => {
        if (!pending) onClose();
      }}
      footer={
        <>
          <Button size="sm" variant="secondary" isDisabled={pending} onClick={onClose}>
            取消
          </Button>
          <Button
            size="sm"
            variant="primary"
            isPending={pending}
            isDisabled={pending}
            onClick={submit}
          >
            保存
          </Button>
        </>
      }
    >
      <div className="space-y-3">
        {error ? <Alert>{error}</Alert> : null}
        <Field className="grid grid-cols-[88px_minmax(0,1fr)] !gap-3 items-center">
          <FieldLabel required>目录名称</FieldLabel>
          <Input
            size="small"
            variant="outlined"
            value={draft.folderName}
            maxLength={100}
            disabled={pending}
            placeholder="例如：完整性规则"
            onChange={(event) => update({ folderName: event.target.value })}
          />
        </Field>
        <Field className="grid grid-cols-[88px_minmax(0,1fr)] !gap-3 items-center">
          <FieldLabel>上级目录</FieldLabel>
          <Select<string>
            size="small"
            items={folderItems}
            value={draft.parentId || "0"}
            disabled={pending}
            onValueChange={(value) => update({ parentId: value ?? "0" })}
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(folderItems).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>
        <Field className="grid grid-cols-[88px_minmax(0,1fr)] !gap-3 items-center">
          <FieldLabel>排序</FieldLabel>
          <Input
            size="small"
            variant="outlined"
            type="number"
            min={0}
            step={1}
            value={draft.sortOrder}
            disabled={pending}
            onChange={(event) => update({ sortOrder: event.target.value })}
          />
        </Field>
      </div>
    </Modal>
  );
}
