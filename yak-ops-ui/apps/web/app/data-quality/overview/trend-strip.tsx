import type { DataQualityTrendPoint } from "@/service/data-quality";

export function QualityTrendStrip({ points }: { points: DataQualityTrendPoint[] }) {
  const max = Math.max(1, ...points.map((point) => point.passed + point.notPassed + point.error));
  const summary = points
    .map(
      (point) =>
        `${point.day} 通过 ${point.passed}，未通过 ${point.notPassed}，异常 ${point.error}`,
    )
    .join("；");
  return (
    <div className="rounded-md border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] p-4">
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-sm font-medium text-[var(--yak-components-panel-text)]">
          近 14 天执行趋势
        </h2>
        <div className="flex items-center gap-3 text-xs text-[var(--yak-components-muted-text)]">
          <span className="inline-flex items-center gap-1">
            <span
              aria-hidden="true"
              className="size-2 rounded-full bg-[var(--yak-components-toast-success)]"
            />
            通过
          </span>
          <span className="inline-flex items-center gap-1">
            <span
              aria-hidden="true"
              className="size-2 rounded-full bg-[var(--yak-components-danger-text)]"
            />
            未通过
          </span>
          <span className="inline-flex items-center gap-1">
            <span
              aria-hidden="true"
              className="size-2 rounded-full bg-[var(--yak-components-toast-warning)]"
            />
            异常
          </span>
        </div>
      </div>
      {points.length === 0 ? (
        <div className="mt-4 flex h-32 items-center justify-center text-xs text-[var(--yak-components-muted-text)]">
          暂无质量执行趋势数据
        </div>
      ) : (
        <div
          className="mt-4 flex h-32 items-stretch gap-1.5"
          role="img"
          aria-label={`近 14 天质量执行趋势：${summary}`}
        >
          {points.map((point) => {
            const total = point.passed + point.notPassed + point.error;
            const height = total === 0 ? 4 : Math.max(6, Math.round((total / max) * 100));
            const passedHeight = total === 0 ? 0 : (point.passed / total) * 100;
            const failedHeight = total === 0 ? 0 : (point.notPassed / total) * 100;
            return (
              <div
                key={point.day}
                className="group flex min-w-0 flex-1 flex-col items-center gap-1"
                title={`${point.day}：通过 ${point.passed}，未通过 ${point.notPassed}，异常 ${point.error}`}
              >
                <div className="flex min-h-0 w-full flex-1 items-end justify-center">
                  <div
                    className="flex w-full max-w-6 flex-col-reverse overflow-hidden rounded-t-sm bg-[var(--yak-color-surface-muted)]"
                    style={{ height: `${height}%` }}
                  >
                    {point.passed > 0 ? (
                      <div
                        className="w-full bg-[var(--yak-components-toast-success)]"
                        style={{ height: `${passedHeight}%` }}
                      />
                    ) : null}
                    {point.notPassed > 0 ? (
                      <div
                        className="w-full bg-[var(--yak-components-danger-text)]"
                        style={{ height: `${failedHeight}%` }}
                      />
                    ) : null}
                    {point.error > 0 ? (
                      <div
                        className="w-full bg-[var(--yak-components-toast-warning)]"
                        style={{
                          height: `${total === 0 ? 0 : (point.error / total) * 100}%`,
                        }}
                      />
                    ) : null}
                  </div>
                </div>
                <span className="text-[10px] text-[var(--yak-components-muted-text)]">
                  {point.day.slice(5)}
                </span>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
