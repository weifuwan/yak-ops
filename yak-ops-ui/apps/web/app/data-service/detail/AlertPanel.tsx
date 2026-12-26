import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Input,
  Modal,
  SectionCard,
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
import { useState } from "react";

import {
  acknowledgeDataServiceAlertEvent,
  createDataServiceAlertRule,
  deleteDataServiceAlertRule,
  getDataServiceAlertUnreadCount,
  listDataServiceAlertRules,
  pageDataServiceAlertEvents,
  updateDataServiceAlertRule,
  type DataServiceAlertEvent,
  type DataServiceAlertMetric,
  type DataServiceAlertRule,
  type DataServiceAlertRulePayload,
} from "@/service/data-service";
import { formatApiTime } from "@/utils/time";

import {
  ALERT_METRIC_LABELS,
  alertMetricLabel,
  alertThresholdText,
  webhookStatusLabel,
} from "../shared";

interface RuleForm {
  name: string;
  metric: DataServiceAlertMetric;
  thresholdValue: string;
  windowMinutes: string;
  minSamples: string;
  cooldownSeconds: string;
  notifyInSite: boolean;
  webhookUrl: string;
  enabled: boolean;
}

const EMPTY_FORM: RuleForm = {
  name: "",
  metric: "FAILURE_RATE",
  thresholdValue: "50",
  windowMinutes: "5",
  minSamples: "5",
  cooldownSeconds: "300",
  notifyInSite: true,
  webhookUrl: "",
  enabled: true,
};

const WEBHOOK_TONES: Record<string, "success" | "warning" | "danger" | "neutral"> = {
  SENT: "success",
  PENDING: "warning",
  FAILED: "danger",
  SKIPPED: "neutral",
};

function toForm(rule: DataServiceAlertRule): RuleForm {
  return {
    name: rule.name,
    metric: rule.metric,
    thresholdValue: String(rule.thresholdValue),
    windowMinutes: String(rule.windowMinutes),
    minSamples: String(rule.minSamples),
    cooldownSeconds: String(rule.cooldownSeconds),
    notifyInSite: rule.notifyInSite,
    webhookUrl: rule.webhookUrl ?? "",
    enabled: rule.enabled,
  };
}

function toPayload(form: RuleForm): DataServiceAlertRulePayload {
  const threshold = Number(form.thresholdValue);
  if (!form.name.trim()) {
    throw new Error("请填写告警规则名称");
  }
  if (!Number.isFinite(threshold) || threshold <= 0) {
    throw new Error("请填写有效的告警阈值");
  }
  const windowMinutes = Number(form.windowMinutes);
  const minSamples = Number(form.minSamples);
  const cooldownSeconds = Number(form.cooldownSeconds);
  if (!Number.isInteger(windowMinutes) || windowMinutes < 1) {
    throw new Error("统计窗口必须是大于 0 的整数（分钟）");
  }
  if (!Number.isInteger(minSamples) || minSamples < 1) {
    throw new Error("最小样本数必须是大于 0 的整数");
  }
  if (!Number.isInteger(cooldownSeconds) || cooldownSeconds < 0) {
    throw new Error("冷却时间必须是非负整数（秒）");
  }
  return {
    name: form.name.trim(),
    metric: form.metric,
    thresholdValue: threshold,
    windowMinutes,
    minSamples,
    cooldownSeconds,
    notifyInSite: form.notifyInSite,
    webhookUrl: form.webhookUrl.trim() || null,
    enabled: form.enabled,
  };
}

