import { GLOBAL_PARAMETER_TYPES, TASK_STATES, WORKFLOW_STATES } from "./constants";
import type {
  GlobalParameter,
  GlobalParameterType,
  WorkflowScheduleForm,
} from "./types";
import type {
  WorkflowScheduleParam,
  WorkflowScheduleRecord,
} from "@/service/workflow/management";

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

export function formatDateTimeInput(value?: string | null): string {
  if (!value) return "";
  const matched = /^(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2})/.exec(value);
  if (matched) return matched[1] + "T" + matched[2];

  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "";
  const pad = (part: number) => String(part).padStart(2, "0");
  return (
    date.getFullYear() +
    "-" +
    pad(date.getMonth() + 1) +
    "-" +
    pad(date.getDate()) +
    "T" +
    pad(date.getHours()) +
    ":" +
    pad(date.getMinutes())
  );
}

export function toApiDateTime(value: string): string {
  return value.replace("T", " ") + (value.length === 16 ? ":00" : "");
}

export function defaultDateTimeInput(): string {
  const date = new Date();
  const pad = (part: number) => String(part).padStart(2, "0");
  return (
    date.getFullYear() +
    "-" +
    pad(date.getMonth() + 1) +
    "-" +
    pad(date.getDate()) +
    "T" +
    pad(date.getHours()) +
    ":" +
    pad(date.getMinutes())
  );
}

export function defaultScheduleForm(): WorkflowScheduleForm {
  return {
    startTime: defaultDateTimeInput(),
    endTime: "2099-12-31T23:59",
    timezoneId: "Asia/Shanghai",
    crontab: "",
    missedFirePolicy: "FIRE_ALL_MISSED",
    failureStrategy: "CONTINUE",
    warningType: "NONE",
    warningGroupId: 1,
    workflowInstancePriority: "MEDIUM",
    workerGroup: "default",
    tenantCode: "default",
  };
}

export function scheduleRecordToForm(record: WorkflowScheduleRecord): WorkflowScheduleForm {
  return {
    startTime: formatDateTimeInput(record.startTime),
    endTime: formatDateTimeInput(record.endTime),
    timezoneId: record.timezoneId || "Asia/Shanghai",
    crontab: record.crontab || "",
    missedFirePolicy: record.missedFirePolicy || "FIRE_ALL_MISSED",
    failureStrategy: record.failureStrategy || "END",
    warningType: record.warningType || "NONE",
    warningGroupId: record.warningGroupId || 1,
    workflowInstancePriority: record.workflowInstancePriority || "MEDIUM",
    workerGroup: record.workerGroup || "default",
    tenantCode: record.tenantCode || "default",
  };
}

export function toScheduleParam(form: WorkflowScheduleForm): WorkflowScheduleParam {
  return {
    startTime: toApiDateTime(form.startTime),
    endTime: toApiDateTime(form.endTime),
    timezoneId: form.timezoneId,
    crontab: form.crontab.trim(),
    missedFirePolicy: form.missedFirePolicy,
  };
}

export function formatTime(value?: string | null): string {
  if (!value) return "-";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("zh-CN", { hour12: false });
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
    const matched = /^(?:(\\d+)\\s*d)?\\s*(?:(\\d+)\\s*h)?\\s*(?:(\\d+)\\s*m)?\\s*(?:(\\d+)\\s*s)?$/i.exec(raw);
    if (!matched || !matched.slice(1).some((part) => part !== undefined)) return raw;

    const [days, hours, minutes, seconds] = matched.slice(1).map((part) => Number(part || 0));
    const parts: string[] = [];
    if (days > 0) parts.push(days + "天");
    if (hours > 0) parts.push(hours + "小时");
    if (minutes > 0) parts.push(minutes + "分");
    if (seconds > 0 || parts.length === 0) parts.push(seconds + "秒");
    return parts.join("");
  }
  if (!startTime || (!endTime && !isRunning)) return "-";

  const start = Date.parse(startTime);
  const end = endTime ? Date.parse(endTime) : Date.now();
  if (!Number.isFinite(start) || !Number.isFinite(end)) return "-";

  const seconds = Math.max(0, Math.floor((end - start) / 1000));
  if (seconds < 60) return seconds + "s";

  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return minutes + "m " + (seconds % 60) + "s";

  const hours = Math.floor(minutes / 60);
  return hours + "h " + (minutes % 60) + "m";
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

