import { useMemo } from "react";
import type { EChartsCoreOption } from "echarts/core";

import { EChart } from "@/app/operations/dashboard/echart";
import type { DataSyncOffsetPoint } from "@/service/data-sync";

const offsetTypeLabel: Record<string, string> = {
  BINLOG: "MySQL Binlog",
  WAL_LSN: "PostgreSQL WAL LSN",
  SCN: "Oracle SCN",
};

function timeText(value: number) {
  return new Date(value).toLocaleString("zh-CN", {
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
  });
}

export function OffsetTrendChart({ points }: { points: DataSyncOffsetPoint[] }) {
  const validPoints = useMemo(
    () =>
      [...points]
        .filter(
          (point) =>
            Number.isFinite(point.collectedAt) &&
            Number.isFinite(Number(point.positionDelta)) &&
            Boolean(point.displayValue),
        )
        .sort((left, right) => left.collectedAt - right.collectedAt),
    [points],
  );

  const latest = validPoints[validPoints.length - 1];
  const seriesGroups = useMemo(() => {
    const groups = new Map<string, DataSyncOffsetPoint[]>();
    for (const point of validPoints) {
      const key = point.sourceKey || "Source";
      const group = groups.get(key) ?? [];
      group.push(point);
      groups.set(key, group);
    }
    return [...groups.entries()];
  }, [validPoints]);

  const option = useMemo<EChartsCoreOption>(() => ({
    animation: false,
    grid: { left: 18, top: 18, right: 24, bottom: 24, containLabel: true },
    tooltip: {
      trigger: "axis",
      formatter: (raw: unknown) => {
        const entries = Array.isArray(raw) ? raw : [raw];
        return entries
          .map((entry) => {
            const item = entry as {
              axisValueLabel?: string;
              marker?: string;
              seriesName?: string;
              data?: { displayValue?: string; offsetType?: string; unit?: string };
            };
            return [
              item.axisValueLabel ?? "",
              (item.marker ?? "") + (item.seriesName ?? ""),
              item.data?.displayValue ?? "—",
            ].join("<br/>");
          })
          .join("<br/><br/>");
      },
    },
    xAxis: {
      type: "time",
      axisTick: { show: false },
      axisLabel: { color: "#98a2b3" },
      splitLine: { show: false },
    },
    yAxis: {
      type: "value",
      min: 0,
      name: "相对起始位置",
      nameTextStyle: { color: "#98a2b3", fontSize: 11 },
      axisLabel: {
        color: "#98a2b3",
        formatter: (value: number) => Number(value).toLocaleString("zh-CN"),
      },
      splitLine: { lineStyle: { color: "#eff0f2" } },
    },
    legend: {
      show: seriesGroups.length > 1,
      type: "scroll",
      textStyle: { color: "#667085", fontSize: 11 },
    },
    series: seriesGroups.map(([sourceKey, samples]) => ({
      name: sourceKey,
      type: "line",
      smooth: false,
      showSymbol: samples.length === 1,
      symbolSize: 5,
      connectNulls: false,
      data: samples.map((point) => ({
        value: [point.collectedAt, Number(point.positionDelta)],
        displayValue: point.displayValue,
        offsetType: point.offsetType,
        unit: point.unit ?? "",
      })),
      lineStyle: { width: 2 },
      emphasis: { focus: "series" },
    })),
  }), [seriesGroups]);

  return (
    <section className="min-w-0 border border-[#eef0f3] bg-white px-4 py-3">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <div className="text-sm font-medium">Source Offset</div>
          <div className="mt-1 text-xs text-[var(--yak-components-muted-text)]">
            {latest ? offsetTypeLabel[latest.offsetType] || latest.offsetType : "数据库消费位点"}
          </div>
        </div>
        {latest ? (
          <div className="min-w-0 text-right">
            <div className="max-w-full break-all font-mono text-sm font-medium">
              {latest.displayValue}
            </div>
            <div className="mt-1 text-xs text-[var(--yak-components-muted-text)]">
              最近采集：{timeText(latest.collectedAt)}
            </div>
          </div>
        ) : null}
      </div>
      {validPoints.length > 0 ? (
        <EChart
          option={option}
          className="mt-2 h-[260px] w-full"
          ariaLabel="Source Offset 推进曲线"
        />
      ) : (
        <div className="grid min-h-[220px] place-items-center text-sm text-[var(--yak-components-muted-text)]">
          等待 Source Offset 数据
        </div>
      )}
    </section>
  );
}
