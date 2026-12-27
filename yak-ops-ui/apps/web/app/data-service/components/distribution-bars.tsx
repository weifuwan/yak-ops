import { formatCount } from "../shared";

export interface DistributionItem {
  label: string;
  value: number;
  tone?: "success" | "warning" | "danger" | "neutral";
}

const TONE_CLASSES: Record<string, string> = {
  success: "bg-emerald-500",
  warning: "bg-amber-500",
  danger: "bg-red-500",
  neutral: "bg-[var(--yak-color-primary)]",
};

export function DistributionBars({
  items,
  emptyText = "暂无数据",
}: {
  items: DistributionItem[];
  emptyText?: string;
}) {
  const total = items.reduce((sum, item) => sum + item.value, 0);
  if (items.length === 0) {
    return <div className="text-xs text-black/45">{emptyText}</div>;
  }
  return (
    <div className="flex flex-col gap-2.5">
      {items.map((item) => {
        const percent = total > 0 ? Math.round((item.value * 1000) / total) / 10 : 0;
        return (
          <div key={item.label} className="flex flex-col gap-1">
            <div className="flex items-center justify-between gap-2 text-xs">
              <span className="truncate text-black/70">{item.label}</span>
              <span className="shrink-0 text-black/45">
                {formatCount(item.value)}（{percent}%）
              </span>
            </div>
            <div className="h-1.5 overflow-hidden rounded-full bg-black/[0.06]">
              <div
                className={`h-full rounded-full ${TONE_CLASSES[item.tone ?? "neutral"]}`}
                style={{ width: `${percent}%` }}
              />
            </div>
          </div>
        );
      })}
    </div>
  );
}
