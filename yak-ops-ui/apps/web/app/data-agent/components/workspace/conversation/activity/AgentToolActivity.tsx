import {
  CheckCircle2,
  ChevronRight,
  CircleAlert,
  LoaderCircle,
  ShieldCheck,
  Wrench,
  XCircle,
} from "lucide-react";

import { TOOL_LABELS } from "../../../../model/constants";
import type { AgentActivity } from "../../../../model/types";
import { toolStatusLabel } from "../../../../utils/message-formatters";

type AgentToolActivityProps = {
  activity: AgentActivity;
  disabled?: boolean;
  selected?: boolean;
  onSelect?: (activityId: string) => void;
};

function formatDuration(startedAt?: number, completedAt?: number) {
  if (!startedAt) return "";
  const duration = Math.max(0, (completedAt ?? Date.now()) - startedAt);
  if (duration < 1000) return "<1s";
  if (duration < 60_000) return Math.round(duration / 1000) + "s";
  const minutes = Math.floor(duration / 60_000);
  const seconds = Math.floor((duration % 60_000) / 1000);
  return minutes + "m " + String(seconds).padStart(2, "0") + "s";
}

export function AgentToolActivity({
  activity,
  disabled = false,
  selected = false,
  onSelect,
}: AgentToolActivityProps) {
  const status = activity.status;
  const StatusIcon =
    status === "running"
      ? LoaderCircle
      : status === "error" || status === "interrupted"
        ? CircleAlert
        : status === "denied" || status === "rejected"
          ? XCircle
          : status === "awaiting-confirmation"
            ? ShieldCheck
            : CheckCircle2;
  const duration = formatDuration(
    activity.startedAt,
    status === "running" ? undefined : activity.completedAt,
  );
  const toolLabel =
    TOOL_LABELS[activity.toolName ?? ""] ?? activity.toolName ?? "工具调用";
  const rawToolName = activity.toolName ?? "";
  const runningLabel =
    activity.phase === "preparing"
      ? "生成参数"
      : activity.phase === "ready"
        ? "参数已就绪"
        : "执行中";

  return (
    <button
      type="button"
      disabled={disabled}
      aria-label={
        "查看 " +
        toolLabel +
        (rawToolName && rawToolName !== toolLabel ? "（" + rawToolName + "）" : "") +
        " 执行详情，" +
        toolStatusLabel(status)
      }
      aria-expanded={selected}
      aria-controls="agent-details-panel"
      className={
        "group flex min-h-6 w-full min-w-0 cursor-pointer items-center gap-1.5 rounded-md px-1 py-0.5 text-left transition-[background-color,color] duration-200 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#1f1f1f]/20 " +
        (selected
          ? "bg-[#eeeeee] text-[#1f1f1f]"
          : "bg-transparent text-[#1f1f1f] hover:bg-[#f7f7f7]")
      }
      onClick={() => onSelect?.(activity.id)}
    >
      <Wrench size={14} strokeWidth={1.6} className="shrink-0 text-[#1f1f1f]" />
      <span
        className={
          "flex min-w-0 flex-1 items-baseline truncate text-sm font-medium text-[#1f1f1f] " +
          (status === "running" ? "agent-activity-shimmer" : "")
        }
      >
        <span className="truncate">{toolLabel}</span>
        {rawToolName && rawToolName !== toolLabel ? (
          <span
            title={rawToolName}
            className="ml-1.5 truncate font-mono text-[11px] font-normal text-[#8b9591]"
          >
            {rawToolName}
          </span>
        ) : null}
      </span>
      <span
        className={
          "flex shrink-0 items-center gap-1 text-xs " +
          (status === "error" ||
          status === "denied" ||
          status === "rejected" ||
          status === "interrupted"
            ? "text-[#c45d70]"
            : status === "running" || status === "awaiting-confirmation"
              ? "text-[#9a7b42]"
              : "text-[#7b9184]")
        }
      >
        <StatusIcon
          size={12}
          className={status === "running" ? "animate-spin" : ""}
        />
        {status === "completed"
          ? null
          : status === "running"
            ? runningLabel
            : toolStatusLabel(status)}
      </span>
      {duration ? (
        <span className="shrink-0 text-xs tabular-nums text-[#9aa39f]">
          {duration}
        </span>
      ) : null}
      <ChevronRight
        size={14}
        className={
          "shrink-0 text-[#7e8985] transition-[opacity,transform] duration-200 ease-out " +
          (selected
            ? "translate-x-0 opacity-100"
            : "translate-x-[-3px] opacity-0 group-hover:translate-x-0 group-hover:opacity-100 group-focus-visible:translate-x-0 group-focus-visible:opacity-100")
        }
      />
    </button>
  );
}
