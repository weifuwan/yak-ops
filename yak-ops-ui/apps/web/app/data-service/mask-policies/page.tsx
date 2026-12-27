import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Input,
  Modal,
  PageHeader,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Switch,
  Table,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { Plus, RefreshCw } from "lucide-react";
import { useState } from "react";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  createDataServiceMaskPolicy,
  deleteDataServiceMaskPolicy,
  listDataServiceMaskPolicies,
  updateDataServiceMaskPolicy,
  type DataServiceMaskPolicy,
  type DataServiceMaskPolicyPayload,
  type DataServiceMaskType,
} from "@/service/data-service";
import { formatApiTime } from "@/utils/time";

import { MASK_TYPE_LABELS, maskTypeLabel } from "../shared";

interface PolicyForm {
  name: string;
  maskType: DataServiceMaskType;
  pattern: string;
  replacement: string;
  description: string;
  enabled: boolean;
}

const EMPTY_FORM: PolicyForm = {
  name: "",
  maskType: "PHONE",
  pattern: "",
  replacement: "",
  description: "",
  enabled: true,
};

const MASK_TYPE_VALUES = Object.keys(MASK_TYPE_LABELS) as DataServiceMaskType[];

function toForm(policy: DataServiceMaskPolicy): PolicyForm {
  const maskType = MASK_TYPE_VALUES.includes(policy.maskType as DataServiceMaskType)
    ? (policy.maskType as DataServiceMaskType)
    : "CUSTOM";
  return {
    name: policy.name,
    maskType,
    pattern: policy.pattern ?? "",
    replacement: policy.replacement ?? "",
    description: policy.description ?? "",
    enabled: policy.enabled,
  };
}

function toPayload(form: PolicyForm): DataServiceMaskPolicyPayload {
  const name = form.name.trim();
  if (!name) {
    throw new Error("请填写策略名称");
  }
  if (name.length > 128) {
    throw new Error("策略名称不能超过 128 个字符");
  }
  if (form.description.trim().length > 500) {
    throw new Error("策略说明不能超过 500 个字符");
  }
  const custom = form.maskType === "CUSTOM";
  const pattern = custom ? form.pattern.trim() || null : null;
  const replacement = custom ? form.replacement.trim() || null : null;
  if (pattern && pattern.length > 300) {
    throw new Error("脱敏正则表达式不能超过 300 个字符");
  }
  if (pattern) {
    try {
      new RegExp(pattern);
    } catch {
      throw new Error("脱敏正则表达式无效");
    }
  }
  if (replacement && replacement.length > 100) {
    throw new Error("脱敏替换内容不能超过 100 个字符");
  }
  return {
    name,
    maskType: form.maskType,
    pattern,
    replacement,
    description: form.description.trim() || null,
    enabled: form.enabled,
  };
}

