import { useQuery } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Empty,
  PageHeader,
  SectionCard,
  Segmented,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Table,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { EChart } from "@/app/operations/dashboard/echart";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  getDataServiceOverview,
  type DataServiceOverviewFailure,
  type DataServiceOverviewHotApi,
  type DataServiceOverviewTrendPoint,
} from "@/service/data-service";

import { DistributionBars } from "../components/distribution-bars";
import { formatCount, formatPercent } from "../shared";

const RANGE_ITEMS: Record<string, string> = {
  "24h": "近 24 小时",
  "7d": "近 7 天",
  "30d": "近 30 天",
};
const TREND_VIEWS = [
  { value: "chart", label: "图表" },
  { value: "table", label: "表格" },
];

export function DataServiceOverviewPage() {
  const [search, setSearch] = useSearchParams();
  const [trendView, setTrendView] = useState<"chart" | "table">("chart");
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const range = (search.get("range") as "24h" | "7d" | "30d" | null) ?? "24h";
  const activeRange = range in RANGE_ITEMS ? range : "24h";

  const query = useQuery({
    queryKey: ["data-service", scope, "overview", activeRange],
    queryFn: ({ signal }) => getDataServiceOverview(activeRange, signal),
    enabled: Boolean(scope),
  });
  const data = query.data;
  const hasCalls = (data?.totalCalls ?? 0) > 0;

  const trendOption = useMemo(
    () => ({
      animation: true,
      grid: { left: 16, right: 20, top: 36, bottom: 8, containLabel: true },
      legend: {
        top: 0,
        left: 0,
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { color: "#667085", fontSize: 11 },
      },
      tooltip: { trigger: "axis", confine: true },
      xAxis: {
        type: "category",
        boundaryGap: false,
        data: (data?.trend ?? []).map((point) => point.time),
        axisLine: { lineStyle: { color: "#e4e7ec" } },
        axisLabel: { color: "#667085", fontSize: 11 },
      },
      yAxis: {
        type: "value",
        minInterval: 1,
        splitLine: { lineStyle: { color: "#f2f4f7" } },
        axisLabel: { color: "#667085", fontSize: 11 },
      },
      series: [
        {
          name: "调用",
          type: "line",
          smooth: true,
          symbol: "none",
          data: (data?.trend ?? []).map((point) => point.calls),
          lineStyle: { width: 2, color: "#315EFB" },
          areaStyle: { color: "rgba(49, 94, 251, 0.1)" },
        },
        {
          name: "成功",
          type: "line",
          smooth: true,
          symbol: "none",
          data: (data?.trend ?? []).map((point) => point.successCalls),
          lineStyle: { width: 2, color: "#12B886" },
        },
        {
          name: "失败",
          type: "line",
          smooth: true,
          symbol: "none",
          data: (data?.trend ?? []).map((point) => point.failureCalls),
          lineStyle: { width: 2, color: "#E5484D" },
        },
      ],
    }),
    [data?.trend],
  );

  const hotColumns: TableColumns<DataServiceOverviewHotApi> = [
    {
      key: "name",
      title: "API",
      dataIndex: "name",
      minWidth: 200,
      render: (_v, r) => (
        <Link
          to={`/data-service/${r.apiId}`}
          className="text-[var(--yak-color-primary)] hover:underline"
        >
          {r.name}
        </Link>
      ),
    },
    {
      key: "path",
      title: "路径",
      dataIndex: "path",
      minWidth: 180,
      render: (_v, r) => <span className="font-mono text-xs">{r.path || "-"}</span>,
    },
    {
      key: "calls",
      title: "调用量",
      dataIndex: "calls",
      width: 100,
      align: "right",
      render: (_v, r) => formatCount(r.calls),
    },
    {
      key: "rate",
      title: "成功率",
      dataIndex: "successRate",
      width: 100,
      align: "right",
      render: (_v, r) => formatPercent(r.successRate),
    },
    {
      key: "avg",
      title: "平均耗时",
      dataIndex: "averageDurationMs",
      width: 120,
      align: "right",
      render: (_v, r) => `${formatCount(r.averageDurationMs)} ms`,
    },
    {
      key: "logs",
      title: "调用记录",
      width: 100,
      render: (_v, r) => (
        <Link
          to={`/data-service/logs?apiId=${r.apiId}`}
          className="text-xs text-[var(--yak-color-primary)] hover:underline"
        >
          查看日志
        </Link>
      ),
    },
  ];

  const trendColumns: TableColumns<DataServiceOverviewTrendPoint> = [
    { key: "time", title: "时间", dataIndex: "time", width: 140 },
    {
      key: "calls",
      title: "调用",
      dataIndex: "calls",
      width: 100,
      align: "right",
      render: (_v, r) => formatCount(r.calls),
    },
    {
      key: "successCalls",
      title: "成功",
      dataIndex: "successCalls",
      width: 100,
      align: "right",
      render: (_v, r) => formatCount(r.successCalls),
    },
    {
      key: "failureCalls",
      title: "失败",
      dataIndex: "failureCalls",
      width: 100,
      align: "right",
      render: (_v, r) => formatCount(r.failureCalls),
    },
    {
      key: "averageDurationMs",
      title: "平均耗时",
      dataIndex: "averageDurationMs",
      width: 120,
      align: "right",
      render: (_v, r) => `${formatCount(r.averageDurationMs)} ms`,
    },
  ];

  const failureColumns: TableColumns<DataServiceOverviewFailure> = [
    { key: "time", title: "时间", width: 170, render: (_v, r) => r.createTime || "-" },
    {
      key: "name",
      title: "API",
      minWidth: 180,
      render: (_v, r) => (
        <Link
          to={`/data-service/${r.apiId}`}
          className="text-[var(--yak-color-primary)] hover:underline"
        >
          {r.serviceName}
        </Link>
      ),
    },
    { key: "path", title: "路径", minWidth: 160, render: (_v, r) => r.servicePath },
    {
      key: "httpStatus",
      title: "HTTP",
      width: 80,
      align: "right",
      render: (_v, r) => (r.httpStatus != null ? r.httpStatus : "-"),
    },
    {
      key: "errorCode",
      title: "错误码",
      width: 90,
      render: (_v, r) => r.errorCode || "-",
    },
    {
      key: "duration",
      title: "耗时",
      width: 100,
      align: "right",
      render: (_v, r) => `${formatCount(r.durationMs)} ms`,
    },
    { key: "error", title: "错误", minWidth: 240, render: (_v, r) => r.errorMessage || "-" },
  ];

  const statusItems = (data?.statusDistribution ?? []).map((stat) => ({
    label: `HTTP ${stat.status}`,
    value: stat.calls,
    tone: (stat.status >= 500 ? "danger" : stat.status >= 400 ? "warning" : "success") as
      | "success"
      | "warning"
      | "danger",
  }));
  const errorItems = (data?.errorDistribution ?? []).map((stat) => ({
    label: `错误码 ${stat.code}`,
    value: stat.calls,
    tone: (stat.httpStatus != null && stat.httpStatus >= 400 && stat.httpStatus < 500
      ? "warning"
      : "danger") as "warning" | "danger",
  }));

  return (
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader
        title="API 计量"
        description="数据服务调用指标、趋势、热点 API 与近期失败（调用日志异步落库，统计约 1 秒延迟）"
        bordered
        className="px-6 max-md:px-4"
        extra={
          <Button
            size="sm"
            variant="secondary"
            isPending={query.isFetching}
            onClick={() => void query.refetch()}
          >
            <RefreshCw size={14} />
            刷新
          </Button>
        }
      />
      <div className="flex flex-col gap-4 p-6 max-md:p-4">
        <div className="flex items-center gap-2">
          <div className="w-40">
            <Select
              size="small"
              items={RANGE_ITEMS}
              value={activeRange}
              onValueChange={(value) =>
                setSearch(
                  (current) => {
                    const next = new URLSearchParams(current);
                    next.set("range", String(value));
                    return next;
                  },
                  { replace: true },
                )
              }
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {Object.entries(RANGE_ITEMS).map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{label}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>
        {query.isError ? (
          <div className="rounded border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
            概览加载失败
          </div>
        ) : null}
        <div className="grid grid-cols-2 gap-3 md:grid-cols-5">
          <Metric label="API 总数" value={formatCount(data?.apiTotal)} />
          <Metric
            label="运行中 / 停用"
            value={`${formatCount(data?.runningApis)} / ${formatCount(data?.stoppedApis)}`}
          />
          <Metric label="总调用" value={formatCount(data?.totalCalls)} />
          <Metric
            label="成功率"
            hint="成功率 = 成功调用 / 总调用（失败包含 4xx 与 5xx）"
            value={hasCalls ? formatPercent(data?.successRate) : "—"}
          />
          <Metric
            label="失败调用"
            hint="失败调用 = 调用方错误（4xx）+ 服务端失败（5xx）"
            value={formatCount(data?.failureCalls)}
          />
          <Metric
            label="调用方错误（4xx）"
            hint="参数校验、鉴权、限流、路径不存在等 4xx 失败"
            value={formatCount(data?.clientErrorCalls)}
          />
          <Metric
            label="服务端失败（5xx）"
            hint="SQL 执行失败、超时、服务端错误等 5xx 失败"
            value={formatCount(data?.serverFailureCalls)}
          />
          <Metric label="平均耗时" value={`${formatCount(data?.averageDurationMs)} ms`} />
          <Metric label="返回总行数" value={formatCount(data?.totalRows)} />
          <Metric label="时间范围" value={RANGE_ITEMS[activeRange]} />
        </div>
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          <SectionCard title="状态码分布">
            <DistributionBars items={statusItems} emptyText="当前时间范围内暂无调用状态数据" />
          </SectionCard>
          <SectionCard title="错误码分布">
            <DistributionBars items={errorItems} emptyText="当前时间范围内暂无失败调用" />
          </SectionCard>
        </div>
        <SectionCard title="调用趋势">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <span className="text-xs text-black/45">按时间桶统计调用量、成功与失败次数</span>
            <Segmented
              value={trendView}
              options={TREND_VIEWS}
              onValueChange={(value) => setTrendView(value as "chart" | "table")}
            />
          </div>
          {!hasCalls ? (
            <Empty
              title="暂无调用数据"
              description="当前时间范围内没有调用记录"
              className="min-h-48"
            />
          ) : trendView === "chart" ? (
            <EChart option={trendOption} className="h-64" ariaLabel="调用趋势图" />
          ) : (
            <Table
              columns={trendColumns}
              dataSource={data?.trend ?? []}
              rowKey="time"
              bordered
              pagination={false}
              emptyText="暂无调用数据"
            />
          )}
        </SectionCard>
        <SectionCard title="热点 API">
          <Table
            columns={hotColumns}
            dataSource={data?.hotApis ?? []}
            rowKey="apiId"
            bordered
            pagination={false}
            emptyText="当前时间范围内暂无 API 调用"
          />
        </SectionCard>
        <SectionCard title="近期失败">
          <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-2">
              <Badge tone="danger">{formatCount(data?.failureCalls)} 次失败</Badge>
              <Badge tone="warning">4xx {formatCount(data?.clientErrorCalls)}</Badge>
              <Badge tone="danger">5xx {formatCount(data?.serverFailureCalls)}</Badge>
            </div>
            <Link
              to="/data-service/logs?result=FAILURE"
              className="text-xs text-[var(--yak-color-primary)] hover:underline"
            >
              查看全部失败调用
            </Link>
          </div>
          <Table
            columns={failureColumns}
            dataSource={data?.recentFailures ?? []}
            rowKey="id"
            bordered
            pagination={false}
            emptyText="当前时间范围内暂无失败调用"
          />
        </SectionCard>
      </div>
    </div>
  );
}

function Metric({ label, value, hint }: { label: string; value: string | number; hint?: string }) {
  return (
    <div className="rounded border border-black/5 p-3" title={hint}>
      <div className="flex items-center gap-1 text-xs text-black/45">
        <span>{label}</span>
        {hint ? (
          <span className="cursor-help text-black/30" aria-label={hint} title={hint}>
            ?
          </span>
        ) : null}
      </div>
      <div className="mt-1 text-lg font-semibold">{value}</div>
    </div>
  );
}
