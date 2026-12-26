import { Card, Segmented } from "@yak-ops/yak-ui";
import type { EChartsCoreOption } from "echarts/core";
import { useMemo, type ReactNode } from "react";
import { Link } from "react-router-dom";

import type { DataQualityOverview, DataQualityExecutionStatus } from "@/service/data-quality";
import type { QualityListPath } from "../published-sources";
import { formatRate } from "../components/quality-metrics";
import { QualityTrendCanvas, QualityTrendChart } from "../components/quality-trend-chart";
import { executionStatusLabel, QUALITY_DIMENSION_OPTIONS } from "../presentation";

export function DashboardPanel({
  title,
  extra,
  children,
}: {
  title: string;
  extra?: ReactNode;
  children: ReactNode;
}) {
  return (
    <Card className="@container flex min-w-0 flex-col rounded-sm p-4">
      <div className="mb-3 flex min-h-8 flex-wrap items-center justify-between gap-2">
        <h2 className="text-sm font-semibold">{title}</h2>
        {extra}
      </div>
      {children}
    </Card>
  );
}

function Ring({
  total,
  label,
  slices,
}: {
  total: string | number;
  label: string;
  slices: { value: number; color: string }[];
}) {
  const sum = slices.reduce((n, item) => n + Number(item.value), 0);
  let offset = 0;
  return (
    <div className="relative grid aspect-square w-36 shrink-0 place-items-center @min-[650px]:w-44">
      <svg
        viewBox="0 0 100 100"
        aria-hidden="true"
        className="absolute inset-0 size-full -rotate-90"
        fill="none"
        strokeWidth="8"
      >
        <circle cx="50" cy="50" r="45" stroke="var(--yak-color-surface-muted)" />
        {sum > 0 &&
          slices.map(({ value, color }) => {
            const length = (value * 100) / sum;
            const start = offset;
            offset += length;
            return (
              value > 0 && (
                <circle
                  key={color}
                  cx="50"
                  cy="50"
                  r="45"
                  stroke={color}
                  pathLength="100"
                  strokeDasharray={`${length} 100`}
                  strokeDashoffset={-start}
                />
              )
            );
          })}
      </svg>
      <div className="text-center">
        <div className="text-2xl font-semibold tabular-nums @min-[650px]:text-3xl">{total}</div>
        <div className="mt-1 text-xs text-[var(--yak-color-text-secondary)]">{label}</div>
      </div>
    </div>
  );
}

