import { Badge } from "@yak-ops/yak-ui";

import { OPERATOR_LABELS, THRESHOLD_LEVEL_LABELS } from "@/service/data-quality/presentation";
import type { DataQualityRuleThreshold } from "@/service/data-quality";

function dotClass(level: string) {
  if (level === "RED") return "bg-[var(--yak-components-danger-text)]";
  if (level === "ORANGE") return "bg-amber-500";
  return "bg-[var(--yak-components-toast-success)]";
}

export function ThresholdSummary({
  templateName,
  summary,
  thresholds,
}: {
  templateName?: string | null;
  summary?: string | null;
  thresholds?: DataQualityRuleThreshold[] | null;
}) {
  if (thresholds && thresholds.length > 0) {
    return (
      <div className="flex min-w-0 flex-wrap items-center gap-1.5 text-xs">
        {templateName ? (
          <span className="truncate text-[var(--yak-components-muted-text)]">{templateName}</span>
        ) : null}
        {thresholds.map((threshold, index) => (
          <span
            key={`${threshold.level}-${index}`}
            className="inline-flex items-center gap-1 whitespace-nowrap"
            title={THRESHOLD_LEVEL_LABELS[threshold.level] ?? threshold.level}
          >
            <span className={`inline-block size-1.5 rounded-full ${dotClass(threshold.level)}`} />
            <span className="font-mono">
              {threshold.operatorSymbol ??
                OPERATOR_LABELS[threshold.operator as keyof typeof OPERATOR_LABELS] ??
                threshold.operator}
              {threshold.value}
            </span>
          </span>
        ))}
      </div>
    );
  }
  if (summary) {
    return <span className="text-xs text-[var(--yak-components-panel-text)]">{summary}</span>;
  }
  return <Badge tone="neutral">—</Badge>;
}
