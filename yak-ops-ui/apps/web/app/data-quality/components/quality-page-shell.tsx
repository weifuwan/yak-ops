import type { ReactNode } from "react";
import { PageHeader } from "@yak-ops/yak-ui";

export function QualityPageShell({
  title,
  description,
  extra,
  children,
}: {
  title: ReactNode;
  description?: ReactNode;
  extra?: ReactNode;
  children: ReactNode;
}) {
  return (
    <div className="flex min-h-full flex-col bg-[var(--yak-color-surface)] text-[var(--yak-components-panel-text)]">
      <PageHeader
        title={title}
        description={description}
        extra={extra}
        bordered
        className="bg-[var(--yak-components-panel-bg)] px-6 max-md:px-4"
      />
      <div className="flex min-h-0 min-w-0 flex-1 px-6 pb-4 pt-5 max-md:px-4">
        <div className="flex min-h-0 min-w-0 flex-1 flex-col bg-[var(--yak-components-panel-bg)] p-4">
          {children}
        </div>
      </div>
    </div>
  );
}
