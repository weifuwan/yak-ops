import { useQuery } from "@tanstack/react-query";
import {
  Alert,
  Empty,
  SectionCard,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";
import { useMemo, useState } from "react";

import { EChart } from "@/app/operations/dashboard/echart";
import { getDataServiceMetrics } from "@/service/data-service";

import { DistributionBars } from "../components/distribution-bars";
import { formatCount, formatPercent } from "../shared";

const RANGE_ITEMS: Record<string, string> = {
  "24h": "近 24 小时",
  "7d": "近 7 天",
  "30d": "近 30 天",
};

export function RuntimeTrendPanel({ apiId, scope }: { apiId: number; scope: string }) {
  const [range, setRange] = useState<"24h" | "7d" | "30d">("24h");
  const queryKey = ["data-service", scope, "metrics", apiId, range] as const;
  const query = useQuery({
    queryKey,
    queryFn: ({ signal }) => getDataServiceMetrics(apiId, range, signal),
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
    tone: "danger" as const,
  }));

  return (
    <SectionCard title="调用趋势与状态分布">
      {query.isError ? (
        <Alert className="mb-3">
          <span>调用指标加载失败：{(query.error as Error)?.message || ""}</span>
        </Alert>
      ) : null}
      <div className="mb-3 flex flex-wrap items-center gap-3">
        <div className="w-36">
          <Select
            size="small"
            items={RANGE_ITEMS}
            value={range}
            onValueChange={(value) => setRange(value as "24h" | "7d" | "30d")}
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
        <span className="text-xs text-black/45">
          总调用 {formatCount(data?.totalCalls)} · 成功率 {formatPercent(data?.successRate)} ·
          平均耗时 {formatCount(data?.averageDurationMs)} ms
        </span>
      </div>
      {!hasCalls ? (
        <Empty title="暂无调用数据" description="当前时间范围内没有调用记录" className="min-h-40" />
      ) : (
        <div className="flex flex-col gap-4">
          <EChart option={trendOption} className="h-56" ariaLabel="单 API 调用趋势图" />
          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            <div>
              <div className="mb-2 text-xs font-medium">状态码分布</div>
              <DistributionBars items={statusItems} emptyText="暂无状态码数据" />
            </div>
            <div>
              <div className="mb-2 text-xs font-medium">错误码分布</div>
              <DistributionBars items={errorItems} emptyText="暂无失败调用" />
            </div>
          </div>
        </div>
      )}
    </SectionCard>
  );
}
