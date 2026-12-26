import { Badge, Button, Empty, Input, Modal, Table, type TableColumns } from "@yak-ops/yak-ui";
import { Database, FileCheck2, Plus } from "lucide-react";
import { useState } from "react";
import type {
  DataQualityMonitorCompareDataset,
  DataQualityRule,
  DataQualityTable,
} from "@/service/data-quality";
import { QualitySelect } from "../../components/quality-list-search";
import { ThresholdSummary } from "../../components/threshold-summary";
import {
  QUALITY_DIMENSION_LABELS,
  RULE_SCOPE_LABELS,
  SEVERITY_LABELS,
  severityTone,
} from "../../presentation";
import { EditorField } from "./components/editor-field";

const link = "cursor-pointer text-[var(--yak-color-primary)] hover:underline";
export function RulesSection({
  rules,
  onRemove,
  onNewRule,
  onAddExisting,
}: {
  rules: DataQualityRule[];
  onRemove: (ids: number[]) => void;
  onNewRule: () => void;
  onAddExisting: () => void;
}) {
  const [checked, setChecked] = useState<number[]>([]);
  function remove(ids: number[]) {
    onRemove(ids);
    setChecked((current) => current.filter((id) => !ids.includes(id)));
  }
  const columns: TableColumns<DataQualityRule> = [
    {
      key: "name",
      title: "ID / 规则名称",
      minWidth: 195,
      render: (_, r) => (
        <div>
          <div className="text-[var(--yak-components-muted-text)]">{r.id}</div>
          <div className="truncate font-medium" title={r.ruleName}>
            {r.ruleName}
          </div>
        </div>
      ),
    },
    {
      key: "severity",
      title: "重要程度",
      width: 94,
      render: (_, r) => (
        <Badge tone={severityTone(r.severity)}>{SEVERITY_LABELS[r.severity]}</Badge>
      ),
    },
    {
      key: "scope",
      title: "关联范围",
      width: 110,
      render: (_, r) => (
        <span title={r.fieldName ?? undefined}>
          {RULE_SCOPE_LABELS[r.ruleScope]}
          {r.fieldName && (
            <span className="block truncate text-[var(--yak-components-muted-text)]">
              {r.fieldName}
            </span>
          )}
        </span>
      ),
    },
    { key: "template", title: "规则模板", dataIndex: "templateName", width: 160, ellipsis: true },
    {
      key: "threshold",
      title: "监控阈值",
      minWidth: 168,
      render: (_, r) => <ThresholdSummary thresholds={r.thresholds} summary={r.thresholdSummary} />,
    },
    {
      key: "dimension",
      title: "维度",
      width: 84,
      render: (_, r) => r.qualityDimensionLabel || QUALITY_DIMENSION_LABELS[r.qualityDimension],
    },
    {
      key: "enabled",
      title: "启用状态",
      width: 90,
      render: (_, r) => (
        <Badge tone={r.enabled ? "success" : "neutral"}>{r.enabled ? "已启用" : "已停用"}</Badge>
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: 74,
      fixed: "right",
      render: (_, r) => (
        <button type="button" className={link} onClick={() => remove([r.id])}>
          移除
        </button>
      ),
    },
  ];
  return (
    <EditorField label="选择质量规则" align="start" required>
      <div className="mb-2 flex flex-wrap items-center gap-2">
        <Button variant="secondary" size="sm" onClick={onNewRule}>
          <Plus size={13} />
          新建规则
        </Button>
        <Button variant="secondary" size="sm" onClick={onAddExisting}>
          添加已有规则
        </Button>
        <span className="ml-2">
          已选择 <strong>{rules.length}</strong> 条
        </span>
        {checked.length > 0 && (
          <Button variant="ghost" size="sm" onClick={() => remove(checked)}>
            批量移除（{checked.length}）
          </Button>
        )}
      </div>
      <Table
        columns={columns}
        dataSource={rules}
        rowKey="id"
        size="small"
        pagination={false}
        rowSelection={{
          selectedRowKeys: checked,
          onChange: (keys) => setChecked(keys.map(Number)),
        }}
        emptyText={
          <Empty
            icon={<FileCheck2 size={42} strokeWidth={1.2} />}
            description="暂无规则，请新建或添加已有规则"
          />
        }
      />
    </EditorField>
  );
}

type Dataset = DataQualityMonitorCompareDataset;
export function CompareDatasetsSection({
  datasets,
  tables,
  loading,
  failed,
  onRetry,
  onChange,
}: {
  datasets: Dataset[];
  tables: DataQualityTable[];
  loading: boolean;
  failed: boolean;
  onRetry: () => void;
  onChange: (next: Dataset[]) => void;
}) {
  const [draft, setDraft] = useState<Dataset>();
  const [index, setIndex] = useState(-1);
  const [error, setError] = useState("");
  const byId = new Map(tables.map((t) => [t.dimensionTableId, t]));
  function open(i: number) {
    setIndex(i);
    setDraft(datasets[i] ?? { compareName: "", dimensionTableId: "", filterCondition: "" });
    setError("");
  }
  function confirm() {
    if (!draft) return;
    if (!byId.has(draft.dimensionTableId)) return setError("请从当前数据源选择已发布的表");
    const name = draft.compareName.trim();
    if (!name) return setError("请填写自定义名称");
    if (
      datasets.some(
        (d, i) => i !== index && d.compareName.trim().toLowerCase() === name.toLowerCase(),
      )
    )
      return setError("自定义名称已存在，请换一个名称");
    const item = {
      ...draft,
      compareName: name,
      filterCondition: draft.filterCondition?.trim() || null,
    };
    onChange(index < 0 ? [...datasets, item] : datasets.map((d, i) => (i === index ? item : d)));
    setDraft(undefined);
  }
  const columns: TableColumns<Dataset> = [
    {
      key: "table",
      title: "表名",
      minWidth: 160,
      render: (_, r) =>
        byId.get(r.dimensionTableId)?.dimensionTableName ||
        byId.get(r.dimensionTableId)?.targetTable ||
        r.dimensionTableId,
    },
    { key: "name", title: "自定义名称", dataIndex: "compareName", width: 176, ellipsis: true },
    {
      key: "source",
      title: "数据源",
      width: 155,
      render: (_, r) => byId.get(r.dimensionTableId)?.datasourceName || "—",
    },
    {
      key: "filter",
      title: "过滤条件",
      minWidth: 180,
      render: (_, r) => (
        <span className="font-mono whitespace-normal break-all">{r.filterCondition || "全表"}</span>
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: 106,
      fixed: "right",
      render: (_, r) => (
        <div className="flex gap-3">
          <button type="button" className={link} onClick={() => open(datasets.indexOf(r))}>
            编辑
          </button>
          <button
            type="button"
            className={link}
            onClick={() => onChange(datasets.filter((d) => d !== r))}
          >
            移除
          </button>
        </div>
      ),
    },
  ];
  return (
    <EditorField label="对比数据集" align="start">
      <div className="mb-2 flex flex-wrap items-center gap-3">
        <Button
          variant="secondary"
          size="sm"
          isDisabled={loading || failed}
          onClick={() => open(-1)}
        >
          <Plus size={13} />
          添加对比数据集
        </Button>
        <span>
          已添加 <strong>{datasets.length}</strong> 个
        </span>
        {failed && (
          <button className={link} type="button" onClick={onRetry}>
            已发布表加载失败，重试
          </button>
        )}
      </div>
      <Table
        columns={columns}
        dataSource={datasets}
        rowKey="compareName"
        size="small"
        pagination={false}
        loading={loading}
        emptyText={
          <Empty icon={<Database size={42} strokeWidth={1.2} />} description="暂无对比数据集" />
        }
      />
      {draft && (
        <Modal
          open
          title={index < 0 ? "添加对比数据集" : "编辑对比数据集"}
          width={620}
          onClose={() => setDraft(undefined)}
          footer={
            <>
              <Button size="sm" variant="secondary" onClick={() => setDraft(undefined)}>
                取消
              </Button>
              <Button size="sm" variant="primary" onClick={confirm}>
                确定
              </Button>
            </>
          }
        >
          <div className="space-y-3 text-xs">
            <p className="text-[var(--yak-components-muted-text)]">
              仅可选择同一 Doris 数据源下已发布的表。对比规则通过自定义名称引用数据集。
            </p>
            <EditorField label="表名" required>
              <QualitySelect
                label="对比表"
                className="w-full"
                value={draft.dimensionTableId}
                options={[
                  ["", "请选择已发布的表"],
                  ...tables.map(
                    (t) =>
                      [
                        t.dimensionTableId,
                        [t.databaseName, t.targetTable].filter(Boolean).join(".") +
                          (t.tableCnName ? `（${t.tableCnName}）` : ""),
                      ] as const,
                  ),
                ]}
                onChange={(id) => setDraft({ ...draft, dimensionTableId: id })}
              />
            </EditorField>
            <EditorField label="自定义名称" required>
              <Input
                size="small"
                variant="outlined"
                maxLength={100}
                value={draft.compareName}
                onChange={(e) => setDraft({ ...draft, compareName: e.target.value })}
                placeholder="例如，昨日订单"
              />
            </EditorField>
            <EditorField label="过滤条件">
              <Input
                size="small"
                variant="outlined"
                value={draft.filterCondition ?? ""}
                onChange={(e) => setDraft({ ...draft, filterCondition: e.target.value })}
                placeholder="填写 WHERE 条件，留空表示全表"
              />
            </EditorField>
            {error && (
              <div role="alert" className="text-[var(--yak-components-danger-text)]">
                {error}
              </div>
            )}
          </div>
        </Modal>
      )}
    </EditorField>
  );
}
