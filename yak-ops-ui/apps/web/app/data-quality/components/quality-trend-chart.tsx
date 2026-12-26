import { BarChart } from "echarts/charts";
import { GridComponent, LegendComponent, TooltipComponent } from "echarts/components";
import { init, use as useECharts, type ECharts, type EChartsCoreOption } from "echarts/core";
import { CanvasRenderer } from "echarts/renderers";
import { useEffect, useMemo, useRef } from "react";

import type { DataQualityOverviewTrendPoint } from "@/service/data-quality";

useECharts([BarChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer]);

export function QualityTrendCanvas({
  option,
  className,
  ariaLabel,
}: {
  option: EChartsCoreOption;
  className: string;
  ariaLabel: string;
}) {
  const containerRef = useRef<HTMLDivElement>(null);
  const chartRef = useRef<ECharts>();

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    const chart = init(container);
    chartRef.current = chart;
    const observer = new ResizeObserver(() => chart.resize());
    observer.observe(container);
    return () => {
      observer.disconnect();
      chart.dispose();
      chartRef.current = undefined;
    };
  }, []);

  useEffect(() => {
    chartRef.current?.setOption(option, { notMerge: true });
  }, [option]);

  return <div ref={containerRef} role="img" aria-label={ariaLabel} className={className} />;
}

export function QualityTrendChart({
  points,
  className = "h-60",
  emptyText = "暂无趋势数据",
}: {
  points: DataQualityOverviewTrendPoint[];
  className?: string;
  emptyText?: string;
}) {
  const option = useMemo<EChartsCoreOption>(
    () => ({
      grid: { top: 30, right: 20, bottom: 30, left: 44 },
      tooltip: { trigger: "axis" },
      legend: { top: 0, data: ["通过", "橙色异常", "红色异常", "校验失败"] },
      xAxis: { type: "category", data: points.map((item) => item.businessDate ?? "") },
      yAxis: { type: "value", minInterval: 1 },
      series: [
        {
          name: "通过",
          type: "bar",
          stack: "result",
          barMaxWidth: 32,
          itemStyle: { color: "#52c41a" },
          data: points.map((item) => item.passedCount),
        },
        {
          name: "橙色异常",
          type: "bar",
          stack: "result",
          barMaxWidth: 32,
          itemStyle: { color: "#faad14" },
          data: points.map((item) => item.orangeCount),
        },
        {
          name: "红色异常",
          type: "bar",
          stack: "result",
          barMaxWidth: 32,
          itemStyle: { color: "#ff4d4f" },
          data: points.map((item) => item.redCount),
        },
        {
          name: "校验失败",
          type: "bar",
          stack: "result",
          barMaxWidth: 32,
          itemStyle: { color: "#8c8c8c" },
          data: points.map((item) => item.checkFailedCount),
        },
      ],
    }),
    [points],
  );

  if (points.length === 0) {
    return (
      <div className="py-6 text-center text-xs text-[var(--yak-components-muted-text)]">
        {emptyText}
      </div>
    );
  }
  return <QualityTrendCanvas option={option} className={className} ariaLabel="规则结果趋势图" />;
}
