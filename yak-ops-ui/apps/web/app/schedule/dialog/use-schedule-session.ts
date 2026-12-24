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
  type WorkflowScheduleRecord,
  type WorkflowScheduleOptions,
} from "@/service/workflow/management";
import type { WorkflowScheduleForm } from "@/app/data-development/workflow-editor/panels/workflow-side-panel/shared/types";
import { defaultScheduleForm, scheduleRecordToForm, toScheduleParam } from "../form/schedule-time";
import type { ScheduleDialogProps } from "./types";

type Confirmation = "delete" | "discard";

function defaultForm(): WorkflowScheduleForm {
  return { ...defaultScheduleForm(), missedFirePolicy: "FIRE_ONCE_NOW" };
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

type SessionProps = Omit<ScheduleDialogProps, "open" | "onViewInstance" | "editable">;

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
  const [alertValid, setAlertValid] = useState(true);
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
    const next = query.data ? scheduleRecordToForm(query.data) : defaultForm();
    setForm(next);
    setBaseForm(next);
  }, [query.dataUpdatedAt, query.isSuccess, query.data, dirty, pending]);

  const refresh = async () => {
    const result = await query.refetch();
    if (result.isSuccess) {
      const next = result.data ? scheduleRecordToForm(result.data) : defaultForm();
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
    if (!alertValid) {
      toast.error("请检查通知策略和通知组配置");
      return;
    }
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
    dirty,
    pending,
    previewing,
    previewTimes,
    alertValid,
    setAlertValid,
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
