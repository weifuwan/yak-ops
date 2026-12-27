import {
  Button,
  Input,
  Modal,
  Radio,
  RadioGroup,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Textarea,
  TreeSelect,
  type TreeSelectOption,
} from "@yak-ops/yak-ui";
import { useState, type ReactNode } from "react";
import type { DataServiceVisibility } from "@/service/data-service";
import { VISIBILITY_LABELS } from "../shared";

export type ApiProperties = {
  name: string;
  path: string;
  directory: string;
  owner: string;
  description: string;
  visibility: DataServiceVisibility;
  tagsInput: string;
};
export type EditorMode = "script" | "wizard";
export type ApiDraft = { properties: ApiProperties; mode: EditorMode };

export function parseTags(value: string) {
  return [
    ...new Set(
      value
        .split(/[,，]/)
        .map((tag) => tag.trim())
        .filter(Boolean),
    ),
  ];
}

export function propertyErrors(properties: ApiProperties) {
  const errors: Record<string, string> = {};
  const path = properties.path.trim();
  if (!properties.name.trim()) errors.name = "请输入 API 名称";
  if (!path || path === "/") errors.path = "请输入 API 路径";
  else if (!/^\/[A-Za-z0-9._~/-]+$/.test(path))
    errors.path = "路径以 / 开头，支持字母、数字、-、_、~、. 和 /";
  if (properties.directory.length > 128) errors.directory = "分类路径不能超过 128 个字符";
  const tags = parseTags(properties.tagsInput);
  if (tags.length > 5 || tags.some((tag) => tag.length > 20))
    errors.tags = "最多 5 个标签，每个不超过 20 个字符";
  if (properties.owner.trim().length > 64) errors.owner = "负责人不能超过 64 个字符";
  return errors;
}

function FormRow({
  label,
  required,
  error,
  children,
}: {
  label: string;
  required?: boolean;
  error?: string;
  children: ReactNode;
}) {
  return (
    <div className="grid grid-cols-[104px_minmax(0,1fr)] items-start gap-3 text-xs max-sm:grid-cols-1 max-sm:gap-1">
      <div className="flex h-7 items-center justify-end gap-1 text-slate-600 max-sm:justify-start">
        {required && <span className="text-red-500">*</span>}
        {label}
      </div>
      <div className="min-w-0">
        {children}
        {error && (
          <p role="alert" className="mt-1 text-xs text-red-600">
            {error}
          </p>
        )}
      </div>
    </div>
  );
}

export function PropertyFields({
  value,
  onChange,
  folders,
  errors,
  mode,
  onMode,
}: {
  value: ApiProperties;
  onChange: (next: ApiProperties) => void;
  folders: TreeSelectOption[];
  errors: Record<string, string>;
  mode?: EditorMode;
  onMode?: (mode: EditorMode) => void;
}) {
  return (
    <div className="flex flex-col gap-4">
      <FormRow label="目标分类" error={errors.directory}>
        <TreeSelect
          size="small"
          variant="outlined"
          items={folders}
          value={value.directory || "/"}
          ariaLabel="目标分类"
          placeholder="根目录"
          showSearch
          onValueChange={(path) =>
            onChange({ ...value, directory: path === "/" ? "" : (path ?? "") })
          }
        />
      </FormRow>
      {onMode && (
        <FormRow label="API 模式" required>
          <RadioGroup
            aria-label="API 模式"
            className="flex h-7 items-center gap-6"
            value={mode}
            onValueChange={(next) => onMode(next as EditorMode)}
          >
            <label className="flex items-center gap-2">
              <Radio value="wizard" />
              向导模式
            </label>
            <label className="flex items-center gap-2">
              <Radio value="script" />
              脚本模式
            </label>
          </RadioGroup>
        </FormRow>
      )}
      <FormRow label="API 名称" required error={errors.name}>
        <Input
          size="small"
          variant="outlined"
          aria-label="API 名称"
          placeholder="例如，订单明细查询"
          value={value.name}
          onChange={(e) => onChange({ ...value, name: e.target.value })}
        />
      </FormRow>
      <FormRow label="API Path" required error={errors.path}>
        <Input
          size="small"
          variant="outlined"
          aria-label="API Path"
          placeholder="/orders/detail"
          value={value.path}
          onChange={(e) => onChange({ ...value, path: e.target.value })}
        />
      </FormRow>
      <FormRow label="请求方式">
        <div className="flex h-7 items-center gap-3">
          <span className="rounded bg-emerald-50 px-2 py-0.5 font-mono font-semibold text-emerald-700">
            GET
          </span>
          <span className="text-slate-500">返回类型</span>JSON
        </div>
      </FormRow>
      <FormRow label="可见范围">
        <Select
          size="small"
          items={VISIBILITY_LABELS}
          value={value.visibility}
          onValueChange={(next) =>
            onChange({ ...value, visibility: next === "PRIVATE" ? "PRIVATE" : "PROJECT" })
          }
        >
          <SelectTrigger variant="outlined" aria-label="可见范围">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {Object.entries(VISIBILITY_LABELS).map(([key, label]) => (
              <SelectItem key={key} value={key}>
                <SelectItemText>{label}</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </FormRow>
      <FormRow label="负责人" error={errors.owner}>
        <Input
          size="small"
          variant="outlined"
          aria-label="负责人"
          value={value.owner}
          placeholder="请输入负责人"
          onChange={(e) => onChange({ ...value, owner: e.target.value })}
        />
      </FormRow>
      <FormRow label="标签" error={errors.tags}>
        <Input
          size="small"
          variant="outlined"
          aria-label="标签"
          value={value.tagsInput}
          placeholder="逗号分隔，最多 5 个"
          onChange={(e) => onChange({ ...value, tagsInput: e.target.value })}
        />
      </FormRow>
      <FormRow label="描述">
        <Textarea
          size="small"
          variant="outlined"
          aria-label="描述"
          value={value.description}
          placeholder="说明 API 的用途"
          onValueChange={(description) => onChange({ ...value, description })}
        />
      </FormRow>
    </div>
  );
}

export function CreateApiDialog({
  directory,
  folders,
  owner,
  onClose,
  onCreate,
}: {
  directory: string;
  folders: TreeSelectOption[];
  owner: string;
  onClose: () => void;
  onCreate: (draft: ApiDraft) => void;
}) {
  const [properties, setProperties] = useState<ApiProperties>({
    name: "",
    path: "",
    directory,
    owner,
    description: "",
    visibility: "PROJECT",
    tagsInput: "",
  });
  const [mode, setMode] = useState<EditorMode>("script");
  const [attempted, setAttempted] = useState(false);
  const errors = propertyErrors(properties);
  return (
    <Modal
      open
      centered
      width={720}
      title="新建 API"
      onClose={onClose}
      closeLabel="关闭新建 API"
      footer={
        <>
          <Button size="sm" variant="secondary" onClick={onClose}>
            取消
          </Button>
          <Button
            size="sm"
            onClick={() => {
              setAttempted(true);
              if (!Object.keys(errors).length)
                onCreate({
                  mode,
                  properties: {
                    ...properties,
                    name: properties.name.trim(),
                    path: properties.path.trim(),
                  },
                });
            }}
          >
            确定
          </Button>
        </>
      }
    >
      <PropertyFields
        value={properties}
        onChange={setProperties}
        folders={folders}
        errors={attempted ? errors : {}}
        mode={mode}
        onMode={setMode}
      />
    </Modal>
  );
}
