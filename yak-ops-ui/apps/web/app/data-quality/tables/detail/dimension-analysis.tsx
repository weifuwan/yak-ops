import type { CalendarDate } from "@internationalized/date";
import { Skeleton, Table, type TableColumns } from "@yak-ops/yak-ui";
import type { DataQualityOverview } from "@/service/data-quality";
import { formatRate } from "../../components/quality-metrics";

type FieldStat = DataQualityOverview["fieldStats"][number];
type Trend = DataQualityOverview["dimensionTrend"];
type FieldRow = { name: string; stats: FieldStat[] };
type Dimension = readonly [string, string];

function PassTrend({ points, end }: { points: Trend; end: CalendarDate }) {
  if (!points.length) return <span>—</span>;
  const days = Array.from({ length: 7 }, (_, index) => {
    const date = end.subtract({ days: 6 - index }).toString();
    const point = points.find((item) => item.businessDate === date);
    const rate = point?.totalCount ? point.passedCount / point.totalCount : null;
    return { x: index * 19 + 3, y: 23 - (rate ?? 0) * 20, rate, date };
  });
  const label = days.map((day) => day.date + " " + formatRate(day.rate)).join("，");
  return (
    <div title={label}>
      <svg
        viewBox="0 0 120 26"
        className="h-7 w-28 text-[var(--yak-color-primary)]"
        aria-label={label}
        role="img"
      >
        {days.map(
          ({ date, x, y, rate }, i) =>
            rate !== null && (
              <g key={date}>
                {i > 0 && days[i - 1].rate !== null && (
                  <line
                    x1={days[i - 1].x}
                    y1={days[i - 1].y}
                    x2={x}
                    y2={y}
                    stroke="currentColor"
                    strokeWidth={1.5}
                  />
                )}
                <circle cx={x} cy={y} r={2} fill="currentColor" />
              </g>
            ),
        )}
      </svg>
    </div>
  );
}

function FieldScore({ stats }: { stats: FieldStat[] }) {
  if (!stats.length) return <span className="text-[var(--yak-components-muted-text)]">—</span>;
  const passed = stats.reduce((n, item) => n + item.passedCount, 0);
  const total = stats.reduce((n, item) => n + item.detectedCount, 0);
  return (
    <span
      title={`通过 ${passed} / 检测 ${total}`}
      className={
        passed < total
          ? "text-[var(--yak-components-danger-text)]"
          : "text-[var(--yak-components-badge-success-text)]"
      }
    >
      {formatRate(passed / total)}
    </span>
  );
}

export function DimensionAnalysis({
  data,
  dimensions,
  selected,
  onSelect,
  end,
  cardClass,
}: {
  data?: DataQualityOverview;
  dimensions: readonly Dimension[];
  selected?: string;
  onSelect: (key?: string) => void;
  end: CalendarDate;
  cardClass: string;
}) {
  const shown = dimensions.filter(([key]) => !selected || key === selected);
  const rows = shown.map(([key, label]) => ({
    key,
    label,
    stat: data?.dimensions.find((stat) => stat.qualityDimension === key),
    points: data?.dimensionTrend.filter((item) => item.qualityDimension === key) ?? [],
  }));
  const columns: TableColumns<(typeof rows)[number]> = [
    { key: "label", title: "维度", dataIndex: "label", width: 84 },
    {
      key: "detected",
      title: "已检规则数",
      width: 100,
      render: (_, row) => row.stat?.detectedCount ?? "—",
    },
    {
      key: "problem",
      title: "异常规则数",
      width: 100,
      render: (_, row) => row.stat?.problemCount ?? "—",
    },
    {
      key: "trend",
      title: "近 7 天通过率",
      minWidth: 138,
      render: (_, row) => <PassTrend points={row.points} end={end} />,
    },
    {
      key: "action",
      title: "操作",
      width: 96,
      render: (_, row) => (
        <button
          type="button"
          className="cursor-pointer text-[var(--yak-color-primary)] hover:underline"
          onClick={() => onSelect(selected ? undefined : row.key)}
        >
          {selected ? "查看全部" : "查看详情"}
        </button>
      ),
    },
  ];
  const byField = new Map<string, FieldRow>();
  for (const item of data?.fieldStats ?? []) {
    if (selected && item.qualityDimension !== selected) continue;
    const row = byField.get(item.fieldName) ?? { name: item.fieldName, stats: [] as FieldStat[] };
    row.stats.push(item);
    byField.set(item.fieldName, row);
  }
  const fields = [...byField.values()];
  const problems = fields.filter((row) =>
    row.stats.some((item) => item.passedCount < item.detectedCount),
  ).length;
  const fieldColumns: TableColumns<FieldRow> = [
    { key: "name", title: "关联字段", dataIndex: "name", minWidth: 110, ellipsis: true },
    ...[
      ...shown,
      ...(!selected && data?.fieldStats.some((item) => !item.qualityDimension)
        ? [["", "无质量维度"]]
        : []),
    ].map(([key, label]) => ({
      key: "dimension-" + key,
      title: label,
      width: key ? 80 : 100,
      render: (_: unknown, row: FieldRow) => (
        <FieldScore stats={row.stats.filter((item) => (item.qualityDimension ?? "") === key)} />
      ),
    })),
    {
      key: "total",
      title: "总体",
      width: 80,
      render: (_, row) => <FieldScore stats={row.stats} />,
    },
  ];
  return (
    <>
      <section className={cardClass}>
        <h2 className="mb-3 text-sm font-semibold">各维度趋势分析</h2>
        <Table
          rowKey="key"
          columns={columns}
          size="small"
          scroll={{ x: true }}
          className="@container"
          emptyClassName="sticky left-0 w-[100cqw]"
          loading={!data}
          skeletonRows={shown.length}
          rowHeight={!data ? 32 : undefined}
          dataSource={data ? rows : []}
          pagination={false}
        />
      </section>
      <section className={cardClass}>
        <h2 className="mb-3 text-sm font-semibold">字段质量维度分析</h2>
        <div className="mb-2 flex flex-wrap gap-5 text-xs text-[var(--yak-components-muted-text)]">
          {data ? (
            <>
              <span>评估字段总数：{fields.length}</span>
              <span>正常：{fields.length - problems}</span>
              <span>
                异常：<span className="text-[var(--yak-components-danger-text)]">{problems}</span>
              </span>
            </>
          ) : (
            <Skeleton width="min(220px, 100%)" />
          )}
        </div>
        <Table<FieldRow>
          key={selected}
          rowKey="name"
          columns={fieldColumns}
          size="small"
          scroll={{ x: true }}
          className="@container"
          emptyClassName="sticky left-0 w-[100cqw]"
          loading={!data}
          skeletonRows={5}
          rowHeight={!data ? 32 : undefined}
          dataSource={fields}
          pagination={fields.length > 8 ? { pageSize: 8 } : false}
          emptyText="暂无字段级检测结果"
        />
      </section>
    </>
  );
}