export function DataServiceMaskPoliciesPage() {
  const queryClient = useQueryClient();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<DataServiceMaskPolicy>();
  const [form, setForm] = useState<PolicyForm>(EMPTY_FORM);
  const [saving, setSaving] = useState(false);
  const [pendingDelete, setPendingDelete] = useState<DataServiceMaskPolicy>();
  const [deleting, setDeleting] = useState(false);

  const query = useQuery({
    queryKey: ["data-service", scope, "mask-policies"],
    queryFn: ({ signal }) => listDataServiceMaskPolicies(signal),
    enabled: Boolean(scope),
  });

  const openCreate = () => {
    setEditing(undefined);
    setForm(EMPTY_FORM);
    setFormOpen(true);
  };

  const openEdit = (policy: DataServiceMaskPolicy) => {
    setEditing(policy);
    setForm(toForm(policy));
    setFormOpen(true);
  };

  const save = async () => {
    let payload: DataServiceMaskPolicyPayload;
    try {
      payload = toPayload(form);
    } catch (error) {
      toast.error((error as Error).message);
      return;
    }
    setSaving(true);
    try {
      if (editing) {
        await updateDataServiceMaskPolicy(editing.id, payload);
        toast.success("脱敏策略已更新");
      } else {
        await createDataServiceMaskPolicy(payload);
        toast.success("脱敏策略已创建");
      }
      setFormOpen(false);
      await queryClient.invalidateQueries({
        queryKey: ["data-service", scope, "mask-policies"],
      });
    } catch (error) {
      toast.error((error as Error)?.message || "保存脱敏策略失败");
    } finally {
      setSaving(false);
    }
  };

  const confirmDelete = async () => {
    if (!pendingDelete) return;
    setDeleting(true);
    try {
      await deleteDataServiceMaskPolicy(pendingDelete.id);
      toast.success("脱敏策略已删除");
      setPendingDelete(undefined);
      await queryClient.invalidateQueries({
        queryKey: ["data-service", scope, "mask-policies"],
      });
    } catch (error) {
      toast.error((error as Error)?.message || "删除脱敏策略失败");
    } finally {
      setDeleting(false);
    }
  };

  const columns: TableColumns<DataServiceMaskPolicy> = [
    {
      key: "name",
      title: "策略名称",
      minWidth: 180,
      render: (_v, r) => (
        <div className="flex items-center gap-1.5">
          <span className="font-medium">{r.name}</span>
          {r.builtin ? <Badge tone="neutral">内置</Badge> : <Badge tone="success">自定义</Badge>}
        </div>
      ),
    },
    {
      key: "maskType",
      title: "脱敏方式",
      minWidth: 220,
      render: (_v, r) => (
        <div className="flex flex-col gap-1">
          <span className="text-xs">{maskTypeLabel(r.maskType)}</span>
          {r.maskType === "CUSTOM" ? (
            <span className="font-mono text-[11px] text-black/45">
              {r.pattern || "整值替换"} → {r.replacement || "****"}
            </span>
          ) : null}
        </div>
      ),
    },
    {
      key: "description",
      title: "说明",
      minWidth: 200,
      render: (_v, r) => (
        <span className="block truncate text-xs text-black/60">{r.description || "-"}</span>
      ),
    },
    {
      key: "enabled",
      title: "状态",
      width: 90,
      render: (_v, r) => (
        <Badge tone={r.enabled ? "success" : "neutral"}>{r.enabled ? "启用" : "禁用"}</Badge>
      ),
    },
    {
      key: "updateTime",
      title: "更新时间",
      width: 170,
      render: (_v, r) => formatApiTime(r.updateTime),
    },
    {
      key: "actions",
      title: "操作",
      width: 150,
      render: (_v, r) =>
        r.builtin ? (
          <span className="text-xs text-black/35">内置只读</span>
        ) : (
          <div className="flex items-center gap-1.5">
            <Button size="sm" variant="secondary" onClick={() => openEdit(r)}>
              编辑
            </Button>
            <Button size="sm" variant="secondary" onClick={() => setPendingDelete(r)}>
              删除
            </Button>
          </div>
        ),
    },
  ];

  return (
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader
        title="API 脱敏策略"
        bordered
        className="px-6 max-md:px-4"
        extra={
          <div className="flex items-center gap-2">
            <Button
              size="sm"
              variant="secondary"
              isPending={query.isFetching}
              onClick={() => void query.refetch()}
            >
              <RefreshCw size={14} />
              刷新
            </Button>
            <Button size="sm" variant="primary" onClick={openCreate}>
              <Plus size={14} />
              新建策略
            </Button>
          </div>
        }
      />
      <div className="flex min-h-0 flex-1 flex-col gap-3 p-6 max-md:p-4">
        {query.isError ? (
          <div className="rounded border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
            加载脱敏策略失败，请稍后重试。
          </div>
        ) : null}
        <Table
          columns={columns}
          dataSource={query.data ?? []}
          rowKey="id"
          loading={query.isPending}
          bordered
          pagination={false}
          emptyText="暂无脱敏策略"
        />
      </div>

      <Modal
        open={formOpen}
        onClose={() => setFormOpen(false)}
        title={editing ? "编辑脱敏策略" : "新建脱敏策略"}
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setFormOpen(false)}>
              取消
            </Button>
            <Button size="sm" variant="primary" isPending={saving} onClick={() => void save()}>
              保存
            </Button>
          </div>
        }
      >
        <div className="flex flex-col gap-3">
          <label className="flex flex-col gap-1.5 text-sm">
            <span>策略名称</span>
            <Input
              size="small"
              variant="outlined"
              placeholder="策略名称"
              value={form.name}
              onChange={(event) => setForm({ ...form, name: event.target.value })}
            />
          </label>
          <label className="flex flex-col gap-1.5 text-sm">
            <span>脱敏方式</span>
            <Select
              size="small"
              items={MASK_TYPE_LABELS}
              value={form.maskType}
              onValueChange={(value) =>
                setForm({ ...form, maskType: String(value ?? "PHONE") as DataServiceMaskType })
              }
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {MASK_TYPE_VALUES.map((value) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{MASK_TYPE_LABELS[value]}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </label>
          {form.maskType === "CUSTOM" ? (
            <>
              <label className="flex flex-col gap-1.5 text-sm">
                <span>正则表达式</span>
                <Input
                  size="small"
                  variant="outlined"
                  placeholder="正则（可选）"
                  value={form.pattern}
                  onChange={(event) => setForm({ ...form, pattern: event.target.value })}
                />
              </label>
              <label className="flex flex-col gap-1.5 text-sm">
                <span>替换内容</span>
                <Input
                  size="small"
                  variant="outlined"
                  placeholder="默认 ****"
                  value={form.replacement}
                  onChange={(event) => setForm({ ...form, replacement: event.target.value })}
                />
              </label>
            </>
          ) : null}
          <label className="flex flex-col gap-1.5 text-sm">
            <span>说明</span>
            <Input
              size="small"
              variant="outlined"
              placeholder="可选"
              value={form.description}
              onChange={(event) => setForm({ ...form, description: event.target.value })}
            />
          </label>
          <div className="flex items-center gap-3 text-sm">
            <Switch
              size="small"
              checked={form.enabled}
              onCheckedChange={(checked) => setForm({ ...form, enabled: Boolean(checked) })}
            />
            <span>启用</span>
          </div>
        </div>
      </Modal>

      <Modal
        open={Boolean(pendingDelete)}
        onClose={() => setPendingDelete(undefined)}
        title="删除脱敏策略"
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setPendingDelete(undefined)}>
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              isPending={deleting}
              onClick={() => void confirmDelete()}
            >
              删除
            </Button>
          </div>
        }
      >
        <p className="text-sm">确认删除脱敏策略「{pendingDelete?.name}」？</p>
      </Modal>
    </div>
  );
}
