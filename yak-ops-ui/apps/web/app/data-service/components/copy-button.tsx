import { Button, toast } from "@yak-ops/yak-ui";
import { Check, Copy } from "lucide-react";
import { useEffect, useRef, useState, type MouseEvent } from "react";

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
  const [copied, setCopied] = useState(false);
  const timer = useRef<number | undefined>(undefined);

  useEffect(
    () => () => {
      if (timer.current) window.clearTimeout(timer.current);
    },
    [],
  );

  const copy = async (event: MouseEvent) => {
    event.stopPropagation();
    try {
      await copyTextToClipboard(text);
      toast.success(successMessage);
      setCopied(true);
      if (timer.current) window.clearTimeout(timer.current);
      timer.current = window.setTimeout(() => setCopied(false), 1500);
    } catch {
      toast.error("复制失败，请检查浏览器剪贴板权限");
    }
  };

  return (
    <Button
      size={size}
      variant={variant}
      isIconOnly={isIconOnly}
      title={copied ? "已复制" : (title ?? label)}
      aria-label={title ?? label}
      className={className}
      onClick={(event) => void copy(event)}
    >
      {copied ? <Check size={13} /> : <Copy size={13} />}
      {isIconOnly ? null : copied ? "已复制" : label}
    </Button>
  );
}
