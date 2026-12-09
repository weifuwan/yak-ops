import { useEffect, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "@yak-ops/yak-ui";
import {
  createWorkflowSchedule,
  deleteWorkflowSchedule,
  getWorkflowSchedule,
  offlineWorkflowSchedule,
  previewWorkflowSchedule,
  publishWorkflowSchedule,
  updateWorkflowSchedule,
  workflowScheduleQueryKey,
  type WorkflowScheduleParam,
  type WorkflowScheduleRecord,
  type WorkflowScheduleOptions,
} from "@/service/workflow/management";
import type { WorkflowScheduleForm } from "@/app/data-development/workflow-editor/panels/workflow-side-panel/shared/types";
import type { ScheduleDialogProps } from "./types";

type Confirmation = "delete" | "discard";

const pad = (value: number) => String(value).padStart(2, "0");

function defaultDateTimeInput(): string {
  const date = new Date();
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

function defaultForm(): WorkflowScheduleForm {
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

function dateTimeInput(value?: string | null): string {
  if (!value) return "";
  const matched = /^(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2})/.exec(value);
  if (matched) return matched[1] + "T" + matched[2];
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "";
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

function apiDateTime(value: string): string {
  return value.replace("T", " ") + (value.length === 16 ? ":00" : "");
}

function formFromRecord(record: WorkflowScheduleRecord): WorkflowScheduleForm {
  return {
    startTime: dateTimeInput(record.startTime),
    endTime: dateTimeInput(record.endTime),
    timezoneId: record.timezoneId || "Asia/Shanghai",
    crontab: record.crontab || "",
    missedFirePolicy: record.missedFirePolicy || "FIRE_ALL_MISSED",
    failureStrategy: record.failureStrategy || "CONTINUE",
    warningType: record.warningType || "NONE",
    warningGroupId: record.warningGroupId || 1,
    workflowInstancePriority: record.workflowInstancePriority || "MEDIUM",
    workerGroup: record.workerGroup || "default",
    tenantCode: record.tenantCode || "default",
  };
}

function toScheduleParam(form: WorkflowScheduleForm): WorkflowScheduleParam {
  return {
    startTime: apiDateTime(form.startTime),
    endTime: apiDateTime(form.endTime),
    timezoneId: form.timezoneId,
    crontab: form.crontab.trim(),
    missedFirePolicy: form.missedFirePolicy,
  };
}

function toScheduleOptions(
  form: WorkflowScheduleForm,
  schedule: WorkflowScheduleRecord | null,
): WorkflowScheduleOptions {
  return {
    warningType: form.warningType,
    warningGroupId: form.warningGroupId,
    failureStrategy: form.failureStrategy,
    workflowInstancePriority: form.workflowInstancePriority,
    workerGroup: form.workerGroup.trim() || "default",
    tenantCode: form.tenantCode.trim() || "default",
    environmentCode: schedule?.environmentCode ?? -1,
  };
}

function sameForm(left: WorkflowScheduleForm, right: WorkflowScheduleForm): boolean {
  return Object.keys(left).every((key) =>
    left[key as keyof WorkflowScheduleForm] === right[key as keyof WorkflowScheduleForm],
  );
}

function errorText(error: unknown): string {
  return error instanceof Error && error.message ? error.message : "请稍后重试";
}

type SessionProps = Omit<ScheduleDialogProps, "open" | "onViewInstance">;

/** Data sync owns the entry point; schedule persistence and lifecycle stay with Workflow. */
export function useScheduleSession({
  workflowCode,
  workspaceId,
  published,
  onClose,
  onChanged,
  initialTab,
}: SessionProps) {
  const queryClient = useQueryClient();
  const key = workflowScheduleQueryKey(workspaceId, workflowCode);
  const [tab, setTab] = useState<"config" | "history">(initialTab ?? "config");
  const [form, setForm] = useState<WorkflowScheduleForm>(defaultForm);
  const [baseForm, setBaseForm] = useState<WorkflowScheduleForm>(defaultForm);
  const [pending, setPending] = useState(false);
  const [previewing, setPreviewing] = useState(false);
  const [previewTimes, setPreviewTimes] = useState<string[]>([]);
  const [confirmation, setConfirmation] = useState<Confirmation>();

  const query = useQuery({
    queryKey: key,
    queryFn: ({ signal }) => getWorkflowSchedule(workflowCode, signal),
    enabled: Boolean(workspaceId && workflowCode),
    retry: false,
    refetchOnWindowFocus: false,
  });

  const dirty = !sameForm(form, baseForm);
  const schedule = query.data ?? null;
  const scheduleOnline = schedule?.releaseState === "ONLINE";

  useEffect(() => {
    if (!query.isSuccess || dirty || pending) return;
    const next = query.data ? formFromRecord(query.data) : defaultForm();
    setForm(next);
    setBaseForm(next);
  }, [query.dataUpdatedAt, query.isSuccess, query.data, dirty, pending]);

  const setField = <K extends keyof WorkflowScheduleForm>(
    field: K,
    value: WorkflowScheduleForm[K],
  ) => {
    setForm((current) => ({ ...current, [field]: value }));
    setPreviewTimes([]);
  };

  const refresh = async () => {
    const result = await query.refetch();
    if (result.isSuccess) {
      const next = result.data ? formFromRecord(result.data) : defaultForm();
      setForm(next);
      setBaseForm(next);
      setPreviewTimes([]);
    }
    return result;
  };

  const preview = async () => {
    if (!form.crontab.trim() || !form.startTime || !form.endTime) {
      toast.error("请先填写 Cron 和生效时间");
      return;
    }
    if (form.endTime <= form.startTime) {
      toast.error("调度结束时间必须晚于开始时间");
      return;
    }
    setPreviewing(true);
    try {
      const times = await previewWorkflowSchedule(toScheduleParam(form));
      setPreviewTimes(times ?? []);
    } catch (error) {
      toast.error("预览调度时间失败", { description: errorText(error) });
    } finally {
      setPreviewing(false);
    }
  };

  const save = async () => {
    if (pending || scheduleOnline || query.isError || !dirty) return;
    if (!schedule && !published) {
      toast.error("请先发布离线同步任务，再创建调度");
      return;
    }
    if (!form.crontab.trim()) {
      toast.error("请配置 Cron 表达式");
      return;
    }
    if (!form.startTime || !form.endTime || form.endTime <= form.startTime) {
      toast.error("请检查调度生效时间");
      return;
    }

    setPending(true);
    try {
      const param = toScheduleParam(form);
      const options = toScheduleOptions(form, schedule);
      if (schedule) {
        await updateWorkflowSchedule(schedule.id, param, options);
      } else {
        await createWorkflowSchedule(workflowCode, param, options);
      }
      await refresh();
      toast.success("调度配置已保存，尚未启用");
      onChanged();
    } catch (error) {
      toast.error("保存调度配置失败", { description: errorText(error) });
    } finally {
      setPending(false);
    }
  };

  const toggle = async () => {
    if (!schedule || pending || dirty || query.isError) return;
    if (!scheduleOnline && !published) {
      toast.error("请先发布离线同步任务，再启用调度");
      return;
    }
    setPending(true);
    try {
      if (scheduleOnline) {
        await offlineWorkflowSchedule(schedule.id);
        toast.success("调度已下线");
      } else {
        await publishWorkflowSchedule(schedule.id);
        toast.success("调度已启用");
      }
      await refresh();
      onChanged();
    } catch (error) {
      toast.error(scheduleOnline ? "下线调度失败" : "启用调度失败", {
        description: errorText(error),
      });
    } finally {
      setPending(false);
    }
  };

  const remove = async () => {
    if (!schedule || pending || scheduleOnline) return;
    setPending(true);
    setConfirmation(undefined);
    try {
      await deleteWorkflowSchedule(schedule.id);
      queryClient.setQueryData(key, null);
      const next = defaultForm();
      setForm(next);
      setBaseForm(next);
      setPreviewTimes([]);
      toast.success("调度已删除");
      onChanged();
    } catch (error) {
      toast.error("删除调度失败", { description: errorText(error) });
    } finally {
      setPending(false);
    }
  };

  const close = () => {
    if (pending || previewing) return;
    if (dirty) {
      setConfirmation("discard");
      return;
    }
    onClose();
  };

  return {
    tab,
    setTab,
    query,
    schedule,
    scheduleOnline,
    form,
    setForm: (next: WorkflowScheduleForm) => {
      setForm(next);
      setPreviewTimes([]);
    },
    setField,
    dirty,
    pending,
    previewing,
    previewTimes,
    confirmation,
    setConfirmation,
    preview,
    save,
    toggle,
    remove,
    refresh,
    close,
  };
}
