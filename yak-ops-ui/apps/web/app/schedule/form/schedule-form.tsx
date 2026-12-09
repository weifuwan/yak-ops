import { CronSchedulerPicker } from "@yak-ops/yak-ui";
import type { WorkflowScheduleForm } from "@/app/data-development/workflow-editor/panels/workflow-side-panel/shared/types";
import { WorkflowAlertSettings } from "@/app/workflow/alert-settings";
import type { WorkflowAlertOptions } from "@/service/workflow/execution";

const CONTROL_CLASS =
  "h-8 w-full min-w-0 rounded-md border border-[#d9dde5] bg-white px-2 text-xs text-[#273142] outline-none transition focus:border-[#315efb] disabled:cursor-not-allowed disabled:bg-[#f5f6f8] disabled:text-[#9aa2af]";

const TIME_ZONES = [
  "Asia/Shanghai",
  "Asia/Hong_Kong",
  "Asia/Taipei",
  "Asia/Tokyo",
  "Asia/Seoul",
  "Asia/Singapore",
  "UTC",
  "Europe/London",
  "America/New_York",
  "America/Los_Angeles",
];

const MISSED_FIRE_POLICIES = [
  { value: "SKIP_MISSED", label: "跳过错过的触发" },
  { value: "FIRE_ONCE_NOW", label: "恢复后补跑一次" },
  { value: "FIRE_ALL_MISSED", label: "补跑全部错过的触发" },
] as const;

const FAILURE_STRATEGIES = [
  { value: "END", label: "失败后终止" },
  { value: "CONTINUE", label: "失败后继续" },
] as const;

const PRIORITIES = [
  { value: "HIGHEST", label: "最高" },
  { value: "HIGH", label: "高" },
  { value: "MEDIUM", label: "中" },
  { value: "LOW", label: "低" },
  { value: "LOWEST", label: "最低" },
] as const;

function SelectField({
  label,
  value,
  options,
  disabled,
  onChange,
}: {
  label: string;
  value: string;
  options: readonly { value: string; label: string }[];
  disabled: boolean;
  onChange: (value: string) => void;
}) {
  return (
    <label className="grid grid-cols-[104px_minmax(0,1fr)] items-center gap-3">
      <span className="text-[13px] font-medium text-[#475467]">{label}</span>
      <select
        className={CONTROL_CLASS}
        value={value}
        disabled={disabled}
        onChange={(event) => onChange(event.target.value)}
      >
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
    </label>
  );
}