function PassRates({ data }: { data: DataQualityOverview }) {
  const dimensions = new Map(data.dimensions.map((item) => [item.qualityDimension, item] as const));
  return (
    <DashboardPanel title="质量维度通过率">
      <div className="flex flex-1 flex-col items-center justify-evenly gap-6 @min-[400px]:flex-row">
        <Ring
          total={formatRate(data.passRate)}
          label="表质量通过率"
          slices={[
            {
              value: data.checkedTableCount - data.problemTableCount,
              color: "var(--yak-color-primary)",
            },
            { value: data.problemTableCount, color: "var(--yak-color-surface-muted)" },
          ]}
        />
        <div className="w-full max-w-md flex-1 space-y-3">
          {QUALITY_DIMENSION_OPTIONS.map(([key, label]) => {
            const stat = dimensions.get(key);
            if (key === "CUSTOM" && !stat) return null;
            return (
              <div key={key} className="text-xs">
                <div className="mb-1.5 flex items-baseline gap-3 tabular-nums">
                  <span>{label}</span>
                  <span
                    className="text-[var(--yak-color-text-secondary)]"
                    title="通过规则数 / 已检测规则数"
                  >
                    {stat?.detectedCount ? `${stat.passedCount} / ${stat.detectedCount}` : "— / —"}
                  </span>
                  <span className="ml-auto font-medium">{formatRate(stat?.passRate)}</span>
                </div>
                <div className="h-1.5 overflow-hidden rounded-full bg-[var(--yak-color-surface-muted)]">
                  <div
                    className="h-full rounded-full bg-[var(--yak-color-primary)]"
                    style={{ width: `${(stat?.passRate ?? 0) * 100}%` }}
                  />
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </DashboardPanel>
  );
}

function FocusMetric({
  label,
  value,
  children,
  to,
}: {
  label: string;
  value: number;
  children: ReactNode;
  to?: string;
}) {
  const content = (
    <>
      <div className="text-[var(--yak-color-text-secondary)]">{label}</div>
      <div className="my-1.5 text-2xl font-semibold tabular-nums">{value}</div>
      <div className="flex flex-wrap gap-x-3 leading-5 text-[var(--yak-color-text-secondary)]">
        {children}
      </div>
    </>
  );
  const style =
    "flex flex-col justify-center rounded-sm bg-[var(--yak-color-surface)] px-4 py-3 text-xs";
  return to ? (
    <Link
      to={to}
      className={
        style + " hover:bg-[var(--yak-color-primary)]/5 hover:text-[var(--yak-color-primary)]"
      }
    >
      {content}
    </Link>
  ) : (
    <div className={style}>{content}</div>
  );
}

export function OverviewHighlights({
  data,
  listPath,
  tables,
  onChange,
}: {
  data: DataQualityOverview;
  tables: boolean;
  listPath: QualityListPath;
  onChange: (value: string) => void;
}) {
  const problems = listPath("executions", "view=rule&problemOnly=true");
  return (
    <>
      <PassRates data={data} />
      <DashboardPanel
        title="重点关注"
        extra={
          <Segmented
            aria-label="统计对象"
            className="bg-[var(--yak-color-surface-muted)]"
            value={tables ? "table" : "rule"}
            options={[
              { value: "rule", label: "规则" },
              { value: "table", label: "表" },
            ]}
            onValueChange={onChange}
          />
        }
      >
        <div className="grid flex-1 gap-3 @min-[340px]:grid-cols-2">
          {tables ? (
            <FocusMetric
              label="已配置规则表数"
              value={data.configuredTableCount}
              to={listPath("tables")}
            >
              <span>已发布 {data.publishedTableCount}</span>
              <span>已启用 {data.enabledRuleTableCount}</span>
            </FocusMetric>
          ) : (
            <FocusMetric label="已检测规则数" value={data.detectedRuleCount}>
              <span>通过 {data.passedRuleCount}</span>
              <span>
                通过率{" "}
                {formatRate(
                  data.detectedRuleCount ? data.passedRuleCount / data.detectedRuleCount : null,
                )}
              </span>
            </FocusMetric>
          )}
          <FocusMetric
            label={tables ? "质量问题表数" : "问题规则数"}
            value={tables ? data.problemTableCount : data.detectedRuleCount - data.passedRuleCount}
            to={problems}
          >
            {tables ? (
              <>
                <span>已检测 {data.checkedTableCount}</span>
                <span>通过 {data.checkedTableCount - data.problemTableCount}</span>
              </>
            ) : (
              <>
                <span>红色 {data.redRuleCount}</span>
                <span>橙色 {data.orangeRuleCount}</span>
                <span>校验失败 {data.checkFailedRuleCount}</span>
              </>
            )}
          </FocusMetric>
          {(["strong", "weak"] as const).map((severity) => {
            const name = severity === "strong" ? "强规则" : "弱规则";
            return (
              <FocusMetric
                key={severity}
                label={name + (tables ? "问题表数" : "问题数")}
                value={
                  tables
                    ? data[`${severity}ProblemTableCount` as const]
                    : data[`${severity}ProblemCount` as const]
                }
                to={problems + "&severity=" + severity.toUpperCase()}
              >
                {tables ? (
                  <span>问题规则 {data[`${severity}ProblemCount` as const]} 条</span>
                ) : (
                  <>
                    <span>
                      红色{" "}
                      <b className="text-[var(--yak-components-danger-text)]">
                        {data[`${severity}RedRuleCount` as const]}
                      </b>
                    </span>
                    <span>
                      橙色{" "}
                      <b className="text-[var(--yak-components-badge-warning-text)]">
                        {data[`${severity}OrangeRuleCount` as const]}
                      </b>
                    </span>
                    <span>校验失败 {data[`${severity}CheckFailedRuleCount` as const]}</span>
                  </>
                )}
              </FocusMetric>
            );
          })}
        </div>
      </DashboardPanel>
    </>
  );
}

const statuses: { status: DataQualityExecutionStatus; color: string }[] = [
  { status: "SUCCESS", color: "#16a37a" },
  { status: "RUNNING", color: "#3866f5" },
  { status: "WAITING", color: "#e7a338" },
  { status: "FAILED", color: "#e35454" },
  { status: "CANCELED", color: "#98a2b3" },
];

export function ExecutionAnalysis({
  recordsUrl,
  data,
  rules,
  onChange,
}: {
  data: DataQualityOverview;
  recordsUrl: string;
  rules: boolean;
  onChange: (value: string) => void;
}) {
  const { option, slices, total } = useMemo(() => {
    const days = new Map<string, Partial<Record<DataQualityExecutionStatus, number>>>();
    for (const { businessDate, executionStatus, executionCount } of data.executionTrend) {
      const counts: Partial<Record<DataQualityExecutionStatus, number>> =
        days.get(businessDate) ?? {};
      counts[executionStatus] = Number(executionCount);
      days.set(businessDate, counts);
    }
    const dates = Array.from(days.keys()).sort();
    const slices = statuses.map(({ status, color }) => {
      const counts = dates.map((date) => days.get(date)?.[status] ?? 0);
      return {
        name: executionStatusLabel(status),
        color,
        counts,
        value: counts.reduce((n, count) => n + count, 0),
      };
    });
    const option: EChartsCoreOption = {
      animation: false,
      grid: { top: 40, left: 44, right: 24, bottom: 30 },
      tooltip: { trigger: "axis" },
      legend: { top: 0, type: "scroll" },
      xAxis: { type: "category", data: dates, axisLabel: { hideOverlap: true } },
      yAxis: { type: "value", minInterval: 1 },
      series: slices.map(({ name, color, counts }) => ({
        name,
        type: "bar",
        stack: "status",
        barMaxWidth: 30,
        itemStyle: { color },
        data: counts,
      })),
    };
    return { option, slices, total: slices.reduce((n, item) => n + item.value, 0) };
  }, [data.executionTrend]);
  return (
    <>
      <DashboardPanel
        title={rules ? "规则结果趋势" : "实例趋势分析"}
        extra={
          <Segmented
            className="bg-[var(--yak-color-surface-muted)]"
            aria-label="趋势类型"
            value={rules ? "rules" : "instances"}
            options={[
              { value: "instances", label: "监控实例" },
              { value: "rules", label: "规则结果" },
            ]}
            onValueChange={onChange}
          />
        }
      >
        <div className="grid min-h-52 items-center">
          {rules ? (
            <QualityTrendChart points={data.trend} className="h-52" />
          ) : total ? (
            <QualityTrendCanvas
              option={option}
              ariaLabel="按业务日期统计的监控实例趋势"
              className="h-52 min-w-0"
            />
          ) : (
            <p className="text-center text-xs text-[var(--yak-components-muted-text)]">
              暂无监控实例
            </p>
          )}
        </div>
      </DashboardPanel>
      <DashboardPanel
        title="实例运行状态"
        extra={
          <Link className="text-xs text-[var(--yak-color-primary)] hover:underline" to={recordsUrl}>
            运行记录
          </Link>
        }
      >
        <div className="flex flex-1 flex-col items-center justify-evenly gap-6 @min-[400px]:flex-row">
          <Ring total={total} label="监控实例" slices={slices} />
          <div className="w-full max-w-xs flex-1 space-y-4 text-xs tabular-nums">
            {slices.map(({ name, color, value }) => (
              <div key={name} className="flex items-center gap-2">
                <span className="size-2 rounded-full" style={{ backgroundColor: color }} />
                {name}
                <strong className="ml-auto">{value}</strong>
                <span className="w-14 text-right text-[var(--yak-color-text-secondary)]">
                  {formatRate(total ? value / total : null)}
                </span>
              </div>
            ))}
          </div>
        </div>
      </DashboardPanel>
    </>
  );
}
