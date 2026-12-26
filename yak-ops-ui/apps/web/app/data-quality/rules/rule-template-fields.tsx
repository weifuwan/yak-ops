import {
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
  Textarea,
} from "@yak-ops/yak-ui";

import type { DataQualityRuleTemplate, DataQualityRuleThreshold } from "@/service/data-quality";
import { OPERATOR_OPTIONS, THRESHOLD_LEVEL_LABELS } from "@/service/data-quality/presentation";

function thresholdDotClass(level: string) {
  if (level === "RED") return "bg-[var(--yak-components-danger-text)]";
  if (level === "ORANGE") return "bg-amber-500";
  return "bg-[var(--yak-color-success)]";
}

export function parseEnumText(text: string) {
  return text
    .split(/[,\n，]/)
    .map((item) => item.trim())
    .filter(Boolean);
}

export function paramsTextFromRule(
  template: DataQualityRuleTemplate,
  params: Record<string, unknown> | undefined,
) {
  const result: Record<string, string> = {};
  for (const param of template.params) {
    const value = params?.[param.key];
    if (param.type === "ENUM_VALUES" && Array.isArray(value)) {
      result[param.key] = value.map(String).join(", ");
    } else if (value !== undefined && value !== null) {
      result[param.key] = String(value);
    } else {
      result[param.key] = param.defaultValue ?? "";
    }
  }
  return result;
}

export function defaultsForTemplate(template: DataQualityRuleTemplate): DataQualityRuleThreshold[] {
  return template.defaultThresholds.map((threshold) => ({
    level: threshold.level,
    operator: threshold.operator,
    value: threshold.value,
    operatorSymbol: threshold.operatorSymbol,
  }));
}

export function buildTemplateParams(
  template: DataQualityRuleTemplate,
  paramsText: Record<string, string>,
) {
  const params: Record<string, unknown> = {};
  for (const param of template.params) {
    const value = (paramsText[param.key] ?? "").trim();
    if (!value) {
      if (param.required) {
        throw new Error(`请填写${param.label}`);
      }
      continue;
    }
    if (param.type === "ENUM_VALUES") {
      const values = parseEnumText(value);
      if (values.length === 0) {
        throw new Error(`${param.label}至少需要一个值`);
      }
      params[param.key] = values;
    } else {
      params[param.key] = value;
    }
  }
  return params;
}

export function validateThresholdValues(thresholds: DataQualityRuleThreshold[]) {
  for (const threshold of thresholds) {
    if (!threshold.value.trim()) {
      return `${THRESHOLD_LEVEL_LABELS[threshold.level]}需要填写比较值`;
    }
  }
  return undefined;
}

export function TemplateParamsEditor({
  template,
  paramsText,
  disabled,
  onChange,
}: {
  template: DataQualityRuleTemplate;
  paramsText: Record<string, string>;
  disabled?: boolean;
  onChange: (next: Record<string, string>) => void;
}) {
  if (template.params.length === 0) return null;
  return (
    <div className="space-y-2 rounded-md border border-[var(--yak-components-panel-border)] p-3">
      <div className="text-xs font-medium text-[var(--yak-components-muted-text)]">模板参数</div>
      {template.params.map((param) => {
        const value = paramsText[param.key] ?? "";
        const setValue = (next: string) => onChange({ ...paramsText, [param.key]: next });
        return (
          <Field
            key={param.key}
            className="grid grid-cols-[100px_minmax(0,1fr)] items-start !gap-3"
          >
            <FieldLabel required={param.required} className="pt-1.5">
              {param.label}
            </FieldLabel>
            <div className="min-w-0">
              {param.type === "SQL" ? (
                <Textarea
                  size="small"
                  variant="outlined"
                  rows={3}
                  value={value}
                  disabled={disabled}
                  placeholder={param.placeholder ?? undefined}
                  onValueChange={(next) => setValue(String(next))}
                />
              ) : (
                <Input
                  size="small"
                  variant="outlined"
                  value={value}
                  disabled={disabled}
                  placeholder={param.placeholder ?? undefined}
                  onChange={(event) => setValue(event.target.value)}
                />
              )}
              {param.type === "ENUM_VALUES" ? (
                <div className="mt-1 text-xs text-[var(--yak-components-muted-text)]">
                  多个值用逗号分隔
                </div>
              ) : null}
              {param.type === "SQL" ? (
                <div className="mt-1 text-xs text-[var(--yak-components-muted-text)]">
                  {
                    "支持 ${table}、${where} 占位符，以及业务日期变量 ${bizdate}、${bizdate-1}、${bizdate:yyyy-MM-dd}。"
                  }
                </div>
              ) : null}
            </div>
          </Field>
        );
      })}
    </div>
  );
}

export function ThresholdEditor({
  thresholds,
  inline = false,
  disabled,
  onChange,
}: {
  thresholds: DataQualityRuleThreshold[];
  inline?: boolean;
  disabled?: boolean;
  onChange: (next: DataQualityRuleThreshold[]) => void;
}) {
  return (
    <div
      className={
        inline
          ? "max-w-[680px] space-y-2"
          : "space-y-2 rounded-md border border-[var(--yak-components-panel-border)] p-3"
      }
    >
      {!inline && (
        <div className="text-xs font-medium text-[var(--yak-components-muted-text)]">监控阈值</div>
      )}
      {thresholds.map((threshold, index) => (
        <Field
          key={threshold.level}
          className={
            inline
              ? "grid items-center !gap-2 @min-[640px]:grid-cols-[80px_minmax(0,1fr)]"
              : "grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3"
          }
        >
          <FieldLabel required>
            <span className="inline-flex items-center gap-1.5">
              <span
                className={`inline-block size-1.5 rounded-full ${thresholdDotClass(threshold.level)}`}
              />
              {THRESHOLD_LEVEL_LABELS[threshold.level]}
            </span>
          </FieldLabel>
          <div className="flex min-w-0 items-center gap-2">
            <div className={inline ? "w-[45%] shrink-0" : "w-[96px] shrink-0"}>
              <Select<string>
                size="small"
                items={Object.fromEntries(OPERATOR_OPTIONS)}
                value={threshold.operator}
                disabled={disabled}
                onValueChange={(value) => {
                  if (value) {
                    onChange(
                      thresholds.map((item, itemIndex) =>
                        itemIndex === index
                          ? {
                              ...item,
                              operator: value as DataQualityRuleThreshold["operator"],
                              operatorSymbol: undefined,
                            }
                          : item,
                      ),
                    );
                  }
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {OPERATOR_OPTIONS.map(([value, label]) => (
                    <SelectItem key={value} value={value}>
                      <SelectItemText>{label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <Input
              size="small"
              variant="outlined"
              value={threshold.value}
              disabled={disabled}
              onChange={(event) =>
                onChange(
                  thresholds.map((item, itemIndex) =>
                    itemIndex === index ? { ...item, value: event.target.value } : item,
                  ),
                )
              }
            />
          </div>
        </Field>
      ))}
    </div>
  );
}
