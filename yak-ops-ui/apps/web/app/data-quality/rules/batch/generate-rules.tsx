import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Button, Modal, Table, type TableColumns } from "@yak-ops/yak-ui";
import { Info } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";

import {
  batchGenerateQualityRules,
  getQualityTable,
  listAllQualityMonitors,
  listAllQualityRules,
  listAllQualityTables,
  type DataQualityMonitor,
  type DataQualityRuleTemplate,
  type DataQualityTable,
} from "@/service/data-quality";
import { requireActiveProjectCode } from "@/service/workspace/project-scope";
import { QualitySelect } from "../../components/quality-list-search";
import { QualityLoadError } from "../../components/quality-page-state";
import { ThresholdSummary } from "../../components/threshold-summary";
import { qualityKeys } from "../../query-keys";
import { RULE_SCOPE_LABELS } from "../../presentation";
import type { Settings } from "./rule-settings";
import { TablePicker, tableName } from "./table-picker";
import type { Generation } from "./verification";

export type Target = { table: DataQualityTable; field?: string; monitor?: DataQualityMonitor };
const batchSize = 10;
const idOf = (target: Target) => target.table.dimensionTableId;

function FieldSelect({
  scope,
  target,
  onChange,
}: {
  scope: string;
  target: Target;
  onChange: (value: string) => void;
}) {
  const id = idOf(target);
  const query = useQuery({
    queryKey: qualityKeys.table(scope, id),
    queryFn: ({ signal }) => getQualityTable(id, signal),
    staleTime: 30_000,
  });
  if (query.isError)
    return (
      <Button size="sm" variant="ghost" onClick={() => void query.refetch()}>
        重试加载字段
      </Button>
    );
  const fields = query.data?.fields ?? [];
  return (
    <QualitySelect
      label={`${tableName(target.table)}的字段`}
      value={target.field ?? ""}
      className="w-full"
      onChange={onChange}
      options={[
        ["", query.isPending ? "加载中…" : fields.length ? "请选择字段" : "暂无字段"],
        ...fields.map(
          (f) => [f.fieldName, [f.fieldName, f.dataType].filter(Boolean).join(" · ")] as const,
        ),
      ]}
    />
  );
}

