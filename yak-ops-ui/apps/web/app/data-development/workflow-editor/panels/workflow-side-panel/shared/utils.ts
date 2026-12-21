import { durationText, formatApiTime } from "@/utils/time";
import { GLOBAL_PARAMETER_TYPES, TASK_STATES, WORKFLOW_STATES } from "./constants";
import type { GlobalParameter, GlobalParameterType } from "./types";

export function parseGlobalParameters(value?: string | null): GlobalParameter[] {
  if (!value) return [];
  try {
    const parsed: unknown = JSON.parse(value);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((item) => item && typeof item === "object")
      .map((item) => {
        const record = item as Partial<GlobalParameter>;
        return {
          prop: String(record.prop ?? ""),
          direct: record.direct === "OUT" ? "OUT" : "IN",
          type: GLOBAL_PARAMETER_TYPES.includes(record.type as GlobalParameterType)
            ? (record.type as GlobalParameterType)
            : "VARCHAR",
          value: String(record.value ?? ""),
          sensitive: Boolean(record.sensitive),
        };
      });
  } catch {
    return [];
  }
}

export function formatTime(value?: string | null): string {
  if (!value) return "-";
  return formatApiTime(value);
}

const ACTIVE_EXECUTION_STATES = new Set([
  "SUBMITTED_SUCCESS",
  "RUNNING_EXECUTION",
  "DISPATCH",
  "DELAY_EXECUTION",
  "WAITING_THREAD",
  "READY_PAUSE",
  "READY_STOP",
  "SERIAL_WAIT",
  "FAILOVER",
]);

export function isExecutionActiveState(state?: string | null): boolean {
  return Boolean(state && ACTIVE_EXECUTION_STATES.has(state));
}

export function formatDuration(
  duration?: string | null,
  startTime?: string | null,
  endTime?: string | null,
  isRunning = false,
): string {
  if (duration?.trim()) {
    const raw = duration.trim();
    const matched = /^(?:(\d+)\s*d)?\s*(?:(\d+)\s*h)?\s*(?:(\d+)\s*m)?\s*(?:(\d+)\s*s)?$/i.exec(raw);
    if (!matched || !matched.slice(1).some((part) => part !== undefined)) return raw;

    const [days, hours, minutes, seconds] = matched.slice(1).map((part) => Number(part || 0));
    const parts: string[] = [];
    if (days > 0) parts.push(days + "天");
    if (hours > 0) parts.push(hours + "小时");
    if (minutes > 0) parts.push(minutes + "分");
    if (seconds > 0 || parts.length === 0) parts.push(seconds + "秒");
    return parts.join("");
  }
  return durationText(startTime, endTime, isRunning);
}

export function statusLabel(state?: string | null): string {
  if (!state) return "未知";
  return WORKFLOW_STATES[state] ?? TASK_STATES[state] ?? state;
}

export function statusClass(state?: string | null): string {
  if (state === "SUCCESS" || state === "FORCED_SUCCESS") {
    return "bg-[#edf8f1] text-[#25834b]";
  }
  if (state === "FAILURE") return "bg-[#fff0ef] text-[#cf4a43]";
  if (state === "KILL" || state === "STOP") return "bg-[#f1f3f5] text-[#687282]";
  if (
    state === "NEED_FAULT_TOLERANCE" ||
    state === "PAUSE" ||
    state === "READY_PAUSE" ||
    state === "READY_STOP"
  ) {
    return "bg-[#fff7e8] text-[#a56b12]";
  }
  if (
    state === "RUNNING_EXECUTION" ||
    state === "SUBMITTED_SUCCESS" ||
    state === "DISPATCH" ||
    state === "DELAY_EXECUTION" ||
    state === "SERIAL_WAIT"
  ) {
    return "bg-[#edf3ff] text-[#3568c8]";
  }
  return "bg-[#f1f3f5] text-[#687282]";
}

