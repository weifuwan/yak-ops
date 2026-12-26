import { useQuery } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Input,
  SectionCard,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Skeleton,
  Table,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useCallback, useMemo } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { listDataSources } from "@/service/datasource";
import {
  getQualityOverview,
  type DataQualityExecution,
  type DataQualityOverviewConfigGap,
  type DataQualityOverviewProblemOwner,
  type DataQualityOverviewProblemTable,
} from "@/service/data-quality";
import { DimensionBar, formatRate, MetricCard } from "../components/quality-metrics";
import { QualityTrendChart } from "../components/quality-trend-chart";
import { QualityPageShell } from "../components/quality-page-shell";
import { QualityLoadError } from "../components/quality-page-state";
import {
  executionStatusLabel,
  executionStatusTone,
  formatDateTime,
  resultLabel,
  resultTone,
  TRIGGER_TYPE_LABELS_APP,
} from "../presentation";
import { qualityKeys, useQualityScope } from "../query-keys";

type RangePreset = "today" | "yesterday" | "7d" | "custom";

const RANGE_OPTIONS: Array<[RangePreset, string]> = [
  ["today", "今日"],
  ["yesterday", "昨日"],
  ["7d", "近 7 天"],
  ["custom", "自定义"],
];

function localDateString(date: Date) {
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${date.getFullYear()}-${month}-${day}`;
}

function presetRange(preset: RangePreset) {
  const today = new Date();
  const end = localDateString(today);
  if (preset === "today") return { startDate: end, endDate: end };
  if (preset === "yesterday") {
    const yesterday = new Date(today);
    yesterday.setDate(yesterday.getDate() - 1);
    const value = localDateString(yesterday);
    return { startDate: value, endDate: value };
  }
  const start = new Date(today);
  start.setDate(start.getDate() - 6);
  return { startDate: localDateString(start), endDate: end };
}

export function DataQualityOverviewPage() {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const rangeParam = (search.get("range") as RangePreset | null) ?? "7d";
  const range: RangePreset = RANGE_OPTIONS.some(([value]) => value === rangeParam)
    ? rangeParam
    : "7d";
  const datasourceIdText = search.get("datasourceId") ?? "";
  const datasourceId = Number(datasourceIdText);
  const selectedDatasourceId =
    datasourceIdText && Number.isSafeInteger(datasourceId) && datasourceId > 0
      ? datasourceId
      : undefined;
  const defaultRange = useMemo(() => presetRange(range === "custom" ? "7d" : range), [range]);
  const startDate =
    range === "custom" ? search.get("startDate") || defaultRange.startDate : defaultRange.startDate;
  const endDate =
    range === "custom" ? search.get("endDate") || defaultRange.endDate : defaultRange.endDate;

  const updateSearch = useCallback(
    (patch: Record<string, string | number | boolean | undefined | null>) => {
      setSearch(
        (current) => {
          const next = new URLSearchParams(current);
          for (const [key, value] of Object.entries(patch)) {
            if (value === undefined || value === null || value === "" || value === "ALL") {
              next.delete(key);
            } else {
              next.set(key, String(value));
            }
          }
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );

  const dataSourcesQuery = useQuery({
    queryKey: ["data-quality", scope, "overview-datasources"],
    queryFn: ({ signal }) => listDataSources({ pageNo: 1, pageSize: 200 }, signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });
  const dataSources = useMemo(
    () =>
      (dataSourcesQuery.data?.totalList ?? [])
        .map((item) => ({
          id: Number(item.id),
          name: item.name || `数据源 #${item.id ?? ""}`,
        }))
        .filter((item) => Number.isSafeInteger(item.id) && item.id > 0),
    [dataSourcesQuery.data],
  );

  const query = useQuery({
    queryKey: [...qualityKeys.overview(scope), selectedDatasourceId ?? "", startDate, endDate],
    queryFn: ({ signal }) =>
      getQualityOverview(
        {
          datasourceId: selectedDatasourceId,
          startDate,
          endDate,
        },
        signal,
      ),
    enabled: Boolean(scope),
  });
  const data = query.data;

  const topProblemTableColumns: TableColumns<DataQualityOverviewProblemTable> = [
    {
      key: "table",
      title: "模型表",
      minWidth: 200,
      render: (_value, record) => (
        <div className="min-w-0">
          <Link
            to={`/data-quality/tables/${encodeURIComponent(record.dimensionTableId ?? "")}?tab=rules`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.tableName || record.dimensionTableId}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {[record.tableCnName, record.datasourceName, record.databaseName]
              .filter(Boolean)
              .join(" / ") || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "problemRuleCount",
      title: "问题规则数",
      width: 110,
      align: "right",
      render: (_value, record) => String(record.problemRuleCount ?? 0),
    },
    {
      key: "strongProblemRuleCount",
      title: "强规则问题数",
      width: 120,
      align: "right",
      render: (_value, record) => String(record.strongProblemRuleCount ?? 0),
    },
  ];

  const topProblemOwnerColumns: TableColumns<DataQualityOverviewProblemOwner> = [
    { key: "ownerName", title: "责任人", dataIndex: "ownerName", minWidth: 120, ellipsis: true },
    {
      key: "problemRuleCount",
      title: "问题规则数",
      width: 110,
      align: "right",
      render: (_value, record) => String(record.problemRuleCount ?? 0),
    },
    {
      key: "blockRuleCount",
      title: "阻塞规则数",
      width: 110,
      align: "right",
      render: (_value, record) => String(record.blockRuleCount ?? 0),
    },
    {
      key: "checkedRuleCount",
      title: "已检测规则数",
      width: 120,
      align: "right",
      render: (_value, record) => String(record.checkedRuleCount ?? 0),
    },
    {
      key: "problemTableCount",
      title: "问题表数",
      width: 100,
      align: "right",
      render: (_value, record) => String(record.problemTableCount ?? 0),
    },
  ];

  const configGapColumns: TableColumns<DataQualityOverviewConfigGap> = [
    {
      key: "table",
      title: "模型表",
      minWidth: 220,
      render: (_value, record) => (
        <div className="min-w-0">
          <Link
            to={`/data-quality/tables/${encodeURIComponent(record.dimensionTableId ?? "")}?tab=rules`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.tableName || record.dimensionTableId}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {[record.datasourceName, record.databaseName].filter(Boolean).join(" / ") || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "owner",
      title: "责任人",
      dataIndex: "tableOwner",
      width: 120,
      ellipsis: true,
      render: (value) => (value ? String(value) : "—"),
    },
    {
      key: "rules",
      title: "启用 / 总规则",
      width: 120,
      render: (_value, record) => `${record.enabledRuleCount ?? 0} / ${record.ruleCount ?? 0}`,
    },
    {
      key: "monitorMissing",
      title: "监控配置",
      width: 110,
      render: (_value, record) =>
        record.monitorMissing ? <Badge tone="warning">未配置监控</Badge> : "—",
    },
    {
      key: "alertMissing",
      title: "告警订阅",
      width: 110,
      render: (_value, record) =>
        (record.alertMissingMonitorCount ?? 0) > 0 ? (
          <Badge tone="warning">缺失 {record.alertMissingMonitorCount}</Badge>
        ) : (
          "—"
        ),
    },
  ];

  const recentColumns: TableColumns<DataQualityExecution> = [
    {
      key: "monitorName",
      title: "质量监控",
      minWidth: 170,
      render: (_value, record) => (
        <Link
          to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}`}
          className="font-medium text-[var(--yak-color-primary)] hover:underline"
        >
          {record.monitorName}
        </Link>
      ),
    },
    {
      key: "table",
      title: "模型表",
      minWidth: 180,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-xs">{record.tableName}</div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.tableCnName || record.datasourceName || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "checkResult",
      title: "校验结果",
      width: 110,
      render: (_value, record) => (
        <Badge tone={resultTone(record.checkResult)}>{resultLabel(record.checkResult)}</Badge>
      ),
    },
    {
      key: "executionStatus",
      title: "执行状态",
      width: 100,
      render: (_value, record) => (
        <Badge tone={executionStatusTone(record.executionStatus)}>
          {executionStatusLabel(record.executionStatus)}
        </Badge>
      ),
    },
    {
      key: "triggerType",
      title: "触发方式",
      width: 120,
      render: (_value, record) => TRIGGER_TYPE_LABELS_APP[record.triggerType],
    },
    {
      key: "startedAt",
      title: "运行时间",
      width: 170,
      render: (_value, record) => formatDateTime(record.startedAt ?? record.queuedAt),
    },
  ];

  const configPercent =
    data && data.publishedTableCount > 0
      ? `${((data.configuredTableCount / data.publishedTableCount) * 100).toFixed(1)}%`
      : "—";

  return (
    <QualityPageShell
      title="质量概览"
      extra={
        <Button
          size="sm"
          variant="secondary"
          isPending={query.isFetching}
          isDisabled={query.isFetching}
          onClick={() => void query.refetch()}
        >
          <RefreshCw size={14} className={query.isFetching ? "animate-spin" : undefined} />
          刷新
        </Button>
      }
    >
      <div className="flex shrink-0 flex-wrap items-center gap-2">
        <div className="w-[170px]">
          <Select<string>
            size="small"
            items={{
              ALL: "全部数据源",
              ...Object.fromEntries(dataSources.map((item) => [String(item.id), item.name])),
            }}
            value={selectedDatasourceId ? String(selectedDatasourceId) : "ALL"}
            onValueChange={(value) =>
              updateSearch({ datasourceId: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>全部数据源</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {dataSources.map((item) => (
                <SelectItem key={item.id} value={String(item.id)}>
                  <SelectItemText>{item.name}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="flex items-center gap-1">
          {RANGE_OPTIONS.map(([value, label]) => (
            <Button
              key={value}
              size="sm"
              variant={range === value ? "primary" : "secondary"}
              onClick={() => {
                if (value === "custom") {
                  updateSearch({
                    range: value,
                    startDate: defaultRange.startDate,
                    endDate: defaultRange.endDate,
                  });
                } else {
                  updateSearch({
                    range: value === "7d" ? undefined : value,
                    startDate: undefined,
                    endDate: undefined,
                  });
                }
              }}
            >
              {label}
            </Button>
          ))}
        </div>
        {range === "custom" ? (
          <div className="flex items-center gap-1 text-xs text-[var(--yak-components-muted-text)]">
            <Input
              size="small"
              variant="outlined"
              type="date"
              className="w-[140px]"
              value={startDate}
              onChange={(event) => updateSearch({ startDate: event.target.value || undefined })}
            />
            <span>~</span>
            <Input
              size="small"
              variant="outlined"
              type="date"
              className="w-[140px]"
              value={endDate}
              onChange={(event) => updateSearch({ endDate: event.target.value || undefined })}
            />
          </div>
        ) : null}
        <span className="text-xs text-[var(--yak-components-muted-text)]">
          统计业务日期：{startDate} ~ {endDate}
        </span>
      </div>

      {query.isError ? (
        <div className="mt-3 min-h-0 flex-1 overflow-auto">
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "质量概览加载失败"}
            onRetry={() => void query.refetch()}
          />
        </div>
      ) : query.isPending || !data ? (
        <div className="mt-3 grid gap-3 md:grid-cols-2 xl:grid-cols-4">
          {Array.from({ length: 4 }).map((_, index) => (
            <Skeleton key={index} className="h-24 rounded-md" />
          ))}
        </div>
      ) : (
        <div className="mt-3 min-h-0 flex-1 space-y-4 overflow-y-auto pr-1">
          <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
            <MetricCard
              label="模型表通过率"
              value={formatRate(data.passRate)}
              hint={`已检测 ${data.checkedTableCount} 张 · 问题模型 ${data.problemTableCount} 张`}
              tone={
                data.passRate === null || data.passRate === undefined
                  ? undefined
                  : data.passRate >= 0.9
                    ? "success"
                    : data.passRate >= 0.6
                      ? "warning"
                      : "danger"
              }
            />
            <MetricCard
              label="规则配置覆盖率"
              value={configPercent}
              hint={`已配置 ${data.configuredTableCount} / 已发布 ${data.publishedTableCount} · 已启用规则模型 ${data.enabledRuleTableCount} · 未配置 ${data.unconfiguredTableCount}`}
            />
            <Link
              to="/data-quality/executions?view=rule&problemOnly=true&severity=STRONG"
              className="block rounded-md transition-colors hover:bg-[var(--yak-color-hover)]"
            >
              <MetricCard
                label="强规则问题"
                value={data.strongProblemCount}
                hint={`红色 ${data.strongRedRuleCount} · 橙色 ${data.strongOrangeRuleCount} · 校验失败 ${data.strongCheckFailedRuleCount}`}
                tone={data.strongProblemCount > 0 ? "danger" : "success"}
              />
            </Link>
            <Link
              to="/data-quality/executions?view=rule&problemOnly=true&severity=WEAK"
              className="block rounded-md transition-colors hover:bg-[var(--yak-color-hover)]"
            >
              <MetricCard
                label="弱规则问题"
                value={data.weakProblemCount}
                hint={`红色 ${data.weakRedRuleCount} · 橙色 ${data.weakOrangeRuleCount} · 校验失败 ${data.weakCheckFailedRuleCount}`}
                tone={data.weakProblemCount > 0 ? "warning" : "success"}
              />
            </Link>
          </div>

          <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)]">
            <SectionCard title="质量维度通过率">
              {data.dimensions.length === 0 ? (
                <div className="py-6 text-center text-xs text-[var(--yak-components-muted-text)]">
                  当前时间窗口暂无规则执行结果
                </div>
              ) : (
                <div className="grid gap-3 md:grid-cols-2">
                  {data.dimensions.map((item) => (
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
            <SectionCard title="规则结果趋势（按业务日期）">
              <QualityTrendChart points={data.trend} />
            </SectionCard>
          </div>

          <div className="grid gap-4 xl:grid-cols-2">
            <SectionCard title="TOP 问题模型">
              <div className="mb-2 flex justify-end">
                <Link
                  to="/data-quality/executions?view=rule&problemOnly=true"
                  className="text-xs text-[var(--yak-color-primary)] hover:underline"
                >
                  查看更多
                </Link>
              </div>
              <Table<DataQualityOverviewProblemTable>
                columns={topProblemTableColumns}
                dataSource={data.topProblemTables}
                rowKey={(record) => record.dimensionTableId ?? record.tableName ?? ""}
                size="small"
                pagination={false}
                emptyText="暂无问题模型"
              />
            </SectionCard>
            <SectionCard title="TOP 问题责任人">
              <Table<DataQualityOverviewProblemOwner>
                columns={topProblemOwnerColumns}
                dataSource={data.topProblemOwners}
                rowKey="ownerName"
                size="small"
                pagination={false}
                emptyText="暂无问题责任人"
              />
            </SectionCard>
          </div>

          <SectionCard title="质量配置分析">
            <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
              <Link
                to="/data-quality/tables?unconfiguredOnly=true"
                className="rounded-md border border-[var(--yak-components-panel-border)] px-4 py-3 transition-colors hover:bg-[var(--yak-color-hover)]"
              >
                <div className="text-xs text-[var(--yak-components-muted-text)]">
                  未配置规则模型
                </div>
                <div className="mt-1 text-xl font-semibold">{data.unconfiguredTableCount}</div>
              </Link>
              <Link
                to="/data-quality/tables?unenabledRuleOnly=true"
                className="rounded-md border border-[var(--yak-components-panel-border)] px-4 py-3 transition-colors hover:bg-[var(--yak-color-hover)]"
              >
                <div className="text-xs text-[var(--yak-components-muted-text)]">
                  未启用规则模型
                </div>
                <div className="mt-1 text-xl font-semibold">{data.unenabledRuleTableCount}</div>
              </Link>
              <Link
                to="/data-quality/tables?monitorMissingOnly=true"
                className="rounded-md border border-[var(--yak-components-panel-border)] px-4 py-3 transition-colors hover:bg-[var(--yak-color-hover)]"
              >
                <div className="text-xs text-[var(--yak-components-muted-text)]">
                  未配置监控模型
                </div>
                <div className="mt-1 text-xl font-semibold">{data.monitorMissingTableCount}</div>
              </Link>
              <Link
                to="/data-quality/monitors"
                className="rounded-md border border-[var(--yak-components-panel-border)] px-4 py-3 transition-colors hover:bg-[var(--yak-color-hover)]"
              >
                <div className="text-xs text-[var(--yak-components-muted-text)]">告警缺失监控</div>
                <div className="mt-1 text-xl font-semibold">{data.alertMissingMonitorCount}</div>
              </Link>
            </div>
            <div className="mt-3">
              <Table<DataQualityOverviewConfigGap>
                columns={configGapColumns}
                dataSource={data.configGaps}
                rowKey="dimensionTableId"
                size="small"
                pagination={false}
                emptyText="当前配置完整，暂无待治理模型"
              />
            </div>
          </SectionCard>

          <SectionCard title="最近运行">
            <Table<DataQualityExecution>
              columns={recentColumns}
              dataSource={data.recentExecutions}
              rowKey="id"
              size="small"
              pagination={false}
              emptyText="暂无运行记录"
            />
          </SectionCard>
        </div>
      )}
    </QualityPageShell>
  );
}
