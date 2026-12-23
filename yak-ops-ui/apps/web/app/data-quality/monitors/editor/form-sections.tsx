import {
  Badge,
  Checkbox,
  Field,
  FieldLabel,
  Input,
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
  Textarea,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { Plus, Trash2 } from "lucide-react";

import type {
  DataQualityMonitorCompareDataset,
  DataQualityRule,
  DataQualityTable,
} from "@/service/data-quality";
import { ThresholdSummary } from "../../components/threshold-summary";
import {
  POLICY_COMBO_LABELS,
  POLICY_COMBO_OPTIONS,
  RULE_SCOPE_LABELS,
  SEVERITY_LABELS,
  severityTone,
} from "../../presentation";

export function BasicSection({
  monitorName,
  description,
  owner,
  whereClause,
  workerGroup,
  table,
  error,
  onChange,
}: {
  monitorName: string;
  description: string;
  owner: string;
  whereClause: string;
  workerGroup: string;
  table?: DataQualityTable;
  error?: string;
  onChange: (patch: {
    monitorName?: string;
    description?: string;
    owner?: string;
    whereClause?: string;
    workerGroup?: string;
  }) => void;
}) {
  return (
    <SectionCard title="基本配置">
      {error ? (
        <div className="mb-3 text-xs text-[var(--yak-components-danger-text)]">{error}</div>
      ) : null}
      <div className="space-y-3">
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel required>质量监控名称</FieldLabel>
          <Input
            size="small"
            variant="outlined"
            value={monitorName}
            maxLength={100}
            placeholder="请输入质量监控名称"
            onChange={(event) => onChange({ monitorName: event.target.value })}
          />
        </Field>
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel>质量监控责任人</FieldLabel>
          <Input
            size="small"
            variant="outlined"
            value={owner}
            maxLength={128}
            placeholder="默认当前用户"
            onChange={(event) => onChange({ owner: event.target.value })}
          />
        </Field>
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel>监控对象</FieldLabel>
          <div className="text-xs">
            <span className="font-medium">{table?.dimensionTableName ?? "—"}</span>
            {table?.tableCnName ? (
              <span className="ml-2 text-[var(--yak-components-muted-text)]">
                {table.tableCnName}
              </span>
            ) : null}
          </div>
        </Field>
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-start !gap-3">
          <FieldLabel className="pt-1.5">数据范围</FieldLabel>
          <div className="min-w-0">
            <Textarea
              size="small"
              variant="outlined"
              rows={2}
              value={whereClause}
              placeholder="可选，安全的 WHERE 条件片段；留空表示全表"
              onValueChange={(value) => onChange({ whereClause: String(value) })}
            />
            <div className="mt-1 text-xs text-[var(--yak-components-muted-text)]">
              {
                "支持业务日期变量：${bizdate}、${bizdate-1}、${bizdate:yyyy-MM-dd}；支持格式 yyyyMMdd、yyyy-MM、yyyy-MM-dd、yyyy/MM/dd。"
              }
            </div>
          </div>
        </Field>
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-start !gap-3">
          <FieldLabel className="pt-1.5">描述</FieldLabel>
          <Textarea
            size="small"
            variant="outlined"
            rows={2}
            value={description}
            maxLength={500}
            placeholder="可选"
            onValueChange={(value) => onChange({ description: String(value) })}
          />
        </Field>
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel>Worker 分组</FieldLabel>
          <Input
            size="small"
            variant="outlined"
            value={workerGroup}
            maxLength={255}
            placeholder="default"
            onChange={(event) => onChange({ workerGroup: event.target.value })}
          />
        </Field>
      </div>
    </SectionCard>
  );
}

export function RulesSection({
  rules,
  onRemove,
  onNewRule,
  onAddExisting,
}: {
  rules: DataQualityRule[];
  onRemove: (ruleId: number) => void;
  onNewRule: () => void;
  onAddExisting: () => void;
}) {
  const columns: TableColumns<DataQualityRule> = [
    {
      key: "ruleName",
      title: "规则名称",
      minWidth: 200,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-[13px] font-medium">{record.ruleName}</div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.id} · {RULE_SCOPE_LABELS[record.ruleScope]}
            {record.fieldName ? ` · ${record.fieldName}` : ""}
          </div>
        </div>
      ),
    },
    {
      key: "severity",
      title: "重要程度",
      width: 96,
      render: (_value, record) => (
        <Badge tone={severityTone(record.severity)}>{SEVERITY_LABELS[record.severity]}</Badge>
      ),
    },
    { key: "template", title: "规则模板", dataIndex: "templateName", width: 150, ellipsis: true },
    {
      key: "threshold",
      title: "监控阈值",
      minWidth: 180,
      render: (_value, record) => (
        <ThresholdSummary
          templateName={record.templateName}
          summary={record.thresholdSummary}
          thresholds={record.thresholds}
        />
      ),
    },
    {
      key: "enabled",
      title: "启用状态",
      width: 88,
      render: (_value, record) => (
        <Badge tone={record.enabled ? "success" : "neutral"}>
          {record.enabled ? "已启用" : "已停用"}
        </Badge>
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: 76,
      render: (_value, record) => (
        <button
          type="button"
          className="inline-flex h-7 items-center gap-1 rounded px-2 text-xs text-[var(--yak-components-danger-text)] hover:bg-[var(--yak-color-hover)]"
          onClick={() => onRemove(record.id)}
        >
          <Trash2 size={13} />
          移除
        </button>
      ),
    },
  ];
  return (
    <SectionCard title="选择质量规则">
      <div className="mb-3 flex flex-wrap items-center gap-2">
        <button
          type="button"
          className="inline-flex h-7 items-center gap-1 rounded bg-[var(--yak-color-primary)] px-3 text-xs text-white hover:opacity-90"
          onClick={onNewRule}
        >
          <Plus size={13} />
          新建规则
        </button>
        <button
          type="button"
          className="inline-flex h-7 items-center rounded border border-[var(--yak-components-control-border)] px-3 text-xs hover:bg-[var(--yak-color-hover)]"
          onClick={onAddExisting}
        >
          添加已有规则
        </button>
        <span className="text-xs text-[var(--yak-components-muted-text)]">
          已选择 {rules.length} 条规则
        </span>
      </div>
      <Table<DataQualityRule>
        columns={columns}
        dataSource={rules}
        rowKey="id"
        size="small"
        pagination={false}
        emptyText="请选择或新建质量规则"
      />
    </SectionCard>
  );
}

export function CompareDatasetsSection({
  datasets,
  tables,
  loading,
  onChange,
}: {
  datasets: DataQualityMonitorCompareDataset[];
  tables: DataQualityTable[];
  loading?: boolean;
  onChange: (next: DataQualityMonitorCompareDataset[]) => void;
}) {
  const update = (index: number, patch: Partial<DataQualityMonitorCompareDataset>) => {
    onChange(
      datasets.map((dataset, current) => (current === index ? { ...dataset, ...patch } : dataset)),
    );
  };
  return (
    <SectionCard title="对比数据集">
      <div className="mb-3 flex flex-wrap items-center gap-2">
        <button
          type="button"
          className="inline-flex h-7 items-center gap-1 rounded border border-[var(--yak-components-control-border)] px-3 text-xs hover:bg-[var(--yak-color-hover)]"
          disabled={loading}
          onClick={() =>
            onChange([
              ...datasets,
              { compareName: "", dimensionTableId: "", filterCondition: null },
            ])
          }
        >
          <Plus size={13} />
          添加对比数据集
        </button>
        <span className="text-xs text-[var(--yak-components-muted-text)]">
          用于表行数对比校验；只能选择与目标模型同一数据源的已发布模型
        </span>
      </div>
      {datasets.length === 0 ? (
        <div className="rounded-md border border-dashed border-[var(--yak-components-panel-border)] p-4 text-center text-xs text-[var(--yak-components-muted-text)]">
          暂未配置对比数据集
        </div>
      ) : (
        <div className="space-y-2">
          {datasets.map((dataset, index) => (
            <div
              key={index}
              className="grid items-start gap-2 rounded-md border border-[var(--yak-components-panel-border)] p-3 md:grid-cols-[minmax(140px,0.8fr)_minmax(200px,1.2fr)_minmax(180px,1fr)_auto]"
            >
              <Field className="!gap-1">
                <FieldLabel required>数据集名称</FieldLabel>
                <Input
                  size="small"
                  variant="outlined"
                  value={dataset.compareName}
                  maxLength={100}
                  placeholder="如：上期结果表"
                  onChange={(event) => update(index, { compareName: event.target.value })}
                />
              </Field>
              <Field className="!gap-1">
                <FieldLabel required>已发布模型</FieldLabel>
                <Select<string>
                  size="small"
                  items={{
                    "": "请选择已发布模型",
                    ...Object.fromEntries(
                      tables.map((item) => [
                        item.dimensionTableId,
                        `${item.dimensionTableName || item.dimensionTableId}（${item.targetTable}）`,
                      ]),
                    ),
                  }}
                  value={dataset.dimensionTableId}
                  onValueChange={(value) => {
                    update(index, { dimensionTableId: value ?? "" });
                  }}
                >
                  <SelectTrigger variant="outlined">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="">
                      <SelectItemText>请选择已发布模型</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                    {tables.map((item) => (
                      <SelectItem key={item.dimensionTableId} value={item.dimensionTableId}>
                        <SelectItemText>
                          {item.dimensionTableName || item.dimensionTableId}（{item.targetTable}）
                        </SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </Field>
              <Field className="!gap-1">
                <FieldLabel>数据范围</FieldLabel>
                <Input
                  size="small"
                  variant="outlined"
                  value={dataset.filterCondition ?? ""}
                  placeholder="可选，安全的 WHERE 条件片段；留空表示全表"
                  onChange={(event) => update(index, { filterCondition: event.target.value })}
                />
              </Field>
              <button
                type="button"
                className="mt-[22px] inline-flex h-7 items-center gap-1 rounded px-2 text-xs text-[var(--yak-components-danger-text)] hover:bg-[var(--yak-color-hover)]"
                onClick={() => onChange(datasets.filter((_item, current) => current !== index))}
              >
                <Trash2 size={13} />
                移除
              </button>
            </div>
          ))}
          <div className="text-xs text-[var(--yak-components-muted-text)]">
            数据范围支持业务日期变量：${"${bizdate}"}、${"${bizdate-1}"}、${"${bizdate:yyyy-MM-dd}"}
            。
          </div>
        </div>
      )}
    </SectionCard>
  );
}

export function PolicySection({
  blockEnforcementEnabled,
  blockPolicy,
  alertPolicy,
  alertGroupId,
  alertGroups,
  onChange,
}: {
  blockEnforcementEnabled: boolean;
  blockPolicy: string[];
  alertPolicy: string[];
  alertGroupId?: number | null;
  alertGroups: Array<{ id: number; name: string }>;
  onChange: (patch: {
    blockEnforcementEnabled?: boolean;
    blockPolicy?: string[];
    alertPolicy?: string[];
    alertGroupId?: number | null;
  }) => void;
}) {
  const blockValue = blockPolicy[0] ?? "NONE";
  const alertSet = new Set(alertPolicy);
  return (
    <SectionCard title="质量问题处理策略">
      <div className="space-y-3">
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel>阻塞</FieldLabel>
          <div className="w-[260px]">
            <Select<string>
              size="small"
              items={{
                NONE: "不阻塞",
                ...Object.fromEntries(POLICY_COMBO_OPTIONS),
              }}
              value={blockValue}
              onValueChange={(value) => {
                if (!value) return;
                onChange({ blockPolicy: value === "NONE" ? [] : [value] });
              }}
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="NONE">
                  <SelectItemText>不阻塞</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
                {POLICY_COMBO_OPTIONS.map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{label}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </Field>
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel>启用真实阻塞</FieldLabel>
          <div className="flex items-center gap-2">
            <Switch
              size="small"
              checked={blockEnforcementEnabled}
              onCheckedChange={(checked) => onChange({ blockEnforcementEnabled: checked === true })}
            />
            <span className="text-xs text-[var(--yak-components-muted-text)]">
              {blockEnforcementEnabled ? "已启用" : "未启用"}
            </span>
          </div>
        </Field>
        <div className="text-xs text-[var(--yak-components-muted-text)] md:pl-[132px]">
          {blockEnforcementEnabled
            ? "通过工作流中的数据质量节点执行该监控时，命中阻塞策略将使节点失败并阻断下游任务。"
            : "当前仅记录问题处置状态，不阻断下游；启用后需在工作流中配置数据质量节点执行该监控。"}
        </div>
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-start !gap-3">
          <FieldLabel className="pt-1">告警</FieldLabel>
          <div className="grid gap-1.5 pt-1 md:grid-cols-2 xl:grid-cols-3">
            {POLICY_COMBO_OPTIONS.map(([value]) => (
              <label key={value} className="flex items-center gap-2 text-xs">
                <Checkbox
                  checked={alertSet.has(value)}
                  onCheckedChange={(checked) => {
                    const next = new Set(alertSet);
                    if (checked === true) next.add(value);
                    else next.delete(value);
                    onChange({
                      alertPolicy: POLICY_COMBO_OPTIONS.map(([item]) => item).filter((item) =>
                        next.has(item),
                      ),
                    });
                  }}
                />
                <span>{POLICY_COMBO_LABELS[value]}</span>
              </label>
            ))}
          </div>
        </Field>
        <Field className="grid grid-cols-[120px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel>通知组</FieldLabel>
          <div className="w-[260px]">
            <Select<string>
              size="small"
              items={{
                NONE: "不通知",
                ...Object.fromEntries(alertGroups.map((group) => [String(group.id), group.name])),
              }}
              value={alertGroupId ? String(alertGroupId) : "NONE"}
              onValueChange={(value) => {
                if (!value) return;
                onChange({ alertGroupId: value === "NONE" ? null : Number(value) });
              }}
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="NONE">
                  <SelectItemText>不通知</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
                {alertGroups.map((group) => (
                  <SelectItem key={group.id} value={String(group.id)}>
                    <SelectItemText>{group.name}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </Field>
      </div>
    </SectionCard>
  );
}