export function AlertPanel({ apiId, scope }: { apiId: number; scope: string }) {
  const queryClient = useQueryClient();
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<DataServiceAlertRule>();
  const [form, setForm] = useState<RuleForm>(EMPTY_FORM);
  const [saving, setSaving] = useState(false);
  const [pendingDelete, setPendingDelete] = useState<DataServiceAlertRule>();
  const [busyRuleId, setBusyRuleId] = useState<number>();
  const [eventPage, setEventPage] = useState(1);

  const rulesKey = ["data-service", scope, "alert-rules", apiId] as const;
  const eventsKey = ["data-service", scope, "alert-events", apiId] as const;
  const rulesQuery = useQuery({
    queryKey: rulesKey,
    queryFn: ({ signal }) => listDataServiceAlertRules(apiId, signal),
  });
  const eventsQuery = useQuery({
    queryKey: [...eventsKey, eventPage],
    queryFn: ({ signal }) =>
      pageDataServiceAlertEvents({ apiId, pageNo: eventPage, pageSize: 10 }, signal),
  });
  const unreadQuery = useQuery({
    queryKey: ["data-service", scope, "alert-unread", apiId],
    queryFn: ({ signal }) => getDataServiceAlertUnreadCount(apiId, signal),
  });

  const refresh = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: rulesKey }),
      queryClient.invalidateQueries({ queryKey: eventsKey }),
      queryClient.invalidateQueries({ queryKey: ["data-service", scope, "alert-unread"] }),
      queryClient.invalidateQueries({ queryKey: ["data-service", scope, "alert-events", "all"] }),
    ]);
  };

  const openCreate = () => {
    setEditing(undefined);
    setForm(EMPTY_FORM);
    setFormOpen(true);
  };

  const openEdit = (rule: DataServiceAlertRule) => {
    setEditing(rule);
    setForm(toForm(rule));
    setFormOpen(true);
  };

  const save = async () => {
    let payload: DataServiceAlertRulePayload;
    try {
      payload = toPayload(form);
    } catch (error) {
      toast.error((error as Error).message);
      return;
    }
    setSaving(true);
    try {
      if (editing) {
        await updateDataServiceAlertRule(apiId, editing.id, payload);
        toast.success("告警规则已更新");
      } else {
        await createDataServiceAlertRule(apiId, payload);
        toast.success("告警规则已创建");
      }
      setFormOpen(false);
      await refresh();
    } catch (error) {
      toast.error((error as Error)?.message || "保存告警规则失败");
    } finally {
      setSaving(false);
    }
  };

  const toggleRule = async (rule: DataServiceAlertRule, enabled: boolean) => {
    setBusyRuleId(rule.id);
    try {
      await updateDataServiceAlertRule(apiId, rule.id, {
        name: rule.name,
        metric: rule.metric,
        thresholdValue: rule.thresholdValue,
        windowMinutes: rule.windowMinutes,
        minSamples: rule.minSamples,
        cooldownSeconds: rule.cooldownSeconds,
        notifyInSite: rule.notifyInSite,
        webhookUrl: rule.webhookUrl,
        enabled,
      });
      toast.success(enabled ? "告警规则已启用" : "告警规则已停用");
      await refresh();
    } catch (error) {
      toast.error((error as Error)?.message || "更新告警规则失败");
    } finally {
      setBusyRuleId(undefined);
    }
  };

  const confirmDelete = async () => {
    if (!pendingDelete) return;
    setSaving(true);
    try {
      await deleteDataServiceAlertRule(apiId, pendingDelete.id);
      toast.success("告警规则已删除");
      setPendingDelete(undefined);
      await refresh();
    } catch (error) {
      toast.error((error as Error)?.message || "删除告警规则失败");
    } finally {
      setSaving(false);
    }
  };

  const acknowledge = async (event: DataServiceAlertEvent) => {
    try {
      await acknowledgeDataServiceAlertEvent(event.id);
      toast.success("告警已标记为已读");
      await refresh();
    } catch (error) {
      toast.error((error as Error)?.message || "标记告警已读失败");
    }
  };

  const ruleColumns: TableColumns<DataServiceAlertRule> = [
    {
      key: "name",
      title: "规则名称",
      minWidth: 160,
      render: (_v, r) => (
        <div className="min-w-0">
          <div className="truncate font-medium">{r.name}</div>
          <div className="truncate text-[11px] text-black/40">
            {alertMetricLabel(r.metric)} · {alertThresholdText(r.metric, r.thresholdValue)}
          </div>
        </div>
      ),
    },
    {
      key: "window",
      title: "统计窗口 / 样本",
      width: 160,
      render: (_v, r) => (
        <span className="text-xs">
          {r.windowMinutes} 分钟 / 至少 {r.minSamples} 次
        </span>
      ),
    },
    {
      key: "cooldown",
      title: "冷却时间",
      width: 110,
      render: (_v, r) => <span className="text-xs">{r.cooldownSeconds} 秒</span>,
    },
    {
      key: "channels",
      title: "通知方式",
      width: 170,
      render: (_v, r) => (
        <div className="flex flex-wrap gap-1">
          {r.notifyInSite ? <Badge tone="neutral">站内通知</Badge> : null}
          {r.webhookUrl ? <Badge tone="neutral">Webhook</Badge> : null}
        </div>
      ),
    },
    {
      key: "lastTriggeredAt",
      title: "最近触发",
      width: 170,
      render: (_v, r) =>
        r.lastTriggeredAt ? (
          formatApiTime(r.lastTriggeredAt)
        ) : (
          <span className="text-xs text-black/40">尚未触发</span>
        ),
    },
    {
      key: "enabled",
      title: "启用",
      width: 80,
      render: (_v, r) => (
        <Switch
          size="small"
          checked={r.enabled}
          disabled={busyRuleId === r.id}
          onCheckedChange={(checked) => void toggleRule(r, Boolean(checked))}
        />
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: 140,
      render: (_v, r) => (
        <div className="flex gap-1.5">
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

  const eventColumns: TableColumns<DataServiceAlertEvent> = [
    {
      key: "createTime",
      title: "触发时间",
      width: 170,
      render: (_v, r) => formatApiTime(r.createTime),
    },
    {
      key: "message",
      title: "告警内容",
      minWidth: 280,
      render: (_v, r) => (
        <div className="min-w-0">
          <div className="text-xs">{r.message}</div>
          <div className="mt-0.5 text-[11px] text-black/40">规则：{r.ruleName}</div>
        </div>
      ),
    },
    {
      key: "observed",
      title: "观测 / 阈值",
      width: 150,
      render: (_v, r) => (
        <span className="text-xs tabular-nums">
          {alertThresholdText(r.metric, r.observedValue)} /{" "}
          {alertThresholdText(r.metric, r.thresholdValue)}
        </span>
      ),
    },
    {
      key: "webhook",
      title: "Webhook",
      width: 130,
      render: (_v, r) => (
        <div title={r.webhookError ?? undefined}>
          <Badge tone={WEBHOOK_TONES[r.webhookStatus] ?? "neutral"}>
            {webhookStatusLabel(r.webhookStatus)}
          </Badge>
        </div>
      ),
    },
    {
      key: "acknowledged",
      title: "状态",
      width: 110,
      render: (_v, r) =>
        r.acknowledged ? <Badge tone="neutral">已读</Badge> : <Badge tone="warning">未读</Badge>,
    },
    {
      key: "actions",
      title: "操作",
      width: 110,
      render: (_v, r) =>
        r.acknowledged ? (
          <span className="text-xs text-black/35">-</span>
        ) : (
          <Button size="sm" variant="secondary" onClick={() => void acknowledge(r)}>
            标记已读
          </Button>
        ),
    },
  ];

  return (
    <SectionCard
      title={
        <span className="flex items-center gap-2">
          告警规则与事件
          {unreadQuery.data ? <Badge tone="warning">{unreadQuery.data} 条未读</Badge> : null}
        </span>
      }
    >
      <div className="flex flex-col gap-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="text-xs text-black/45">
            调用发生后按最近 N
            分钟的真实调用统计评估失败率、服务端错误率（5xx）或平均耗时；命中阈值且不在冷却期内时生成站内告警事件，并异步发送
            Webhook。
          </div>
          <Button size="sm" variant="secondary" onClick={openCreate}>
            新增规则
          </Button>
        </div>
        <Table
          columns={ruleColumns}
          dataSource={rulesQuery.data ?? []}
          rowKey="id"
          loading={rulesQuery.isPending}
          bordered
          pagination={false}
          emptyText="暂无告警规则，点击右上角新增规则"
        />
        <div>
          <div className="mb-2 flex items-center justify-between">
            <span className="text-sm font-medium">最近告警事件</span>
            <span className="text-xs text-black/45">共 {eventsQuery.data?.total ?? 0} 条</span>
          </div>
          <Table
            columns={eventColumns}
            dataSource={eventsQuery.data?.totalList ?? []}
            rowKey="id"
            loading={eventsQuery.isPending}
            bordered
            emptyText="暂无告警事件"
            pagination={
              eventsQuery.data && eventsQuery.data.total > 0
                ? {
                    current: eventsQuery.data.currentPage,
                    pageSize: eventsQuery.data.pageSize,
                    total: eventsQuery.data.total,
                    onChange: (page) => setEventPage(page),
                  }
                : false
            }
          />
        </div>
      </div>

      <Modal
        open={formOpen}
        onClose={() => setFormOpen(false)}
        title={editing ? "编辑告警规则" : "新增告警规则"}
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
        <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
          <label className="flex flex-col gap-1 text-xs">
            <span>规则名称</span>
            <Input
              size="small"
              variant="outlined"
              value={form.name}
              placeholder="例如：5 分钟失败率超过 20%"
              onChange={(event) => setForm((current) => ({ ...current, name: event.target.value }))}
            />
          </label>
          <label className="flex flex-col gap-1 text-xs">
            <span>告警指标</span>
            <Select
              size="small"
              items={ALERT_METRIC_LABELS}
              value={form.metric}
              onValueChange={(value) =>
                setForm((current) => ({
                  ...current,
                  metric: String(value) as DataServiceAlertMetric,
                }))
              }
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {Object.entries(ALERT_METRIC_LABELS).map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{label}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </label>
          <label className="flex flex-col gap-1 text-xs">
            <span>{form.metric === "AVG_DURATION_MS" ? "阈值（毫秒）" : "阈值（%）"}</span>
            <Input
              size="small"
              variant="outlined"
              type="number"
              value={form.thresholdValue}
              onChange={(event) =>
                setForm((current) => ({ ...current, thresholdValue: event.target.value }))
              }
            />
          </label>
          <label className="flex flex-col gap-1 text-xs">
            <span>统计窗口（分钟）</span>
            <Input
              size="small"
              variant="outlined"
              type="number"
              value={form.windowMinutes}
              onChange={(event) =>
                setForm((current) => ({ ...current, windowMinutes: event.target.value }))
              }
            />
          </label>
          <label className="flex flex-col gap-1 text-xs">
            <span>最小样本数</span>
            <Input
              size="small"
              variant="outlined"
              type="number"
              value={form.minSamples}
              onChange={(event) =>
                setForm((current) => ({ ...current, minSamples: event.target.value }))
              }
            />
          </label>
          <label className="flex flex-col gap-1 text-xs">
            <span>冷却时间（秒）</span>
            <Input
              size="small"
              variant="outlined"
              type="number"
              value={form.cooldownSeconds}
              onChange={(event) =>
                setForm((current) => ({ ...current, cooldownSeconds: event.target.value }))
              }
            />
          </label>
          <label className="flex items-center gap-2 text-xs">
            <Switch
              size="small"
              checked={form.notifyInSite}
              onCheckedChange={(checked) =>
                setForm((current) => ({ ...current, notifyInSite: Boolean(checked) }))
              }
            />
            站内通知
          </label>
          <label className="flex items-center gap-2 text-xs">
            <Switch
              size="small"
              checked={form.enabled}
              onCheckedChange={(checked) =>
                setForm((current) => ({ ...current, enabled: Boolean(checked) }))
              }
            />
            启用规则
          </label>
          <label className="flex flex-col gap-1 text-xs md:col-span-2">
            <span>Webhook 地址（可选）</span>
            <Input
              size="small"
              variant="outlined"
              value={form.webhookUrl}
              placeholder="https://example.com/hooks/data-service"
              onChange={(event) =>
                setForm((current) => ({ ...current, webhookUrl: event.target.value }))
              }
            />
            <span className="text-[11px] text-black/40">
              命中告警后异步 POST JSON 事件；发送失败不影响 API 调用本身。
            </span>
          </label>
        </div>
      </Modal>

      <Modal
        open={Boolean(pendingDelete)}
        onClose={() => setPendingDelete(undefined)}
        title="删除告警规则"
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setPendingDelete(undefined)}>
              取消
            </Button>
            <Button
              size="sm"
              variant="primary"
              isPending={saving}
              onClick={() => void confirmDelete()}
            >
              确认删除
            </Button>
          </div>
        }
      >
        <div className="text-sm">
          确认删除告警规则「{pendingDelete?.name}」吗？已产生的告警事件会保留。
        </div>
      </Modal>
    </SectionCard>
  );
}