export function GenerateRules({
  scope,
  template,
  settings,
  targets,
  onChange,
  onBack,
  onCancel,
  onBusy,
  onDone,
}: {
  scope: string;
  template: DataQualityRuleTemplate;
  settings: Settings;
  targets: Target[];
  onChange: (rows: Target[]) => void;
  onBack: () => void;
  onCancel: () => void;
  onBusy: (busy: boolean) => void;
  onDone: (results: Generation[]) => void;
}) {
  const client = useQueryClient();
  const [picker, setPicker] = useState(false);
  const [selected, setSelected] = useState<string[]>([]);
  const [progress, setProgress] = useState<Generation[]>();
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);
  const tables = useQuery({
    queryKey: [...qualityKeys.tables(scope), "batch"],
    queryFn: ({ signal }) => listAllQualityTables({}, signal),
    staleTime: 30_000,
  });
  const rules = useQuery({
    queryKey: [...qualityKeys.rules(scope), "batch", template.code],
    queryFn: ({ signal }) => listAllQualityRules({ templateCode: template.code }, signal),
    staleTime: 30_000,
  });
  const monitors = useQuery({
    queryKey: [...qualityKeys.monitors(scope), "batch"],
    queryFn: ({ signal }) => listAllQualityMonitors({}, signal),
    staleTime: 30_000,
  });
  const queries = [tables, rules, monitors];
  const loading = queries.some((q) => q.isFetching);
  const failed = queries.some((q) => q.isError);
  const refresh = () => queries.forEach((q) => void q.refetch());
  const column = template.ruleScope === "COLUMN";
  const configured = new Set(rules.data?.map((r) => r.dimensionTableId));
  const fields = new Set(
    rules.data?.map((r) => `${r.dimensionTableId}:${r.fieldName?.toLowerCase() ?? ""}`),
  );
  const duplicate = (row: Target) => fields.has(`${idOf(row)}:${row.field?.toLowerCase() ?? ""}`);
  const byTable = new Map<string, DataQualityMonitor[]>();
  for (const m of monitors.data ?? []) {
    const list = byTable.get(m.dimensionTableId) ?? [];
    list.push(m);
    byTable.set(m.dimensionTableId, list);
  }
  const patch = (row: Target, change: Partial<Target>) =>
    onChange(targets.map((t) => (t === row ? { ...t, ...change } : t)));
  const columns: TableColumns<Target> = [
    {
      key: "name",
      title: "表名",
      minWidth: 190,
      render: (_, row) => (
        <div>
          <Link
            target="_blank"
            rel="noreferrer"
            className="text-[var(--yak-color-primary)] hover:underline"
            to={`/data-quality/tables/${encodeURIComponent(idOf(row))}`}
          >
            {tableName(row.table)}
          </Link>
          <div className="mt-1 text-[var(--yak-components-muted-text)]">
            {row.table.tableCnName}
          </div>
        </div>
      ),
    },
    {
      key: "source",
      title: "数据源类型",
      width: 160,
      render: (_, row) => (
        <span title={row.table.databaseName ?? undefined}>Doris / {row.table.datasourceName}</span>
      ),
    },
    { key: "owner", title: "负责人", width: 125, render: (_, row) => row.table.tableOwner || "—" },
  ];
  if (column)
    columns.push({
      key: "field",
      title: "目标字段",
      width: 210,
      render: (_, row) => (
        <FieldSelect scope={scope} target={row} onChange={(field) => patch(row, { field })} />
      ),
    });
  columns.push(
    {
      key: "configured",
      title: "此模板已配置",
      width: 128,
      render: (_, row) => (column && !row.field ? "—" : duplicate(row) ? "是，将跳过" : "否"),
    },
    {
      key: "monitor",
      title: "质量监控",
      minWidth: 235,
      render: (_, row) => {
        if (duplicate(row)) return "保留已有配置";
        const available = byTable.get(idOf(row)) ?? [];
        return (
          <QualitySelect
            className="w-full"
            label={`${tableName(row.table)}的质量监控`}
            options={[
              ["none", available.length ? "暂不关联" : "暂无监控，稍后关联"],
              ...available.map((m) => [String(m.id), m.monitorName] as const),
            ]}
            value={row.monitor ? String(row.monitor.id) : "none"}
            onChange={(key) => patch(row, { monitor: available.find((m) => String(m.id) === key) })}
          />
        );
      },
    },
  );
  const pending = targets.filter((t) => !duplicate(t));
  const missingField = column && targets.some((t) => !t.field);
  const missingMonitor = pending.filter((row) => !row.monitor).length;
  const selectedSet = new Set(selected);
  const published = new Map(tables.data?.map((table) => [table.dimensionTableId, table.publishId]));
  const stale = targets.some(
    (row) =>
      published.get(idOf(row)) !== row.table.publishId ||
      (row.monitor && !byTable.get(idOf(row))?.some((m) => m.id === row.monitor?.id)),
  );
  const complete = progress?.length === targets.length;
  const finish = () => {
    if (complete && progress) {
      onBusy(false);
      onDone(progress);
    }
  };
  async function generate() {
    if (progress) return;
    const project = requireActiveProjectCode();
    onBusy(true);
    setProgress([]);
    const results: Generation[] = [];
    for (let index = 0; index < targets.length; index += batchSize) {
      if (!mounted.current) break;
      const batch = targets.slice(index, index + batchSize);
      try {
        if (requireActiveProjectCode() !== project) throw new Error("工作空间已切换，已停止提交");
        const result = await batchGenerateQualityRules({
          ...settings,
          dimensionTableIds: batch.map(idOf),
          fieldNames: column
            ? Object.fromEntries(batch.map((t) => [idOf(t), t.field!]))
            : undefined,
          monitorIds: Object.fromEntries(
            batch.filter((t) => t.monitor && !duplicate(t)).map((t) => [idOf(t), t.monitor!.id]),
          ),
        });
        if (result.created.length + result.skippedCount !== batch.length) {
          throw new Error("批次返回数量不一致，请核对规则列表");
        }
        for (const row of batch) {
          const rule = result.created.find((r) => r.dimensionTableId === idOf(row));
          results.push({ ...row, rule, skipped: !rule });
        }
      } catch (e) {
        const error = e instanceof Error ? e.message : "提交失败，请核对规则列表";
        for (const row of batch) results.push({ ...row, error });
      }
      if (mounted.current) setProgress([...results]);
    }
    void client.invalidateQueries({ queryKey: qualityKeys.all(scope) });
  }
  return (
    <>
      <div className="min-h-0 flex-1 overflow-auto px-[4.1667%] py-6">
        <h2 className="text-base font-semibold">待配置规则表（{targets.length} 张）</h2>
        <div className="mt-1.5 flex flex-wrap items-center gap-x-4 gap-y-1 text-[var(--yak-components-muted-text)]">
          <ThresholdSummary templateName={template.name} thresholds={settings.thresholds} />
          <span>
            每张表生成一条规则，可关联该表已有的质量监控。每批最多 {batchSize}{" "}
            张，同批校验失败将整批回滚。
          </span>
        </div>
        <div className="my-4 flex items-center gap-2">
          <Button
            size="sm"
            variant="primary"
            isDisabled={loading || failed || targets.length >= 200}
            onClick={() => setPicker(true)}
          >
            添加表
          </Button>
          <Button size="sm" variant="secondary" isDisabled={loading} onClick={refresh}>
            刷新
          </Button>
          {loading && <span>正在加载已发布表和监控…</span>}
        </div>
        {failed ? (
          <QualityLoadError message="表、规则或监控加载失败" onRetry={refresh} />
        ) : (
          <div
            className="mb-3 flex items-center gap-2 rounded-sm bg-[var(--yak-color-primary)]/5 px-3 py-2"
            role="status"
          >
            <Info size={15} className="shrink-0 text-[var(--yak-color-primary)]" />
            {stale
              ? "部分表已重新发布或监控不可用，请移除后重新选择。"
              : missingField
                ? "请为每张表选择目标字段。"
                : `待新增${RULE_SCOPE_LABELS[template.ruleScope]}规则 ${pending.length} 条，其中 ${missingMonitor} 条未关联监控。已有 ${targets.length - pending.length} 条将跳过。`}
          </div>
        )}
        <Table
          columns={columns}
          rowKey={idOf}
          size="small"
          pagination={false}
          dataSource={targets}
          rowSelection={{
            selectedRowKeys: selected,
            onChange: (keys) => setSelected(keys.map(String)),
          }}
          emptyText="点击「添加表」选择已发布的 Doris 表"
        />
        <div className="flex flex-wrap items-center gap-3 border-b border-[var(--yak-components-panel-border)] px-4 py-2">
          已选择 {selected.length} 项
          <Button
            size="sm"
            variant="primary"
            isDisabled={
              !targets.some(
                (t) =>
                  selectedSet.has(idOf(t)) && !duplicate(t) && byTable.get(idOf(t))?.length === 1,
              )
            }
            onClick={() =>
              onChange(
                targets.map((t) => {
                  const options = byTable.get(idOf(t)) ?? [];
                  return selectedSet.has(idOf(t)) && !duplicate(t) && options.length === 1
                    ? { ...t, monitor: options[0] }
                    : t;
                }),
              )
            }
          >
            关联唯一监控
          </Button>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={!selected.length}
            onClick={() => {
              onChange(targets.filter((t) => !selectedSet.has(idOf(t))));
              setSelected([]);
            }}
          >
            移除
          </Button>
          <span className="text-[var(--yak-components-muted-text)]">有多个监控的表请逐行选择</span>
        </div>
      </div>
      <footer className="flex shrink-0 items-center gap-3 border-t border-[var(--yak-components-panel-border)] px-6 py-3.5">
        <Button size="sm" variant="secondary" onClick={onBack}>
          上一步
        </Button>
        <Button
          size="sm"
          variant="primary"
          isDisabled={loading || failed || missingField || stale || !pending.length || !!progress}
          onClick={() => void generate()}
        >
          生成规则
        </Button>
        <Button size="sm" variant="secondary" onClick={onCancel}>
          取消
        </Button>
      </footer>
      {picker && (
        <TablePicker
          tables={tables.data ?? []}
          configured={configured}
          existing={new Set(targets.map(idOf))}
          onClose={() => setPicker(false)}
          onAdd={(items) => {
            onChange([...targets, ...items.map((table) => ({ table }))]);
            setPicker(false);
          }}
        />
      )}
      {progress && (
        <Modal
          open
          title="批量生成规则"
          width={920}
          onClose={finish}
          footer={
            <Button variant="primary" size="sm" isDisabled={!complete} onClick={finish}>
              {complete ? "进入规则验证" : "正在生成…"}
            </Button>
          }
        >
          <p className="mb-3 text-xs" aria-live="polite">
            共 {targets.length} 条规则，每 {batchSize} 条为一批，已处理 {progress.length}/
            {targets.length} 条。各批次按顺序创建。
          </p>
          <Table
            dataSource={Array.from({ length: Math.ceil(targets.length / batchSize) }, (_, i) => ({
              index: i,
              start: i * batchSize,
              rows: progress.slice(i * batchSize, (i + 1) * batchSize),
            }))}
            rowKey="index"
            size="small"
            pagination={false}
            columns={[
              { key: "batch", title: "批次", width: 96, render: (_, b) => `第 ${b.index + 1} 批` },
              {
                key: "range",
                title: "规则范围",
                width: 98,
                render: (_, b) =>
                  `${b.start + 1} – ${Math.min(b.start + batchSize, targets.length)}`,
              },
              {
                key: "status",
                title: "状态",
                width: 106,
                render: (_, b) =>
                  !b.rows.length ? (
                    b.start === progress.length ? (
                      "生成中"
                    ) : (
                      "等待中"
                    )
                  ) : b.rows[0].error ? (
                    <span className="text-[var(--yak-components-danger-text)]">提交失败</span>
                  ) : (
                    <span className="text-[var(--yak-color-success)]">处理完成</span>
                  ),
              },
              {
                key: "result",
                title: "创建结果",
                width: 195,
                render: (_, b) =>
                  b.rows.length
                    ? `${b.rows.filter((r) => r.rule).length} 成功 / ${b.rows.filter((r) => r.skipped).length} 跳过 / ${b.rows.filter((r) => r.error).length} 失败`
                    : "—",
              },
              {
                key: "reason",
                title: "说明",
                minWidth: 160,
                render: (_, b) => (
                  <div className="whitespace-normal break-words">{b.rows[0]?.error ?? "—"}</div>
                ),
              },
            ]}
          />
        </Modal>
      )}
    </>
  );
}