export function ScheduleForm({
  value,
  onChange,
  disabled = false,
  previewing = false,
  previewTimes = [],
  onPreview,
  onAlertValidChange,
}: {
  value: WorkflowScheduleForm;
  onChange: (value: WorkflowScheduleForm) => void;
  onAlertValidChange: (valid: boolean) => void;
  disabled?: boolean;
  previewing?: boolean;
  previewTimes?: string[];
  onPreview: () => void;
}) {
  const update = <K extends keyof WorkflowScheduleForm>(
    field: K,
    next: WorkflowScheduleForm[K],
  ) => onChange({ ...value, [field]: next });
  const zones = [...new Set([...TIME_ZONES, value.timezoneId])].filter(Boolean);

  return (
    <div className="space-y-3">
      <label className="grid grid-cols-[104px_minmax(0,1fr)] items-center gap-3">
        <span className="text-[13px] font-medium text-[#475467]">Cron 表达式</span>
        <CronSchedulerPicker
          value={value.crontab}
          disabled={disabled}
          allowClear
          placeholder="点击配置 Cron"
          size="small"
          variant="outlined"
          onValueChange={(crontab) => update("crontab", crontab)}
        />
      </label>

      <SelectField
        label="时区"
        value={value.timezoneId}
        options={zones.map((zone) => ({ value: zone, label: zone }))}
        disabled={disabled}
        onChange={(timezoneId) => update("timezoneId", timezoneId)}
      />

      <label className="grid grid-cols-[104px_minmax(0,1fr)] items-center gap-3">
        <span className="text-[13px] font-medium text-[#475467]">生效开始</span>
        <input
          className={CONTROL_CLASS}
          type="datetime-local"
          value={value.startTime}
          disabled={disabled}
          onChange={(event) => update("startTime", event.target.value)}
        />
      </label>

      <label className="grid grid-cols-[104px_minmax(0,1fr)] items-center gap-3">
        <span className="text-[13px] font-medium text-[#475467]">生效结束</span>
        <input
          className={CONTROL_CLASS}
          type="datetime-local"
          value={value.endTime}
          disabled={disabled}
          onChange={(event) => update("endTime", event.target.value)}
        />
      </label>

      <details className="rounded-md border border-[#edf0f4] px-3 py-2">
        <summary className="cursor-pointer select-none text-xs font-medium text-[#475467]">
          高级配置
        </summary>
        <div className="mt-3 space-y-3">
          <WorkflowAlertSettings
            value={{
              warningType: value.warningType,
              warningGroupId: value.warningGroupId,
            } satisfies WorkflowAlertOptions}
            onChange={(next) =>
              onChange({
                ...value,
                warningType: next.warningType,
                warningGroupId: next.warningGroupId ?? value.warningGroupId,
              })
            }
            onValidChange={onAlertValidChange}
            disabled={disabled}
          />
          <SelectField
            label="错过调度"
            value={value.missedFirePolicy}
            options={MISSED_FIRE_POLICIES}
            disabled={disabled}
            onChange={(next) =>
              update("missedFirePolicy", next as WorkflowScheduleForm["missedFirePolicy"])
            }
          />
          <SelectField
            label="失败策略"
            value={value.failureStrategy}
            options={FAILURE_STRATEGIES}
            disabled={disabled}
            onChange={(next) =>
              update("failureStrategy", next as WorkflowScheduleForm["failureStrategy"])
            }
          />
          <SelectField
            label="实例优先级"
            value={value.workflowInstancePriority}
            options={PRIORITIES}
            disabled={disabled}
            onChange={(next) =>
              update("workflowInstancePriority", next as WorkflowScheduleForm["workflowInstancePriority"])
            }
          />
          <label className="grid grid-cols-[104px_minmax(0,1fr)] items-center gap-3">
            <span className="text-[13px] font-medium text-[#475467]">Worker Group</span>
            <input
              className={CONTROL_CLASS}
              value={value.workerGroup}
              disabled={disabled}
              onChange={(event) => update("workerGroup", event.target.value)}
            />
          </label>
          <label className="grid grid-cols-[104px_minmax(0,1fr)] items-center gap-3">
            <span className="text-[13px] font-medium text-[#475467]">租户</span>
            <input
              className={CONTROL_CLASS}
              value={value.tenantCode}
              disabled={disabled}
              onChange={(event) => update("tenantCode", event.target.value)}
            />
          </label>
        </div>
      </details>

      <div className="flex justify-end">
        <button
          type="button"
          className="text-xs font-medium text-[#315efb] hover:text-[#244bd1] disabled:cursor-not-allowed disabled:text-[#a5adba]"
          disabled={previewing || disabled || !value.crontab.trim()}
          onClick={onPreview}
        >
          {previewing ? "正在预览..." : "预览触发时间"}
        </button>
      </div>

      {previewTimes.length > 0 ? (
        <div className="rounded-md border border-[#e8edf5] bg-[#fafbfc] p-3">
          <div className="mb-2 text-xs font-semibold text-[#475467]">
            接下来 {previewTimes.length} 次触发时间
          </div>
          <div className="grid gap-1 sm:grid-cols-2">
            {previewTimes.map((time, index) => (
              <div key={time + index} className="text-xs text-[#667085]">
                {index + 1}. {time}
              </div>
            ))}
          </div>
        </div>
      ) : null}
    </div>
  );
}
