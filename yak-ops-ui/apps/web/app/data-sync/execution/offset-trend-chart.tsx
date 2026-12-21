import { sessionTimeZone } from "@/utils/time";
import { useMemo } from "react";
import type { ReactNode } from "react";
import type { EChartsCoreOption } from "echarts/core";

import { EChart } from "@/app/operations/dashboard/echart";
import type { DataSyncOffsetPoint } from "@/service/data-sync";

const offsetTypeLabel: Record<string, string> = {
  BINLOG: "MySQL Binlog",
  WAL_LSN: "PostgreSQL WAL LSN",
  SCN: "Oracle SCN",
};

const seriesStyles = [
  {
    line: "#315EFB",
    areaTop: "rgba(49, 94, 251, 0.18)",
    areaBottom: "rgba(49, 94, 251, 0.015)",
  },
  {
    line: "#12B886",
    areaTop: "rgba(18, 184, 134, 0.15)",
    areaBottom: "rgba(18, 184, 134, 0.012)",
  },
  {
    line: "#8B5CF6",
    areaTop: "rgba(139, 92, 246, 0.15)",
    areaBottom: "rgba(139, 92, 246, 0.012)",
  },
  {
    line: "#F59E0B",
    areaTop: "rgba(245, 158, 11, 0.15)",
    areaBottom: "rgba(245, 158, 11, 0.012)",
  },
];

function timeText(value: number) {
  return new Date(value).toLocaleString("zh-CN", {
    timeZone: sessionTimeZone(),
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
  });
}

