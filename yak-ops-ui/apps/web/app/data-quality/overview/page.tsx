import { useQuery } from "@tanstack/react-query";
import { Badge, Button, Skeleton } from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { Link } from "react-router-dom";

import { getQualityOverview } from "@/service/data-quality";
import { DataQualityExecutionTable } from "../executions/execution-table";
import { QualityTrendStrip } from "./trend-strip";
import { QualityPageShell } from "../components/quality-page-shell";
import { QualityLoadError } from "../components/quality-page-state";
import { qualityKeys, useQualityScope } from "../query-keys";

function MetricCard({
  label,
  value,
  suffix,
  tone,
}: {
  label: string;
  value: number;
  suffix?: string;
  tone?: "default" | "success" | "danger" | "warning";
}) {
  const valueClass =
    tone === "success"
      ? "text-[var(--yak-components-toast-success)]"
      : tone === "danger"
        ? "text-[var(--yak-components-danger-text)]"
        : tone === "warning"
          ? "text-[var(--yak-components-toast-warning)]"
          : "text-[var(--yak-components-panel-text)]";
  return (
    <div className="rounded-md border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] p-4">
      <div className="text-xs text-[var(--yak-components-muted-text)]">{label}</div>
      <div className={`mt-2 text-2xl font-semibold tabular-nums ${valueClass}`}>
        {value.toLocaleString("zh-CN")}
        {suffix ? (
          <span className="ml-1 text-xs font-normal text-[var(--yak-components-muted-text)]">
            {suffix}
          </span>
        ) : null}
      </div>
    </div>
  );
}

export function DataQualityOverviewPage() {
  const scope = useQualityScope();
  const query = useQuery({
    queryKey: qualityKeys.overview(scope),
    queryFn: ({ signal }) => getQualityOverview(signal),
    enabled: Boolean(scope),
    refetchInterval: (current) =>
      current.state.data && current.state.data.activeExecutionCount > 0 ? 5000 : false,
  });

  if (query.isError) {
    return (
      <QualityPageShell title="数据质量">
        <QualityLoadError
          message={query.error instanceof Error ? query.error.message : "质量概览加载失败"}
          onRetry={() => void query.refetch()}
        />
      </QualityPageShell>
    );
  }

  const data = query.data;
  return (
    <QualityPageShell
      title="数据质量"
      extra={
        <Button
          size="sm"
          variant="secondary"
          isDisabled={query.isFetching}
          onClick={() => void query.refetch()}
        >
          <RefreshCw size={14} className={query.isFetching ? "animate-spin" : undefined} />
          刷新
        </Button>
      }
    >
      <div className="min-h-0 flex-1 space-y-5 overflow-y-auto">
        {query.isPending || !data ? (
          <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
            {Array.from({ length: 8 }).map((_, index) => (
              <Skeleton key={index} className="h-[92px] rounded-md" />
            ))}
          </div>
        ) : (
          <>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2 text-sm text-[var(--yak-components-muted-text)]">
                <span>监控任务</span>
                <Badge tone="info">{data.enabledMonitorCount} 已启用</Badge>
                <Badge>{data.disabledMonitorCount} 已停用</Badge>
              </div>
              <div className="flex gap-2">
                <Link
                  to="/data-quality/monitors"
                  className="text-sm text-[var(--yak-color-primary)] hover:underline"
                >
                  监控任务
                </Link>
                <Link
                  to="/data-quality/executions"
                  className="text-sm text-[var(--yak-color-primary)] hover:underline"
                >
                  执行记录
                </Link>
              </div>
            </div>

            <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
              <MetricCard label="监控任务" value={data.monitorCount} />
              <MetricCard label="最近通过" value={data.monitorPassedCount} tone="success" />
              <MetricCard label="最近未通过" value={data.monitorNotPassedCount} tone="danger" />
              <MetricCard
                label="最近异常 / 未运行"
                value={data.monitorErrorCount + data.monitorNotRunCount}
                tone="warning"
              />
            </div>

            <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
              <MetricCard label="执行总数" value={data.executionCount} />
              <MetricCard label="运行中" value={data.activeExecutionCount} tone="warning" />
              <MetricCard label="通过" value={data.passedExecutionCount} tone="success" />
              <MetricCard
                label="未通过 / 异常"
                value={data.notPassedExecutionCount + data.errorExecutionCount}
                tone="danger"
              />
            </div>

            <QualityTrendStrip points={data.trend ?? []} />

            <section className="space-y-2">
              <div className="flex items-center justify-between">
                <h2 className="text-sm font-medium text-[var(--yak-components-panel-text)]">
                  最近执行
                </h2>
                <Link
                  to="/data-quality/executions"
                  className="text-xs text-[var(--yak-color-primary)] hover:underline"
                >
                  查看全部
                </Link>
              </div>
              <DataQualityExecutionTable records={data.recentExecutions} emptyText="暂无执行记录" />
            </section>

            <section className="space-y-2">
              <div className="flex items-center justify-between">
                <h2 className="text-sm font-medium text-[var(--yak-components-panel-text)]">
                  最近失败
                </h2>
                <Link
                  to="/data-quality/executions?result=NOT_PASSED"
                  className="text-xs text-[var(--yak-color-primary)] hover:underline"
                >
                  查看未通过记录
                </Link>
              </div>
              <DataQualityExecutionTable records={data.recentFailures} emptyText="暂无失败记录" />
            </section>
          </>
        )}
      </div>
    </QualityPageShell>
  );
}
