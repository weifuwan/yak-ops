import type { WorkflowScheduleForm } from "@/app/data-development/workflow-editor/panels/workflow-side-panel/shared/types";
import type { WorkflowScheduleParam, WorkflowScheduleRecord } from "@/service/workflow/management";
import { sessionTimeZone, toApiDateTime, wallTime } from "@/utils/time";

// Schedule bounds are local to timezoneId. Keep the wall time and its seconds when editing.
function scheduleInput(value?: string | null) {
  if (!value) return "";
  return value.replace(" ", "T").slice(0, 19);
}

export function defaultScheduleForm(): WorkflowScheduleForm {
  return {
    startTime: wallTime(new Date()).toString().slice(0, 16) + ":00",
    endTime: "2099-12-31T23:59:00",
    timezoneId: sessionTimeZone(),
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
    startTime: scheduleInput(record.startTime),
    endTime: scheduleInput(record.endTime),
    timezoneId: record.timezoneId || sessionTimeZone(),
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
