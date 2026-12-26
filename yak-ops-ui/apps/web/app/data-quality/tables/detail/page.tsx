import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  SectionCard,
  Skeleton,
  Table,
  Tabs,
  TabsList,
  TabsPanel,
  TabsTab,
  type TableColumns,
  toast,
} from "@yak-ops/yak-ui";
import { Plus, RefreshCw } from "lucide-react";
import { useMemo, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";

import {
  deleteQualityMonitor,
  deleteQualityRule,
  getQualityOverview,
  getQualityTable,
  listQualityMonitors,
  listQualityRules,
  runQualityMonitor,
  type DataQualityMonitor,
  type DataQualityOverviewProblemRule,
  type DataQualityRule,
} from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { ConfirmModal } from "../../components/confirm-modal";
import { DimensionBar, formatRate, MetricCard } from "../../components/quality-metrics";
import { QualityTrendChart } from "../../components/quality-trend-chart";
import { ThresholdSummary } from "../../components/threshold-summary";
import {
  formatDate,
  formatDateTime,
  resultLabel,
  resultTone,
  RULE_SCOPE_LABELS,
  SEVERITY_LABELS,
  severityTone,
} from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { RuleEditorModal } from "../../rules/rule-editor-body";

type TableTab = "rules" | "monitors" | "report";
type ReportRange = "yesterday" | "dayBefore" | "7d";

const REPORT_RANGE_OPTIONS: Array<[ReportRange, string]> = [
  ["yesterday", "昨日"],
  ["dayBefore", "前日"],
  ["7d", "近 7 天"],
];

function localDateString(date: Date) {
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${date.getFullYear()}-${month}-${day}`;
}

function reportDateRange(range: ReportRange) {
  const today = new Date();
  if (range === "7d") {
    const start = new Date(today);
    start.setDate(start.getDate() - 6);
    return { startDate: localDateString(start), endDate: localDateString(today) };
  }
  const target = new Date(today);
  target.setDate(target.getDate() - (range === "dayBefore" ? 2 : 1));
  const value = localDateString(target);
  return { startDate: value, endDate: value };
}

export function DataQualityTableDetailPage({ reports = false }: { reports?: boolean }) {
  const { dimensionTableId } = useParams();
  const navigate = useNavigate();
  const scope = useQualityScope();
  const queryClient = useQueryClient();
  const [search, setSearch] = useSearchParams();
  const listSearch = new URLSearchParams(search);
  listSearch.delete("reportRange");
  const listLink = reports
    ? { pathname: "/data-quality/reports", search: listSearch.toString() }
    : "/data-quality/tables";
  const pageTitle = reports ? "质量报告" : "模型质量详情";
  const tabParam = reports ? "report" : search.get("tab");
  const tab: TableTab =
    tabParam === "monitors" ? "monitors" : tabParam === "report" ? "report" : "rules";
  const reportRangeParam = search.get("reportRange");
  const reportRange: ReportRange =
    reportRangeParam === "dayBefore" || reportRangeParam === "7d" ? reportRangeParam : "yesterday";
  const reportDates = useMemo(() => reportDateRange(reportRange), [reportRange]);
  const linkedParam = search.get("linked") ?? "ALL";
  const linked = linkedParam === "true" ? true : linkedParam === "false" ? false : undefined;
  const [editor, setEditor] = useState<
    { mode: "create" | "edit"; rule?: DataQualityRule } | undefined
  >(() => (!reports && search.get("create") === "1" ? { mode: "create" } : undefined));
  const [deleteRuleTarget, setDeleteRuleTarget] = useState<DataQualityRule>();
  const [deleteMonitorTarget, setDeleteMonitorTarget] = useState<DataQualityMonitor>();
  const [runningMonitorId, setRunningMonitorId] = useState<number>();

  const tableQuery = useQuery({
    queryKey: qualityKeys.table(scope, dimensionTableId ?? ""),
    queryFn: ({ signal }) => getQualityTable(dimensionTableId as string, signal),
    enabled: Boolean(scope && dimensionTableId),
  });
  const rulesQuery = useQuery({
    queryKey: [...qualityKeys.rules(scope), "table", dimensionTableId ?? "", linkedParam, tab],
    queryFn: ({ signal }) =>
      listQualityRules(
        {
          pageNo: 1,
          pageSize: 100,
          dimensionTableId,
          linked: tab === "rules" ? linked : undefined,
        },
        signal,
      ),
    enabled: Boolean(scope && dimensionTableId && tab === "rules"),
  });
  const monitorsQuery = useQuery({
    queryKey: [...qualityKeys.monitors(scope), "table", dimensionTableId ?? ""],
    queryFn: ({ signal }) =>
      listQualityMonitors({ pageNo: 1, pageSize: 100, dimensionTableId }, signal),
    enabled: Boolean(scope && dimensionTableId && tab === "monitors"),
  });
  const reportQuery = useQuery({
    queryKey: [
      ...qualityKeys.overview(scope),
      "table-report",
      dimensionTableId ?? "",
      reportDates.startDate,
      reportDates.endDate,
    ],
    queryFn: ({ signal }) =>
      getQualityOverview(
        {
          dimensionTableId,
          startDate: reportDates.startDate,
          endDate: reportDates.endDate,
        },
        signal,
      ),
    enabled: Boolean(scope && dimensionTableId && tab === "report"),
  });

  if (!dimensionTableId) {
    return (
      <QualityPageShell title={pageTitle}>
        <QualityLoadError
          message="模型编号无效"
          actionLabel="返回列表"
          onRetry={() => navigate(listLink)}
        />
      </QualityPageShell>
    );
  }
  if (tableQuery.isError) {
    return (
      <QualityPageShell title={pageTitle}>
        <QualityLoadError
          message={tableQuery.error instanceof Error ? tableQuery.error.message : "模型加载失败"}
          onRetry={() => void tableQuery.refetch()}
        />
      </QualityPageShell>
    );
  }
  if (tableQuery.isPending || !tableQuery.data) {
    return (
      <QualityPageShell title={pageTitle}>
        <div className="space-y-3">
          <Skeleton className="h-24 rounded-md" />
          <Skeleton className="h-56 rounded-md" />
        </div>
      </QualityPageShell>
    );
  }
  const activeQuery =
    tab === "report" ? reportQuery : tab === "monitors" ? monitorsQuery : rulesQuery;
  const refreshing = tableQuery.isFetching || activeQuery.isFetching;
  const table = tableQuery.data;
  const rules = rulesQuery.data?.totalList ?? [];
  const monitors = monitorsQuery.data?.totalList ?? [];
  const closeEditor = () => {
    setEditor(undefined);
    if (search.has("create")) {
      const next = new URLSearchParams(search);
      next.delete("create");
      setSearch(next, { replace: true });
    }
  };

  const ruleColumns: TableColumns<DataQualityRule> = [
    {
      key: "ruleName",
      title: "ID / 规则名称",
      minWidth: 220,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="text-xs text-[var(--yak-components-muted-text)]">{record.id}</div>
          <div className="truncate text-[13px] font-medium">{record.ruleName}</div>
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
    {
      key: "scope",
      title: "关联范围",
      width: 100,
      render: (_value, record) => (
        <div className="text-xs">
          <div>{RULE_SCOPE_LABELS[record.ruleScope]}</div>
          {record.fieldName ? (
            <div className="text-[var(--yak-components-muted-text)]">{record.fieldName}</div>
          ) : null}
        </div>
      ),
    },
    {
      key: "templateName",
      title: "规则模板",
      dataIndex: "templateName",
      width: 160,
      ellipsis: true,
    },
    {
      key: "threshold",
      title: "监控阈值",
      minWidth: 190,
      render: (_value, record) => (
        <ThresholdSummary
          templateName={record.templateName}
          summary={record.thresholdSummary}
          thresholds={record.thresholds}
        />
      ),
    },
    { key: "dimension", title: "维度", dataIndex: "qualityDimensionLabel", width: 80 },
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
      width: 150,
      render: (_value, record) => (
        <div className="flex items-center gap-0.5">
          <Button
            size="sm"
            variant="ghost"
            onClick={() => setEditor({ mode: "edit", rule: record })}
          >
            修改
          </Button>
          <Button
            size="sm"
            variant="ghost"
            className="text-[var(--yak-components-danger-text)]"
            onClick={() => setDeleteRuleTarget(record)}
          >
            删除
          </Button>
        </div>
      ),
    },
  ];

  const monitorColumns: TableColumns<DataQualityMonitor> = [
    {
      key: "monitorName",
      title: "ID / 名称 / 描述",
      minWidth: 220,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="text-xs text-[var(--yak-components-muted-text)]">{record.id}</div>
          <Link
            to={`/data-quality/monitors/${record.id}/edit`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.monitorName}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.description || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "rules",
      title: "已启用 / 总规则数",
      width: 140,
      render: (_value, record) => `${record.enabledRuleCount} / ${record.ruleCount}`,
    },
    { key: "owner", title: "责任人", dataIndex: "ownerName", width: 130, ellipsis: true },
    {
      key: "updateTime",
      title: "最近更新时间",
      dataIndex: "updateTime",
      width: 170,
      render: (value) => formatDateTime(value as string | number | null),
    },
    {
      key: "lastResult",
      title: "最近结果",
      width: 110,
      render: (_value, record) => (
        <Badge tone={resultTone(record.lastCheckResult)}>
          {resultLabel(record.lastCheckResult)}
        </Badge>
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: 220,
      render: (_value, record) => (
        <div className="flex flex-wrap items-center gap-0.5">
          <Button
            size="sm"
            variant="ghost"
            isPending={runningMonitorId === record.id}
            isDisabled={runningMonitorId !== undefined || record.enabledRuleCount === 0}
            onClick={async () => {
              setRunningMonitorId(record.id);
              try {
                const execution = await runQualityMonitor(record.id);
                toast.success("已触发手动运行");
                await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
                navigate(`/data-quality/executions/${encodeURIComponent(execution.executionNo)}`);
              } catch (error) {
                toast.error(error instanceof Error ? error.message : "触发运行失败");
              } finally {
                setRunningMonitorId(undefined);
              }
            }}
          >
            手动执行
          </Button>
          <Link
            to={`/data-quality/monitors/${record.id}/edit`}
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
          >
            编辑
          </Link>
          <Button
            size="sm"
            variant="ghost"
            className="text-[var(--yak-components-danger-text)]"
            onClick={() => setDeleteMonitorTarget(record)}
          >
            删除
          </Button>
        </div>
      ),
    },
  ];

  const reportProblemColumns: TableColumns<DataQualityOverviewProblemRule> = [
    {
      key: "ruleName",
      title: "规则",
      minWidth: 190,
      render: (_value, record) => (
        <div className="min-w-0">
          <Link
            to={`/data-quality/executions?view=rule&ruleId=${record.ruleId ?? ""}`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.ruleName || "—"}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.templateName || "—"}
            {record.fieldName ? ` · ${record.fieldName}` : ""}
          </div>
        </div>
      ),
    },
    {
      key: "severity",
      title: "重要程度",
      width: 90,
      render: (_value, record) =>
        record.severity ? (
          <Badge tone={severityTone(record.severity)}>{SEVERITY_LABELS[record.severity]}</Badge>
        ) : (
          "—"
        ),
    },
    {
      key: "checkResult",
      title: "校验状态",
      width: 100,
      render: (_value, record) => (
        <Badge tone={resultTone(record.checkResult)}>{resultLabel(record.checkResult)}</Badge>
      ),
    },
    {
      key: "result",
      title: "质量结果",
      minWidth: 200,
      render: (_value, record) => (
        <div className="min-w-0 text-xs">
          <div>{record.resultMessage || "—"}</div>
          {record.metricValue ? (
            <div className="text-[var(--yak-components-muted-text)]">
              指标值：{record.metricValue}
            </div>
          ) : null}
        </div>
      ),
    },
    {
      key: "owner",
      title: "规则责任人",
      dataIndex: "ownerName",
      width: 120,
      ellipsis: true,
      render: (value) => (value ? String(value) : "—"),
    },
    {
      key: "businessDate",
      title: "业务日期",
      width: 100,
      render: (_value, record) => formatDate(record.businessDate),
    },
  ];

  return (
    <QualityPageShell
      title={
        <div className="flex flex-wrap items-center gap-2">
          <span>{table.dimensionTableName ?? table.dimensionTableId}</span>
          {table.tableCnName ? (
            <span className="text-sm font-normal text-[var(--yak-components-muted-text)]">
              {table.tableCnName}
            </span>
          ) : null}
        </div>
      }
      extra={
        <div className="flex items-center gap-2">
          <Link
            to={listLink}
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-components-muted-text)] hover:bg-[var(--yak-color-hover)]"
          >
            返回列表
          </Link>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={refreshing}
            onClick={() => {
              void tableQuery.refetch();
              void activeQuery.refetch();
            }}
          >
            <RefreshCw size={14} className={refreshing ? "animate-spin" : undefined} />
            刷新
          </Button>
        </div>
      }
    >
      <div className="flex shrink-0 flex-wrap items-center gap-x-6 gap-y-1 border-b border-[var(--yak-components-panel-border)] pb-3 text-xs text-[var(--yak-components-muted-text)]">
        <span>
          路径：{table.datasourceName ?? `数据源 #${table.datasourceId}`} / {table.databaseName}.
          {table.targetTable}
        </span>
        <span>表责任人：{table.tableOwner || "—"}</span>
        <span>字段数：{table.fieldCount ?? 0}</span>
        <span>最近发布：{formatDateTime(table.publishTime)}</span>
      </div>
      <Tabs
        value={tab}
        onValueChange={(value) => {
          const next = new URLSearchParams(search);
          if (reports) {
            if (value !== "report") {
              const path = `/data-quality/tables/${encodeURIComponent(dimensionTableId)}`;
              navigate(value === "monitors" ? `${path}?tab=monitors` : path);
            }
            return;
          }
          if (value === "monitors") next.set("tab", "monitors");
          else if (value === "report") next.set("tab", "report");
          else next.delete("tab");
          next.delete("linked");
          setSearch(next, { replace: true });
        }}
        className="mt-3 flex min-h-0 flex-1 flex-col"
      >
        <TabsList>
          <TabsTab value="rules">规则管理</TabsTab>
          <TabsTab value="monitors">质量监控</TabsTab>
          <TabsTab value="report">质量报告</TabsTab>
        </TabsList>
        <TabsPanel value="rules" className="min-h-0 flex-1 pt-3">
          <div className="flex shrink-0 flex-wrap items-center gap-2">
            <Button size="sm" variant="primary" onClick={() => setEditor({ mode: "create" })}>
              <Plus size={14} />
              新建规则
            </Button>
            <div className="flex items-center gap-1">
              {(
                [
                  ["ALL", `全部规则（${table.ruleCount ?? 0}）`],
                  ["true", `已关联监控（${table.linkedRuleCount ?? 0}）`],
                  [
                    "false",
                    `未关联监控（${Math.max(0, (table.ruleCount ?? 0) - (table.linkedRuleCount ?? 0))}）`,
                  ],
                ] as const
              ).map(([value, label]) => (
                <Button
                  key={value}
                  size="sm"
                  variant={linkedParam === value ? "primary" : "secondary"}
                  onClick={() => {
                    const next = new URLSearchParams(search);
                    if (value === "ALL") next.delete("linked");
                    else next.set("linked", value);
                    setSearch(next, { replace: true });
                  }}
                >
                  {label}
                </Button>
              ))}
            </div>
          </div>
          <div className="mt-3 min-h-0 flex-1 overflow-auto">
            {rulesQuery.isError ? (
              <QualityLoadError
                message={
                  rulesQuery.error instanceof Error ? rulesQuery.error.message : "规则加载失败"
                }
                onRetry={() => void rulesQuery.refetch()}
              />
            ) : (
              <Table<DataQualityRule>
                columns={ruleColumns}
                dataSource={rules}
                rowKey="id"
                size="small"
                loading={rulesQuery.isPending || rulesQuery.isFetching}
                pagination={false}
                emptyText="暂无规则"
              />
            )}
          </div>
        </TabsPanel>
        <TabsPanel value="monitors" className="min-h-0 flex-1 pt-3">
          <div className="flex shrink-0 items-center gap-2">
            <Link
              to={`/data-quality/monitors/new?dimensionTableId=${encodeURIComponent(dimensionTableId)}`}
              className="inline-flex h-7 items-center gap-1 rounded bg-[var(--yak-color-primary)] px-3 text-xs text-white hover:opacity-90"
            >
              <Plus size={14} />
              新建质量监控
            </Link>
          </div>
          <div className="mt-3 min-h-0 flex-1 overflow-auto">
            {monitorsQuery.isError ? (
              <QualityLoadError
                message={
                  monitorsQuery.error instanceof Error
                    ? monitorsQuery.error.message
                    : "质量监控加载失败"
                }
                onRetry={() => void monitorsQuery.refetch()}
              />
            ) : (
              <Table<DataQualityMonitor>
                columns={monitorColumns}
                dataSource={monitors}
                rowKey="id"
                size="small"
                loading={monitorsQuery.isPending || monitorsQuery.isFetching}
                pagination={false}
                emptyText="暂无质量监控"
              />
            )}
          </div>
        </TabsPanel>
        <TabsPanel value="report" className="min-h-0 flex-1 overflow-y-auto pt-3">
          <div className="flex shrink-0 flex-wrap items-center gap-2">
            {REPORT_RANGE_OPTIONS.map(([value, label]) => (
              <Button
                key={value}
                size="sm"
                variant={reportRange === value ? "primary" : "secondary"}
                onClick={() => {
                  const next = new URLSearchParams(search);
                  if (!reports) next.set("tab", "report");
                  if (value === "yesterday") next.delete("reportRange");
                  else next.set("reportRange", value);
                  setSearch(next, { replace: true });
                }}
              >
                {label}
              </Button>
            ))}
            <span className="text-xs text-[var(--yak-components-muted-text)]">
              业务日期：{reportDates.startDate} ~ {reportDates.endDate}
            </span>
          </div>
          {reportQuery.isError ? (
            <div className="mt-3">
              <QualityLoadError
                message={
                  reportQuery.error instanceof Error
                    ? reportQuery.error.message
                    : "质量报告加载失败"
                }
                onRetry={() => void reportQuery.refetch()}
              />
            </div>
          ) : reportQuery.isPending || !reportQuery.data ? (
            <div className="mt-3 grid gap-3 md:grid-cols-2 xl:grid-cols-4">
              {Array.from({ length: 4 }).map((_, index) => (
                <Skeleton key={index} className="h-24 rounded-md" />
              ))}
            </div>
          ) : (
            <div className="mt-3 space-y-4">
              <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
                <MetricCard
                  label="模型表通过率"
                  value={formatRate(reportQuery.data.passRate)}
                  hint={`已检规则 ${reportQuery.data.detectedRuleCount} 条`}
                />
                <MetricCard
                  label="通过规则"
                  value={reportQuery.data.passedRuleCount}
                  hint={`问题规则 ${reportQuery.data.orangeRuleCount + reportQuery.data.redRuleCount + reportQuery.data.checkFailedRuleCount}`}
                  tone="success"
                />
                <MetricCard
                  label="强规则问题"
                  value={reportQuery.data.strongProblemCount}
                  hint={`红色 ${reportQuery.data.strongRedRuleCount} · 橙色 ${reportQuery.data.strongOrangeRuleCount} · 校验失败 ${reportQuery.data.strongCheckFailedRuleCount}`}
                  tone={reportQuery.data.strongProblemCount > 0 ? "danger" : "success"}
                />
                <MetricCard
                  label="弱规则问题"
                  value={reportQuery.data.weakProblemCount}
                  hint={`红色 ${reportQuery.data.weakRedRuleCount} · 橙色 ${reportQuery.data.weakOrangeRuleCount} · 校验失败 ${reportQuery.data.weakCheckFailedRuleCount}`}
                  tone={reportQuery.data.weakProblemCount > 0 ? "warning" : "success"}
                />
              </div>
              <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)]">
                <SectionCard title="质量维度通过率">
                  {reportQuery.data.dimensions.length === 0 ? (
                    <div className="py-6 text-center text-xs text-[var(--yak-components-muted-text)]">
                      当前时间窗口暂无规则执行结果
                    </div>
                  ) : (
                    <div className="grid gap-3 md:grid-cols-2">
                      {reportQuery.data.dimensions.map((item) => (
                        <DimensionBar
                          key={item.qualityDimension ?? "unknown"}
                          label={item.qualityDimensionLabel ?? item.qualityDimension ?? "未分类"}
                          passed={item.passedCount}
                          detected={item.detectedCount}
                          passRate={item.passRate}
                        />
                      ))}
                    </div>
                  )}
                </SectionCard>
                <SectionCard title="规则结果趋势">
                  <QualityTrendChart points={reportQuery.data.trend} />
                </SectionCard>
              </div>
              <SectionCard title="问题规则">
                <Table<DataQualityOverviewProblemRule>
                  columns={reportProblemColumns}
                  dataSource={reportQuery.data.problemRules}
                  rowKey={(record) => `${record.ruleId ?? ""}:${record.businessDate ?? ""}`}
                  size="small"
                  pagination={false}
                  emptyText="当前时间窗口暂无问题规则"
                />
              </SectionCard>
            </div>
          )}
        </TabsPanel>
      </Tabs>

      {editor ? (
        <RuleEditorModal
          open
          mode={editor.mode}
          dimensionTableId={dimensionTableId}
          rule={editor.rule}
          onClose={closeEditor}
          onSaved={closeEditor}
        />
      ) : null}
      {deleteRuleTarget ? (
        <ConfirmModal
          open
          title="删除规则"
          message={`确定删除规则“${deleteRuleTarget.ruleName}”吗？`}
          confirmLabel="删除"
          danger
          onClose={() => setDeleteRuleTarget(undefined)}
          onConfirm={async () => {
            await deleteQualityRule(deleteRuleTarget.id);
            toast.success("规则已删除");
            await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
            setDeleteRuleTarget(undefined);
          }}
        />
      ) : null}
      {deleteMonitorTarget ? (
        <ConfirmModal
          open
          title="删除质量监控"
          message={`确定删除质量监控“${deleteMonitorTarget.monitorName}”吗？关联规则不会被删除。`}
          confirmLabel="删除"
          danger
          onClose={() => setDeleteMonitorTarget(undefined)}
          onConfirm={async () => {
            await deleteQualityMonitor(deleteMonitorTarget.id);
            toast.success("质量监控已删除");
            await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
            setDeleteMonitorTarget(undefined);
          }}
        />
      ) : null}
    </QualityPageShell>
  );
}