function escapeHtml(value: string) {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

interface Props {
  points: DataSyncOffsetPoint[];
  controls?: ReactNode;
}

export function OffsetTrendChart({ points, controls }: Props) {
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
    animation: true,
    animationDuration: 450,
    animationEasing: "cubicOut",
    color: seriesStyles.map((style) => style.line),
    grid: {
      left: 16,
      top: seriesGroups.length > 1 ? 42 : 18,
      right: 24,
      bottom: 24,
      containLabel: true,
    },
    tooltip: {
      trigger: "axis",
      confine: true,
      axisPointer: {
        type: "cross",
        lineStyle: { color: "#aab6d3", width: 1, type: "dashed" },
        crossStyle: { color: "#aab6d3", width: 1 },
      },
      backgroundColor: "rgba(255, 255, 255, 0.98)",
      borderColor: "#e4e7ec",
      borderWidth: 1,
      padding: [10, 12],
      textStyle: { color: "#344054", fontSize: 12 },
      extraCssText: "border-radius:10px;box-shadow:0 8px 24px rgba(16,24,40,0.12);",
      formatter: (raw: unknown) => {
        const entries = Array.isArray(raw) ? raw : [raw];
        return entries
          .map((entry) => {
            const item = entry as {
              axisValueLabel?: string;
              color?: string;
              seriesName?: string;
              data?: { displayValue?: string; offsetType?: string };
            };
            const label =
              seriesGroups.length > 1
                ? item.seriesName ?? "Source"
                : offsetTypeLabel[item.data?.offsetType ?? ""] || "源端位点";
            const color = item.color || "#315EFB";
            return `<div style="min-width:180px;">
              <div style="margin-bottom:8px;color:#98a2b3;font-size:11px;">${escapeHtml(item.axisValueLabel ?? "")}</div>
              <div style="display:flex;align-items:center;justify-content:space-between;gap:20px;">
                <span style="display:flex;align-items:center;gap:7px;color:#667085;">
                  <i style="display:inline-block;width:7px;height:7px;border-radius:50%;background:${color};"></i>
                  ${escapeHtml(label)}
                </span>
                <strong style="color:#101828;font-weight:600;">${escapeHtml(item.data?.displayValue ?? "—")}</strong>
              </div>
            </div>`;
          })
          .join('<div style="height:8px;"></div>');
      },
    },
    xAxis: {
      type: "time",
      boundaryGap: false,
      axisLine: { lineStyle: { color: "#e4e7ec" } },
      axisTick: { show: false },
      axisLabel: {
        color: "#98a2b3",
        fontSize: 11,
        hideOverlap: true,
        formatter: (value: number) =>
          new Date(value).toLocaleTimeString("zh-CN", {
            timeZone: sessionTimeZone(),
            hour: "2-digit",
            minute: "2-digit",
          }),
      },
      splitLine: { show: false },
    },
    yAxis: {
      type: "value",
      min: 0,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: "#98a2b3",
        fontSize: 11,
        margin: 12,
        formatter: (value: number) => Number(value).toLocaleString("zh-CN"),
      },
      splitLine: {
        lineStyle: { color: "#edf0f5", type: "dashed" },
      },
    },
    legend: {
      show: seriesGroups.length > 1,
      type: "scroll",
      top: 4,
      left: 16,
      itemWidth: 8,
      itemHeight: 8,
      itemGap: 18,
      icon: "circle",
      textStyle: { color: "#667085", fontSize: 11 },
      formatter: (name: string) =>
        name.length > 30 ? `${name.slice(0, 18)}…${name.slice(-8)}` : name,
    },
    series: seriesGroups.map(([sourceKey, samples], index) => {
      const style = seriesStyles[index % seriesStyles.length];
      return {
        name: sourceKey,
        type: "line",
        smooth: 0.28,
        showSymbol: samples.length === 1,
        symbol: "circle",
        symbolSize: 6,
        sampling: "lttb",
        connectNulls: false,
        data: samples.map((point) => ({
          value: [point.collectedAt, Number(point.positionDelta)],
          displayValue: point.displayValue,
          offsetType: point.offsetType,
          unit: point.unit ?? "",
        })),
        lineStyle: { width: 2.5, color: style.line, cap: "round" },
        itemStyle: { color: style.line, borderColor: "#ffffff", borderWidth: 2 },
        areaStyle: {
          color: {
            type: "linear",
            x: 0,
            y: 0,
            x2: 0,
            y2: 1,
            colorStops: [
              { offset: 0, color: style.areaTop },
              { offset: 1, color: style.areaBottom },
            ],
          },
        },
        emphasis: {
          focus: "series",
          scale: true,
          lineStyle: { width: 3 },
          itemStyle: { borderColor: "#ffffff", borderWidth: 3 },
        },
      };
    }),
  }), [seriesGroups]);

  return (
    <section className="min-w-0">
      <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-3">
        <div className="flex min-w-0 items-center gap-2">
          <span className="text-sm font-semibold text-[#101828]">源端位点</span>
          {latest ? (
            <span className="rounded-full bg-[#eef2ff] px-2 py-1 text-[11px] font-medium text-[#3446a5]">
              {offsetTypeLabel[latest.offsetType] || latest.offsetType}
            </span>
          ) : null}
        </div>
        {latest ? (
          <div className="min-w-0 text-right">
            <div className="max-w-full break-all font-mono text-[13px] font-semibold leading-5 text-[#344054]">
              {latest.displayValue}
            </div>
            <div className="mt-1 text-[11px] text-[#98a2b3]">
              采集于 {timeText(latest.collectedAt)}
            </div>
          </div>
        ) : null}
      </div>

      <div className="mt-4 flex flex-wrap items-center justify-between gap-3">
        <span className="text-xs text-[#98a2b3]">共 {validPoints.length} 个采样点</span>
        {controls ? <div className="flex items-center gap-3">{controls}</div> : null}
      </div>

      {validPoints.length > 0 ? (
        <EChart
          option={option}
          className="mt-2 h-[360px] w-full"
          ariaLabel="源端位点推进趋势"
        />
      ) : (
        <div className="grid min-h-[320px] place-items-center text-sm text-[var(--yak-components-muted-text)]">
          等待源端位点数据
        </div>
      )}
    </section>
  );
}
