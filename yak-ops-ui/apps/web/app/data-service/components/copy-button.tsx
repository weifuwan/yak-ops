import { Button, toast } from "@yak-ops/yak-ui";
import { Copy } from "lucide-react";
import type { MouseEvent } from "react";

import { copyTextToClipboard } from "@/utils/clipboard";

export function CopyButton({
  text,
  label = "复制",
  successMessage = "已复制",
  isIconOnly = false,
  variant = "secondary",
  size = "sm",
  title,
  className,
}: {
  text: string;
  label?: string;
  successMessage?: string;
  isIconOnly?: boolean;
  variant?: "primary" | "secondary" | "tertiary" | "outline" | "ghost" | "danger" | "danger-soft";
  size?: "sm" | "md" | "lg";
  title?: string;
  className?: string;
}) {
  const copy = async (event: MouseEvent) => {
    event.stopPropagation();
    try {
      await copyTextToClipboard(text);
      toast.success(successMessage);
    } catch {
      toast.error("复制失败，请检查浏览器剪贴板权限");
    }
  };

  return (
    <Button
      size={size}
      variant={variant}
      isIconOnly={isIconOnly}
      title={title ?? label}
      aria-label={title ?? label}
      className={className}
      onClick={(event) => void copy(event)}
    >
      <Copy size={13} />
      {isIconOnly ? null : label}
    </Button>
  );
}
