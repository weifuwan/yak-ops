import { Alert, Button } from "@yak-ops/yak-ui";

export function QualityLoadError({
  message,
  onRetry,
  actionLabel = "重试",
}: {
  message: string;
  onRetry: () => void;
  actionLabel?: string;
}) {
  return (
    <Alert className="flex items-center justify-between gap-3">
      <span>{message}</span>
      <Button size="sm" variant="secondary" onClick={onRetry}>
        {actionLabel}
      </Button>
    </Alert>
  );
}
