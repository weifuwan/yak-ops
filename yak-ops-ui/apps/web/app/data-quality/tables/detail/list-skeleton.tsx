import { Skeleton } from "@yak-ops/yak-ui";

export function nameSkeleton(index: number) {
  return (
    <div className="space-y-1.5">
      <Skeleton width={56} height={10} />
      <Skeleton width={index % 2 ? "48%" : "68%"} height={12} className="max-w-56" />
    </div>
  );
}

export function ActionSkeleton({ widths }: { widths: number[] }) {
  return (
    <div className="flex gap-3">
      {widths.map((width, index) => (
        <Skeleton key={index} width={width} height={12} />
      ))}
    </div>
  );
}

export function totalSkeleton() {
  return <Skeleton width={48} height={12} />;
}

// Four 48px rows reserve the same space as the table's empty state.
export function listSkeletonRows(count?: number | null) {
  return count && count > 0 ? Math.min(count, 4) : 4;
}
