import { useQuery } from "@tanstack/react-query";
import {
  Button,
  Combobox,
  ComboboxChip,
  ComboboxChipRemove,
  ComboboxChips,
  ComboboxContent,
  ComboboxInput,
  ComboboxInputGroup,
  ComboboxItem,
  ComboboxItemIndicator,
  ComboboxValue,
  Input,
  Radio,
  RadioGroup,
  Switch,
  Table,
} from "@yak-ops/yak-ui";
import { Info, X } from "lucide-react";
import { Link } from "react-router-dom";
import { listWorkerGroupNames } from "@/service/worker-group";
import {
  alertChannelTypeLabel,
  listAlertChannels,
  listAlertGroups,
  parseAlertInstanceIds,
} from "@/service/alert";
import { POLICY_COMBO_LABELS, POLICY_COMBO_OPTIONS, resultLabel } from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { QualitySelect } from "../../components/quality-list-search";
import { EditorField } from "./components/editor-field";

export function RunSettings({
  workerGroup,
  onGroupChange,
  workflow,
  onWorkflowChange,
}: {
  workerGroup: string;
  onGroupChange: (value: string) => void;
  workflow: boolean;
  onWorkflowChange: (value: boolean) => void;
}) {
  const scope = useQualityScope();
  const groups = useQuery({
    queryKey: [...qualityKeys.all(scope), "worker-groups"],
    queryFn: ({ signal }) => listWorkerGroupNames(signal),
    staleTime: 60_000,
    retry: false,
  });
  const options = new Set(["default", ...(groups.data ?? []), workerGroup].filter(Boolean));
  return (
    <>
      <EditorField label="触发方式" align="start">
        <RadioGroup
          aria-label="触发方式"
          className="flex min-h-7 items-center gap-5"
          value={workflow ? "workflow" : "manual"}
          onValueChange={(value) => onWorkflowChange(value === "workflow")}
        >
          <label className="flex cursor-pointer items-center gap-2">
            <Radio value="workflow" />
            工作流触发
          </label>
          <label className="flex cursor-pointer items-center gap-2">
            <Radio value="manual" />
            手动触发
          </label>
        </RadioGroup>
        <div className="mt-1 flex items-center gap-2 rounded-sm bg-[var(--yak-color-primary)]/5 px-3 py-1.5 leading-5">
          <Info size={14} className="shrink-0 text-[var(--yak-color-primary)]" />
          {workflow
            ? "保存后进入数据开发。在工作流中添加「数据质量」节点并选择此监控，发布工作流后按其调度执行。"
            : "保存后返回质量监控列表，可选择业务日期手动运行。此选项不会改变已有的工作流关联。"}
        </div>
      </EditorField>
      <EditorField label="运行资源" required>
        {groups.isError ? (
          <Input
            aria-label="Worker 分组"
            size="small"
            variant="outlined"
            maxLength={255}
            value={workerGroup}
            placeholder="请输入 Worker 分组，默认 default"
            onChange={(e) => onGroupChange(e.target.value)}
          />
        ) : (
          <QualitySelect
            label="Worker 分组"
            className="w-full"
            value={workerGroup}
            options={Array.from(options, (name) => [name, `Worker 分组 / ${name}`] as const)}
            onChange={onGroupChange}
          />
        )}
      </EditorField>
    </>
  );
}

function PolicyPicker({
  label,
  values,
  onChange,
}: {
  label: "阻塞" | "告警";
  values: string[];
  onChange: (items: string[]) => void;
}) {
  return (
    <div className="grid grid-cols-[60px_minmax(0,1fr)] items-center gap-2">
      <span className="flex items-center gap-1.5">
        <span
          className={`size-2 rounded-full ${label === "阻塞" ? "bg-[var(--yak-components-danger-text)]" : "bg-amber-500"}`}
        />
        {label}
      </span>
      <Combobox<string, true>
        multiple
        size="small"
        items={POLICY_COMBO_OPTIONS.map(([key]) => key)}
        itemToStringLabel={(key) => POLICY_COMBO_LABELS[key]}
        value={values}
        onValueChange={onChange}
        onOpenChange={(open, details) => {
          if (!open && details.reason === "item-press") details.cancel();
        }}
      >
        <ComboboxInputGroup className="min-h-7 w-full rounded-[var(--yak-radius-control-small)] border border-[var(--yak-components-input-border)] bg-[var(--yak-components-input-bg-focus)] px-2 focus-within:border-[var(--yak-components-input-border-focus)]">
          <ComboboxValue>
            {(selected: string[]) => (
              <ComboboxChips className="flex min-w-0 flex-1 flex-wrap items-center gap-1 py-0.5">
                {selected.map((key) => (
                  <ComboboxChip
                    key={key}
                    aria-label={POLICY_COMBO_LABELS[key]}
                    className="inline-flex items-center gap-1 rounded-sm bg-[var(--yak-color-hover)] px-1.5 py-0.5 text-xs leading-4"
                  >
                    <span>{key.startsWith("STRONG:") ? "强规则" : "弱规则"}</span>
                    <span
                      className={
                        key.endsWith(":RED")
                          ? "text-[var(--yak-components-danger-text)]"
                          : key.endsWith(":ORANGE")
                            ? "text-amber-600"
                            : "text-[var(--yak-components-muted-text)]"
                      }
                    >
                      {resultLabel(key.split(":")[1])}
                    </span>
                    <ComboboxChipRemove
                      aria-label={`移除${POLICY_COMBO_LABELS[key]}`}
                      className="cursor-pointer text-[var(--yak-components-muted-text)]"
                    >
                      <X size={12} />
                    </ComboboxChipRemove>
                  </ComboboxChip>
                ))}
                <ComboboxInput
                  aria-label={label + "策略"}
                  variant="outlined"
                  placeholder={values.length ? "" : "选择触发条件"}
                  className="h-5! min-w-12 flex-1 border-0! bg-transparent! px-0! shadow-none!"
                />
              </ComboboxChips>
            )}
          </ComboboxValue>
        </ComboboxInputGroup>
        <ComboboxContent emptyText="没有匹配的条件">
          {(key: string) => (
            <ComboboxItem key={key} value={key}>
              <span className="flex-1">{POLICY_COMBO_LABELS[key]}</span>
              <ComboboxItemIndicator />
            </ComboboxItem>
          )}
        </ComboboxContent>
      </Combobox>
    </div>
  );
}

