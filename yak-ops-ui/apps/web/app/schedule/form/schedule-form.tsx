import {
  Button,
  Calendar,
  CalendarDateTime,
  CollapseSection,
  CronSchedulerPicker,
  DateField,
  DateI18nProvider,
  DatePicker,
  Field,
  FieldLabel,
  Input,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";
import type { WorkflowScheduleForm } from "@/app/data-development/workflow-editor/panels/workflow-side-panel/shared/types";
import { WorkflowAlertSettings } from "@/app/workflow/alert-settings";
import type { WorkflowAlertOptions } from "@/service/workflow/execution";

const FIELD_CLASS = "grid grid-cols-[104px_minmax(0,1fr)] items-center !gap-3";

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

function parseDateTime(value: string): CalendarDateTime | null {
  const matched = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(value);
  if (!matched) return null;

  try {
    return new CalendarDateTime(
      Number(matched[1]),
      Number(matched[2]),
      Number(matched[3]),
      Number(matched[4]),
      Number(matched[5]),
    );
  } catch {
    return null;
  }
}

function ScheduleDateTimeField({
  label,
  value,
  disabled,
  onChange,
}: {
  label: string;
  value: string;
  disabled: boolean;
  onChange: (value: string) => void;
}) {
  return (
    <Field className={FIELD_CLASS}>
      <FieldLabel>{label}</FieldLabel>
      <DateI18nProvider locale="zh-CN">
        <DatePicker<CalendarDateTime>
          aria-label={label}
          granularity="minute"
          value={parseDateTime(value)}
          isDisabled={disabled}
          onChange={(next) => onChange(next ? next.toString().slice(0, 16) : "")}
        >
          <DateField.Group fullWidth variant="outlined">
            <DateField.Input className="min-w-0 px-2">
              {(segment) => <DateField.Segment segment={segment} />}
            </DateField.Input>
            <DateField.Suffix>
              <DatePicker.Trigger aria-label={`选择${label}`}>
                <DatePicker.TriggerIndicator />
              </DatePicker.Trigger>
            </DateField.Suffix>
          </DateField.Group>
          <DatePicker.Popover className="w-auto">
            <Calendar aria-label={label} firstDayOfWeek="mon">
              <Calendar.Header>
                <Calendar.NavButton slot="previous" aria-label="上个月" />
                <Calendar.Heading />
                <Calendar.NavButton slot="next" aria-label="下个月" />
              </Calendar.Header>
              <Calendar.Grid>
                <Calendar.GridHeader>
                  {(day) => <Calendar.HeaderCell>{day}</Calendar.HeaderCell>}
                </Calendar.GridHeader>
                <Calendar.GridBody>
                  {(date) => <Calendar.Cell date={date} />}
                </Calendar.GridBody>
              </Calendar.Grid>
            </Calendar>
          </DatePicker.Popover>
        </DatePicker>
      </DateI18nProvider>
    </Field>
  );
}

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
  const items = Object.fromEntries(options.map((option) => [option.value, option.label]));

  return (
    <Field className={FIELD_CLASS}>
      <FieldLabel>{label}</FieldLabel>
      <Select<string>
        size="small"
        items={items}
        value={value}
        disabled={disabled}
        onValueChange={(next) => {
          if (next !== null) onChange(next);
        }}
      >
        <SelectTrigger variant="outlined">
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          {options.map((option) => (
            <SelectItem key={option.value} value={option.value}>
              <SelectItemText>{option.label}</SelectItemText>
              <SelectItemIndicator />
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </Field>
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
      <Field className={FIELD_CLASS}>
        <FieldLabel>Cron 表达式</FieldLabel>
        <CronSchedulerPicker
          value={value.crontab}
          disabled={disabled}
          allowClear
          placeholder="点击配置 Cron"
          size="small"
          variant="outlined"
          onValueChange={(crontab) => update("crontab", crontab)}
        />
      </Field>

      <SelectField
        label="时区"
        value={value.timezoneId}
        options={zones.map((zone) => ({ value: zone, label: zone }))}
        disabled={disabled}
        onChange={(timezoneId) => update("timezoneId", timezoneId)}
      />

      <ScheduleDateTimeField
        label="生效开始"
        value={value.startTime}
        disabled={disabled}
        onChange={(startTime) => update("startTime", startTime)}
      />

      <ScheduleDateTimeField
        label="生效结束"
        value={value.endTime}
        disabled={disabled}
        onChange={(endTime) => update("endTime", endTime)}
      />

      <CollapseSection
        title="高级配置"
        defaultOpen={false}
        disabled={disabled}
        triggerClassName="!h-8 rounded-md px-3"
        contentClassName="space-y-3"
      >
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

        <Field className={FIELD_CLASS}>
          <FieldLabel>Worker Group</FieldLabel>
          <Input
            size="small"
            variant="outlined"
            value={value.workerGroup}
            disabled={disabled}
            onChange={(event) => update("workerGroup", event.target.value)}
          />
        </Field>

        <Field className={FIELD_CLASS}>
          <FieldLabel>租户</FieldLabel>
          <Input
            size="small"
            variant="outlined"
            value={value.tenantCode}
            disabled={disabled}
            onChange={(event) => update("tenantCode", event.target.value)}
          />
        </Field>
      </CollapseSection>

      <div className="flex justify-end">
        <Button
          size="sm"
          variant="ghost"
          isDisabled={previewing || disabled || !value.crontab.trim()}
          onClick={onPreview}
        >
          {previewing ? "正在预览..." : "预览触发时间"}
        </Button>
      </div>

      {previewTimes.length > 0 ? (
        <div className="rounded-md border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] p-3">
          <div className="mb-2 text-xs font-semibold text-[var(--yak-components-panel-text)]">
            接下来 {previewTimes.length} 次触发时间
          </div>
          <div className="grid gap-1 sm:grid-cols-2">
            {previewTimes.map((time, index) => (
              <div key={time + index} className="text-xs text-[var(--yak-components-muted-text)]">
                {index + 1}. {time}
              </div>
            ))}
          </div>
        </div>
      ) : null}
    </div>
  );
}
