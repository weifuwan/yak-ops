import { getLocalTimeZone, parseDate, today, type CalendarDate } from "@internationalized/date";
import { useQuery } from "@tanstack/react-query";
import {
  Badge,
  Calendar,
  DateField,
  DateI18nProvider,
  DatePicker,
  Skeleton,
  Table,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { Link, useSearchParams } from "react-router-dom";
import type { ReactNode } from "react";
import {
  getQualityOverview,
  type DataQualityOverview,
  type DataQualityOverviewProblemRule,
  type DataQualityTable,
} from "@/service/data-quality";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { DimensionBar, formatRate } from "../../components/quality-metrics";
import { QualityLoadError } from "../../components/quality-page-state";
import { QualityTrendChart } from "../../components/quality-trend-chart";
import {
  formatDate,
  QUALITY_DIMENSION_OPTIONS,
  resultLabel,
  resultTone,
  SEVERITY_LABELS,
  severityTone,
} from "../../presentation";
import { DimensionAnalysis } from "./dimension-analysis";

const ranges = [
  ["yesterday", "昨日"],
  ["dayBefore", "前日"],
  ["7d", "近 7 天"],
] as const;
const muted = "text-[var(--yak-components-muted-text)]";
const segment =
  "cursor-pointer border-r border-[var(--yak-components-panel-border)] px-3 py-1 text-xs last:border-0 hover:bg-[var(--yak-color-hover)] aria-pressed:bg-[var(--yak-color-primary)] aria-pressed:text-white";
const group =
  "inline-flex overflow-hidden rounded-sm border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)]";
const grid = "grid gap-2 @min-[1150px]:grid-cols-2";
const card =
  "min-w-0 rounded-sm border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] p-4";
function reportDates(search: URLSearchParams) {
  const now = today(getLocalTimeZone());
  const value = search.get("reportDate");
  if (value) {
    try {
      const date = parseDate(value);
      return { start: date, end: date, range: "custom" };
    } catch {
      /* Ignore invalid URL dates. */
    }
  }
  const range = ranges.find(([id]) => id === search.get("reportRange"))?.[0] ?? "yesterday";
  const end = range === "7d" ? now : now.subtract({ days: range === "dayBefore" ? 2 : 1 });
  return { range, end, start: range === "7d" ? now.subtract({ days: 6 }) : end };
}

function ReportDatePicker({
  date,
  onChange,
}: {
  date: CalendarDate;
  onChange: (date: string) => void;
}) {
  return (
    <DateI18nProvider locale="zh-CN">
      <DatePicker<CalendarDate>
        aria-label="报告日期"
        granularity="day"
        value={date}
        onChange={(next) => {
          if (next) onChange(next.toString());
        }}
        className="w-48"
      >
        <DateField.Group fullWidth variant="outlined">
          <DateField.Input className="min-w-0 px-2">
            {(segment) => <DateField.Segment segment={segment} />}
          </DateField.Input>
          <DateField.Suffix>
            <DatePicker.Trigger aria-label="选择报告日期">
              <DatePicker.TriggerIndicator />
            </DatePicker.Trigger>
          </DateField.Suffix>
        </DateField.Group>
        <DatePicker.Popover className="w-auto">
          <Calendar aria-label="报告日期" firstDayOfWeek="mon">
            <Calendar.Header>
              <Calendar.NavButton slot="previous" aria-label="上个月" />
              <Calendar.Heading />
              <Calendar.NavButton slot="next" aria-label="下个月" />
            </Calendar.Header>
            <Calendar.Grid>
              <Calendar.GridHeader>
                {(day) => <Calendar.HeaderCell>{day}</Calendar.HeaderCell>}
              </Calendar.GridHeader>
              <Calendar.GridBody>{(date) => <Calendar.Cell date={date} />}</Calendar.GridBody>
            </Calendar.Grid>
          </Calendar>
        </DatePicker.Popover>
      </DatePicker>
    </DateI18nProvider>
  );
}

function FocusMetric({
  label,
  value,
  children,
}: {
  label: string;
  value: ReactNode;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-2 rounded-sm bg-[var(--yak-color-surface)] p-3">
      <span className={muted}>{label}</span>
      <strong className="flex min-h-8 items-center text-2xl font-normal tabular-nums">
        {value ?? <Skeleton width={48} height={22} />}
      </strong>
      <div className={muted}>{children ?? <Skeleton width="60%" height={16} />}</div>
    </div>
  );
}
function Highlights({ table, data }: { table?: DataQualityTable; data?: DataQualityOverview }) {
  const detected = data?.detectedRuleCount;
  const rate = data && detected ? data.passedRuleCount / detected : null;
  return (
    <div className={grid}>
      <section className={card + " flex flex-col"}>
        <h2 className="text-sm font-semibold">质量维度通过率</h2>
        <div className="flex flex-1 items-center justify-evenly gap-6 py-3 @max-[560px]:flex-col">
          <div className="relative mx-4 size-48 shrink-0">
            <svg className="size-full -rotate-90" viewBox="0 0 100 100" aria-hidden="true">
              <circle
                cx="50"
                cy="50"
                r="45"
                fill="none"
                stroke="var(--yak-color-surface-muted)"
                strokeWidth="9"
              />
              <circle
                cx="50"
                cy="50"
                r="45"
                fill="none"
                stroke="var(--yak-color-primary)"
                strokeWidth="9"
                pathLength={100}
                strokeDasharray={`${(rate ?? 0) * 100} 100`}
              />
            </svg>
            <div className="absolute inset-0 flex flex-col items-center justify-center gap-2">
              <strong className="flex h-9 items-center text-3xl font-normal">
                {data ? formatRate(rate) : <Skeleton width={78} height={26} />}
              </strong>
              <span className={muted}>表内规则通过率</span>
            </div>
          </div>
          <div className="w-full max-w-[58%] space-y-2 @max-[560px]:max-w-none">
            {QUALITY_DIMENSION_OPTIONS.map(([key, label]) => {
              if (!data)
                return key === "CUSTOM" ? null : (
                  <div key={key} className="space-y-1">
                    <div className="flex items-center justify-between">
                      {label}
                      <Skeleton width={72} height={12} />
                    </div>
                    <Skeleton height={8} className="rounded-full" />
                  </div>
                );
              const item = data.dimensions.find((d) => d.qualityDimension === key);
              return key === "CUSTOM" && !item ? null : (
                <DimensionBar
                  key={key}
                  label={label}
                  detected={item?.detectedCount ?? 0}
                  passed={item?.passedCount ?? 0}
                  passRate={item?.passRate}
                />
              );
            })}
          </div>
        </div>
      </section>
      <section className={card}>
        <h2 className="mb-3 text-sm font-semibold">重点关注</h2>
        <div className="grid grid-cols-2 gap-2 @max-[420px]:grid-cols-1">
          <FocusMetric label="总质量规则数" value={table && (table.ruleCount ?? 0)}>
            {table && <>已启用规则数：{table.enabledRuleCount ?? 0}</>}
          </FocusMetric>
          <FocusMetric
            label="问题质量规则数"
            value={data && (detected ? detected - data.passedRuleCount : "—")}
          >
            {data && (
              <>
                已检测 {detected} 条 · 通过 {data.passedRuleCount} 条
              </>
            )}
          </FocusMetric>
          {(["strong", "weak"] as const).map((key) => (
            <FocusMetric
              key={key}
              label={key === "strong" ? "问题强规则数" : "问题弱规则数"}
              value={data && (detected ? data[`${key}ProblemCount`] : "—")}
            >
              {data && (
                <div className="flex flex-wrap gap-x-3 gap-y-1">
                  <span>
                    红色异常{" "}
                    <b className="text-[var(--yak-components-danger-text)]">
                      {data[`${key}RedRuleCount`]}
                    </b>
                  </span>
                  <span>
                    橙色异常 <b className="text-amber-600">{data[`${key}OrangeRuleCount`]}</b>
                  </span>
                  <span>校验失败 {data[`${key}CheckFailedRuleCount`]}</span>
                </div>
              )}
            </FocusMetric>
          ))}
        </div>
      </section>
    </div>
  );
}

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

export function TableReport({ tableId, table }: { tableId: string; table?: DataQualityTable }) {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const { start, end, range } = reportDates(search);
  const params = {
    dimensionTableId: tableId,
    startDate: start.toString(),
    endDate: end.toString(),
  };
  const query = useQuery({
    queryKey: [...qualityKeys.overview(scope), "table", params],
    queryFn: ({ signal }) => getQualityOverview(params, signal),
    staleTime: 30000,
  });
  const data = query.data;
  function setDate(range: string, date?: string) {
    const next = new URLSearchParams(search);
    if (date) next.set("reportDate", date);
    else next.delete("reportDate");
    if (range === "custom" || range === "yesterday") next.delete("reportRange");
    else next.set("reportRange", range);
    setSearch(next, { replace: true });
  }
  const dimensions = QUALITY_DIMENSION_OPTIONS.filter(
    ([key]) =>
      key !== "CUSTOM" ||
      data?.dimensions.some((d) => d.qualityDimension === key) ||
      data?.dimensionTrend.some((d) => d.qualityDimension === key),
  );
  const dimension = dimensions.find(([key]) => key === search.get("reportDimension"))?.[0];
  function selectDimension(key?: string) {
    const next = new URLSearchParams(search);
    if (key) next.set("reportDimension", key);
    else next.delete("reportDimension");
    setSearch(next, { replace: true });
  }
  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center justify-end gap-2">
        {range === "7d" && (
          <span className={muted}>
            {params.startDate} 至 {params.endDate}
          </span>
        )}
        <div className={group}>
          {ranges.map(([key, label]) => (
            <button
              key={key}
              type="button"
              className={segment}
              aria-pressed={range === key}
              onClick={() => setDate(key)}
            >
              {label}
            </button>
          ))}
        </div>
        <ReportDatePicker date={end} onChange={(date) => setDate("custom", date)} />
      </div>
      {query.isError ? (
        <QualityLoadError message={query.error.message} onRetry={() => void query.refetch()} />
      ) : (
        <div className="space-y-2" aria-busy={query.isPending}>
          <Highlights table={table} data={data} />
          <div className="overflow-x-auto">
            <div className={group + " whitespace-nowrap"}>
              <button
                type="button"
                className={segment}
                aria-pressed={!dimension}
                onClick={() => selectDimension()}
              >
                全部
              </button>
              {dimensions.map(([key, label]) => (
                <button
                  key={key}
                  type="button"
                  className={segment}
                  aria-pressed={dimension === key}
                  onClick={() => selectDimension(key)}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>
          <div className={grid}>
            <DimensionAnalysis
              data={data}
              dimensions={dimensions}
              selected={dimension}
              onSelect={selectDimension}
              end={end}
              cardClass={card}
            />
          </div>
          <section className={card}>
            <h2 className="mb-3 text-sm font-semibold">问题规则（近期）</h2>
            <Table<DataQualityOverviewProblemRule>
              columns={reportProblemColumns}
              loading={query.isPending}
              dataSource={data?.problemRules.filter(
                (item) => !dimension || item.qualityDimension === dimension,
              )}
              rowKey={(item) => item.ruleId ?? item.ruleName ?? ""}
              size="small"
              pagination={false}
              scroll={{ x: true }}
              className="@container"
              emptyClassName="sticky left-0 w-[100cqw]"
              emptyText="暂无匹配的问题规则"
            />
          </section>
          <section className={card}>
            <h2 className="mb-3 text-sm font-semibold">规则结果趋势</h2>
            {data ? <QualityTrendChart points={data.trend} /> : <Skeleton height={240} />}
          </section>
        </div>
      )}
    </div>
  );
}
