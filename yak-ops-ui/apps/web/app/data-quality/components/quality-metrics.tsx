export function formatRate(rate?: number | null) {
  if (rate === undefined || rate === null) return "—";
  return `${(rate * 100).toFixed(1)}%`;
}

export function MetricCard({
  label,
  value,
  hint,
  tone,
}: {
  label: string;
  value: string | number;
  hint?: string;
  tone?: "danger" | "warning" | "success";
}) {
  const toneClass =
    tone === "danger"
      ? "text-[var(--yak-components-danger-text)]"
      : tone === "warning"
        ? "text-amber-600"
        : tone === "success"
          ? "text-[var(--yak-components-toast-success)]"
          : "text-[var(--yak-components-panel-text)]";
  return (
    <div className="rounded-md border border-[var(--yak-components-panel-border)] px-4 py-3">
      <div className="text-xs text-[var(--yak-components-muted-text)]">{label}</div>
      <div className={`mt-1 text-2xl font-semibold ${toneClass}`}>{value}</div>
      {hint ? (
        <div className="mt-1 text-xs text-[var(--yak-components-muted-text)]">{hint}</div>
      ) : null}
    </div>
  );
}

export function DimensionBar({
  label,
  passed,
  detected,
  passRate,
}: {
  label: string;
  passed: number;
  detected: number;
  passRate?: number | null;
}) {
  const percent = passRate === null || passRate === undefined ? 0 : Math.round(passRate * 100);
  return (
    <div className="space-y-1">
      <div className="flex items-center justify-between gap-2 text-xs">
        <span>{label}</span>
        <span className="text-[var(--yak-components-muted-text)]">
          {detected > 0 ? `${passed}/${detected} · ${formatRate(passRate)}` : "—"}
        </span>
      </div>
      <div className="h-2 overflow-hidden rounded-full bg-[var(--yak-color-surface-muted)]">
        <div
          className={`h-full rounded-full ${
            detected === 0
              ? "bg-transparent"
              : percent >= 90
                ? "bg-[var(--yak-components-toast-success)]"
                : percent >= 60
                  ? "bg-amber-500"
                  : "bg-[var(--yak-components-danger-text)]"
          }`}
          style={{ width: `${detected === 0 ? 0 : Math.max(2, percent)}%` }}
        />
      </div>
    </div>
  );
}
