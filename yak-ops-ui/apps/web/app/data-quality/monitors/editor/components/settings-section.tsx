import {
  CronSchedulerPicker,
  Input,
  SectionCard,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";

import { WorkflowAlertSettings } from "@/app/components/alert-settings";
import { FAILURE_ACTION_LABELS, RUN_MODE_LABELS } from "../../../presentation";
import type { MonitorDraft } from "../model";
import { EditorField } from "./editor-field";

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

export function MonitorSettingsSection({
  draft,
  disabled,
  onChange,
}: {
  draft: MonitorDraft;
  disabled?: boolean;
  onChange: (patch: Partial<MonitorDraft>) => void;
}) {
  const zones = [...new Set([...TIME_ZONES, draft.scheduleTimezone])].filter(Boolean);
  return (
    <SectionCard title="执行与调度设置">
      <div className="space-y-3">
        <EditorField label="运行方式" required>
          <Select<string>
            size="small"
            items={RUN_MODE_LABELS}
            value={draft.runMode}
            disabled={disabled}
            onValueChange={(value) =>
              onChange({
                runMode: (value ?? "MANUAL") as MonitorDraft["runMode"],
              })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(RUN_MODE_LABELS).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </EditorField>

        {draft.runMode === "SCHEDULE" ? (
          <>
            <EditorField label="Cron 表达式" required>
              <CronSchedulerPicker
                value={draft.cronExpression}
                disabled={disabled}
                size="small"
                variant="outlined"
                onValueChange={(value) => onChange({ cronExpression: value })}
              />
            </EditorField>
            <EditorField label="时区">
              <Select<string>
                size="small"
                items={Object.fromEntries(zones.map((zone) => [zone, zone]))}
                value={draft.scheduleTimezone}
                disabled={disabled}
                onValueChange={(value) => {
                  if (value) onChange({ scheduleTimezone: value });
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {zones.map((zone) => (
                    <SelectItem key={zone} value={zone}>
                      <SelectItemText>{zone}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </EditorField>
          </>
        ) : null}

        <EditorField label="失败策略">
          <Select<string>
            size="small"
            items={FAILURE_ACTION_LABELS}
            value={draft.ruleFailureAction}
            disabled={disabled}
            onValueChange={(value) =>
              onChange({
                ruleFailureAction: (value ?? "CONTINUE") as MonitorDraft["ruleFailureAction"],
              })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(FAILURE_ACTION_LABELS).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </EditorField>

        <div className="border-t border-[var(--yak-components-panel-border)] pt-3">
          <WorkflowAlertSettings
            value={{
              warningType: draft.warningType,
              warningGroupId: draft.warningGroupId,
            }}
            disabled={disabled}
            onChange={(next) =>
              onChange({
                warningType: next.warningType,
                warningGroupId: next.warningGroupId,
              })
            }
          />
        </div>

        <EditorField label="Worker 分组">
          <Input
            size="small"
            variant="outlined"
            value={draft.workerGroup}
            maxLength={255}
            disabled={disabled}
            placeholder="default"
            onChange={(event) => onChange({ workerGroup: event.target.value })}
          />
        </EditorField>
        <EditorField label="租户">
          <Input
            size="small"
            variant="outlined"
            value={draft.tenantCode}
            maxLength={255}
            disabled={disabled}
            placeholder="default"
            onChange={(event) => onChange({ tenantCode: event.target.value })}
          />
        </EditorField>
      </div>
    </SectionCard>
  );
}
