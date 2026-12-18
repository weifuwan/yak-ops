import { type ReactNode } from "react";

export function EngineParameterRow({
  label,
  description,
  defaultValue,
  children,
}: {
  label: string;
  description: string;
  defaultValue: string;
  children: ReactNode;
}) {
  return (
    <div className="grid min-h-[48px] grid-cols-[200px_220px_minmax(0,1fr)] border-t border-[var(--yak-components-panel-border)] text-xs">
      <div className="flex items-center px-3">{label}</div>

      <div className="flex items-center border-l border-[var(--yak-components-panel-border)] px-3 py-2">
        {children}
      </div>

      <div className="border-l border-[var(--yak-components-panel-border)] px-3 py-2 leading-5 text-[var(--yak-components-muted-text)]">
        <div>{description}</div>

        <div>默认值：{defaultValue}</div>
      </div>
    </div>
  );
}
