import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  Button,
  Checkbox,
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
  toast,
} from "@yak-ops/yak-ui";
import { useEffect, useMemo, useState } from "react";

import {
  createQualityTag,
  deleteQualityTag,
  listQualityTags,
  type DataQualityTag,
} from "@/service/data-quality";
import { qualityKeys, useQualityScope } from "../query-keys";
import { ConfirmModal } from "./confirm-modal";

export function TagBadges({ tags }: { tags?: DataQualityTag[] | null }) {
  if (!tags || tags.length === 0) {
    return <span className="text-xs text-[var(--yak-components-muted-text)]">—</span>;
  }
  return (
    <div className="flex flex-wrap items-center gap-1">
      {tags.map((tag) => (
        <span
          key={tag.id}
          className="inline-flex items-center rounded-full border px-1.5 py-0.5 text-[11px] leading-4"
          style={{
            borderColor: tag.color || "var(--yak-components-panel-border)",
            color: tag.color || "var(--yak-components-panel-text)",
          }}
        >
          {tag.tagName}
        </span>
      ))}
    </div>
  );
}

export function TagManagementModal({ open, onClose }: { open: boolean; onClose: () => void }) {
  const scope = useQualityScope();
  const queryClient = useQueryClient();
  const [tagName, setTagName] = useState("");
  const [color, setColor] = useState("");
  const [error, setError] = useState<string>();
  const [saving, setSaving] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<DataQualityTag>();
  const tagsQuery = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    enabled: open && Boolean(scope),
    staleTime: 30_000,
  });
  const tags = useMemo(() => tagsQuery.data ?? [], [tagsQuery.data]);

  const create = async () => {
    if (!tagName.trim()) {
      setError("请填写标签名称");
      return;
    }
    setSaving(true);
    setError(undefined);
    try {
      await createQualityTag({ tagName: tagName.trim(), color: color.trim() || null });
      toast.success("标签已创建");
      setTagName("");
      setColor("");
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
    } catch (createError) {
      setError(createError instanceof Error ? createError.message : "创建标签失败");
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={open}
        onClose={() => {
          if (!saving) onClose();
        }}
        title="标签管理"
        width={560}
        footer={
          <div className="flex items-center justify-end">
            <Button size="sm" variant="secondary" isDisabled={saving} onClick={onClose}>
              关闭
            </Button>
          </div>
        }
      >
        <div className="space-y-4 text-xs">
          {error ? <Alert>{error}</Alert> : null}
          <div className="grid grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto] items-end gap-3">
            <Field className="!gap-1">
              <FieldLabel required>标签名称</FieldLabel>
              <Input
                size="small"
                variant="outlined"
                value={tagName}
                maxLength={50}
                placeholder="例如 核心表"
                disabled={saving}
                onChange={(event) => {
                  setTagName(event.target.value);
                  setError(undefined);
                }}
              />
            </Field>
            <Field className="!gap-1">
              <FieldLabel>颜色</FieldLabel>
              <Input
                size="small"
                variant="outlined"
                value={color}
                maxLength={32}
                placeholder="#3b82f6（可选）"
                disabled={saving}
                onChange={(event) => setColor(event.target.value)}
              />
            </Field>
            <Button
              size="sm"
              variant="primary"
              isPending={saving}
              isDisabled={saving || !tagName.trim()}
              onClick={() => void create()}
            >
              新建标签
            </Button>
          </div>
          <div className="max-h-[320px] overflow-y-auto rounded-md border border-[var(--yak-components-panel-border)]">
            {tagsQuery.isError ? (
              <div className="p-3 text-[var(--yak-components-danger-text)]">
                {tagsQuery.error instanceof Error ? tagsQuery.error.message : "标签加载失败"}
              </div>
            ) : tagsQuery.isPending ? (
              <div className="p-3 text-[var(--yak-components-muted-text)]">正在加载标签...</div>
            ) : tags.length === 0 ? (
              <div className="p-3 text-[var(--yak-components-muted-text)]">
                暂无标签，请先创建标签。
              </div>
            ) : (
              tags.map((tag) => (
                <div
                  key={tag.id}
                  className="flex items-center justify-between gap-3 border-b border-[var(--yak-components-panel-border)] px-3 py-2 last:border-b-0"
                >
                  <TagBadges tags={[tag]} />
                  <Button
                    size="sm"
                    variant="ghost"
                    className="text-[var(--yak-components-danger-text)]"
                    onClick={() => setDeleteTarget(tag)}
                  >
                    删除
                  </Button>
                </div>
              ))
            )}
          </div>
        </div>
      </Modal>
      {deleteTarget ? (
        <ConfirmModal
          open
          title="删除标签"
          message={`确定删除标签“${deleteTarget.tagName}”吗？删除后会同时移除规则和监控上的该标签关联。`}
          confirmLabel="删除"
          danger
          onClose={() => setDeleteTarget(undefined)}
          onConfirm={async () => {
            await deleteQualityTag(deleteTarget.id);
            toast.success("标签已删除");
            await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
            setDeleteTarget(undefined);
          }}
        />
      ) : null}
    </>
  );
}