function AlertSubscription({
  groupId,
  onChange,
}: {
  groupId: number | null;
  onChange: (id: number | null) => void;
}) {
  const scope = useQualityScope();
  const query = useQuery({
    queryKey: [...qualityKeys.all(scope), "alert-resources"],
    queryFn: async () => {
      const [groups, channels] = await Promise.all([listAlertGroups(), listAlertChannels()]);
      const byId = new Map(channels.map((channel) => [channel.id, channel]));
      return groups
        .map((group) => {
          const methods = new Set<string>();
          for (const id of parseAlertInstanceIds(group.alertInstanceIds)) {
            const channel = byId.get(id);
            if (channel)
              methods.add(
                channel.alertPluginName
                  ? alertChannelTypeLabel(channel.alertPluginName)
                  : channel.instanceName,
              );
          }
          return { id: group.id, name: group.groupName, methods: [...methods].join("、") };
        })
        .filter((group) => group.methods);
    },
    enabled: !!scope,
    retry: false,
  });
  const groups = query.data ?? [];
  const current = groups.find((g) => g.id === groupId);
  const options = groups.map((group) => [String(group.id), group.name] as const);
  if (groupId && !current) options.unshift([String(groupId), `通知组 #${groupId}`]);
  return (
    <EditorField label="告警方式配置" align="start">
      {groupId && (
        <Table
          dataSource={[{ id: groupId }]}
          rowKey="id"
          pagination={false}
          size="small"
          columns={[
            {
              key: "method",
              title: "订阅方式",
              minWidth: 148,
              render: () => current?.methods || (query.isPending ? "加载中…" : "渠道不可用"),
            },
            {
              key: "group",
              title: "接收对象（通知组）",
              minWidth: 215,
              render: () => (
                <QualitySelect
                  className="w-full"
                  label="接收通知组"
                  value={String(groupId)}
                  options={options}
                  onChange={(id) => onChange(Number(id))}
                />
              ),
            },
            {
              key: "actions",
              title: "操作",
              width: 82,
              render: () => (
                <Button variant="ghost" size="sm" onClick={() => onChange(null)}>
                  移除
                </Button>
              ),
            },
          ]}
        />
      )}
      {query.isError ? (
        <button
          type="button"
          className="py-1 text-[var(--yak-components-danger-text)]"
          onClick={() => void query.refetch()}
        >
          通知组加载失败，点击重试
        </button>
      ) : query.isPending ? (
        <span className="leading-7">正在加载通知组…</span>
      ) : !groups.length ? (
        <Link
          to="/management/alerts"
          target="_blank"
          rel="noreferrer"
          className="leading-7 text-[var(--yak-color-primary)] hover:underline"
        >
          暂无可用通知组，前往告警中心配置
        </Link>
      ) : !groupId ? (
        <QualitySelect
          label="添加订阅"
          className="max-w-[360px]"
          value="none"
          options={[["none", "＋ 添加订阅，选择通知组"], ...options]}
          onChange={(value) => {
            if (value !== "none") onChange(Number(value));
          }}
        />
      ) : !current ? (
        <p className="mt-1 text-[var(--yak-components-danger-text)]">
          原通知组不可用，请重新选择或移除。
        </p>
      ) : null}
    </EditorField>
  );
}

export function PolicySection({
  blockEnforcementEnabled,
  blockPolicy,
  alertPolicy,
  alertGroupId,
  onChange,
}: {
  blockEnforcementEnabled: boolean;
  blockPolicy: string[];
  alertPolicy: string[];
  alertGroupId: number | null;
  onChange: (patch: {
    blockEnforcementEnabled?: boolean;
    blockPolicy?: string[];
    alertPolicy?: string[];
    alertGroupId?: number | null;
  }) => void;
}) {
  return (
    <>
      <EditorField label="问题处置策略" align="start">
        <div className="space-y-2">
          <PolicyPicker
            label="阻塞"
            values={blockPolicy}
            onChange={(values) => onChange({ blockPolicy: values })}
          />
          <PolicyPicker
            label="告警"
            values={alertPolicy}
            onChange={(values) => onChange({ alertPolicy: values })}
          />
        </div>
      </EditorField>
      <EditorField label="启用真实阻塞">
        <div className="flex items-center gap-2 py-1">
          <Switch
            size="small"
            aria-label="启用真实阻塞"
            checked={blockEnforcementEnabled}
            onCheckedChange={(value) => onChange({ blockEnforcementEnabled: value === true })}
          />
          <span className="text-[var(--yak-components-muted-text)]">
            {blockEnforcementEnabled
              ? blockPolicy.length
                ? "工作流执行时，命中阻塞策略会使数据质量节点失败并阻断下游任务。"
                : "尚未选择阻塞条件。"
              : "仅记录处置结果，不阻断下游任务。"}
          </span>
        </div>
      </EditorField>
      <AlertSubscription groupId={alertGroupId} onChange={(id) => onChange({ alertGroupId: id })} />
    </>
  );
}