export function TagAssignmentModal({
  open,
  title,
  tags,
  initialTagIds,
  mode = "replace",
  onClose,
  onSubmit,
}: {
  open: boolean;
  title: string;
  tags: DataQualityTag[];
  initialTagIds: number[];
  mode?: "replace" | "batch";
  onClose: () => void;
  onSubmit: (addTagIds: number[], removeTagIds: number[]) => Promise<void>;
}) {
  const initialKey = [...initialTagIds].sort((left, right) => left - right).join(",");
  const [selected, setSelected] = useState<Set<number>>(new Set(initialTagIds));
  const [operation, setOperation] = useState<"add" | "remove">("add");
  const [error, setError] = useState<string>();
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    setSelected(new Set(initialKey ? initialKey.split(",").map(Number) : []));
    setOperation("add");
    setError(undefined);
  }, [initialKey, open]);

  const toggle = (tagId: number, checked: boolean) => {
    setSelected((current) => {
      const next = new Set(current);
      if (checked) next.add(tagId);
      else next.delete(tagId);
      return next;
    });
    setError(undefined);
  };

  const save = async () => {
    if (mode === "batch" && selected.size === 0) {
      setError("请选择标签");
      return;
    }
    const initial = new Set(initialKey ? initialKey.split(",").map(Number) : []);
    let addTagIds: number[] = [];
    let removeTagIds: number[] = [];
    if (mode === "batch") {
      if (operation === "add") addTagIds = Array.from(selected);
      else removeTagIds = Array.from(selected);
    } else {
      addTagIds = Array.from(selected).filter((tagId) => !initial.has(tagId));
      removeTagIds = Array.from(initial).filter((tagId) => !selected.has(tagId));
      if (addTagIds.length === 0 && removeTagIds.length === 0) {
        setError("标签未发生变化");
        return;
      }
    }
    setSaving(true);
    setError(undefined);
    try {
      await onSubmit(addTagIds, removeTagIds);
      onClose();
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : "更新标签失败");
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => {
        if (!saving) onClose();
      }}
      title={title}
      width={480}
      footer={
        <div className="flex items-center justify-end gap-2">
          <Button size="sm" variant="secondary" isDisabled={saving} onClick={onClose}>
            取消
          </Button>
          <Button
            size="sm"
            variant="primary"
            isPending={saving}
            isDisabled={saving || tags.length === 0}
            onClick={() => void save()}
          >
            保存
          </Button>
        </div>
      }
    >
      <div className="space-y-3 text-xs">
        {error ? <Alert>{error}</Alert> : null}
        {mode === "batch" ? (
          <Field className="grid grid-cols-[72px_minmax(0,1fr)] items-center !gap-3">
            <FieldLabel>标签操作</FieldLabel>
            <div className="w-[180px]">
              <Select<"add" | "remove">
                size="small"
                items={{ add: "添加标签", remove: "移除标签" }}
                value={operation}
                onValueChange={(value) => {
                  if (value) setOperation(value);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="add">
                    <SelectItemText>添加标签</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                  <SelectItem value="remove">
                    <SelectItemText>移除标签</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                </SelectContent>
              </Select>
            </div>
          </Field>
        ) : null}
        {tags.length === 0 ? (
          <div className="text-[var(--yak-components-muted-text)]">
            暂无可用标签，请先在“标签管理”中创建。
          </div>
        ) : (
          <div className="grid max-h-[320px] gap-2 overflow-y-auto rounded-md border border-[var(--yak-components-panel-border)] p-3 sm:grid-cols-2">
            {tags.map((tag) => (
              <label key={tag.id} className="flex items-center gap-2">
                <Checkbox
                  checked={selected.has(tag.id)}
                  onCheckedChange={(checked) => toggle(tag.id, checked === true)}
                />
                <TagBadges tags={[tag]} />
              </label>
            ))}
          </div>
        )}
        <div className="text-[var(--yak-components-muted-text)]">
          {mode === "batch"
            ? "批量操作只会添加或移除所选标签，不会影响对象上的其他标签。"
            : "勾选/取消标签后保存，将按最终勾选结果更新该对象标签。"}
        </div>
      </div>
    </Modal>
  );
}
