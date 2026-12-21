import {
  Button,
  Input,
  SectionCard,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Switch,
  Textarea,
} from "@yak-ops/yak-ui";
import { Plus, Trash2 } from "lucide-react";

import type { DataQualityRuleTemplate, DataQualityTableField } from "@/service/data-quality";
import {
  COMPARISON_OPERATOR_LABELS,
  COMPARISON_OPERATOR_OPTIONS,
  RULE_TYPE_OPTIONS,
} from "../../../presentation";
import {
  createRuleDraft,
  isColumnRule,
  rulePatchFromTemplate,
  type MonitorRuleDraft,
} from "../model";
import { EditorField } from "./editor-field";

function RuleEditor({
  rule,
  index,
  fields,
  templates,
  templatesLoading,
  templatesError,
  disabled,
  onChange,
  onRemove,
}: {
  rule: MonitorRuleDraft;
  index: number;
  fields: DataQualityTableField[];
  templates: DataQualityRuleTemplate[];
  templatesLoading: boolean;
  templatesError: boolean;
  disabled?: boolean;
  onChange: (patch: Partial<MonitorRuleDraft>) => void;
  onRemove: () => void;
}) {
  const columnRequired = isColumnRule(rule.ruleType);
  const isRange = rule.ruleType === "COLUMN_RANGE";
  const isEnum = rule.ruleType === "COLUMN_ENUM";
  const isCustom = rule.ruleType === "CUSTOM_SQL";
  const needsColumn = columnRequired || isCustom;
  const fieldItems = Object.fromEntries(fields.map((field) => [field.fieldName, field.fieldName]));
  const columnOptions = fields.map((field) => (
    <SelectItem key={field.fieldName} value={field.fieldName}>
      <SelectItemText>
        {field.fieldName}
        {field.cnName ? ` · ${field.cnName}` : ""}
      </SelectItemText>
      <SelectItemIndicator />
    </SelectItem>
  ));
  const templateItems: Record<string, string> = Object.fromEntries(
    templates.map((template) => [
      template.templateCode,
      `${template.templateName}${template.builtin ? "（内置）" : ""}`,
    ]),
  );
  const currentTemplateCode = rule.templateCode || rule.ruleType;
  if (
    currentTemplateCode &&
    !Object.prototype.hasOwnProperty.call(templateItems, currentTemplateCode)
  ) {
    const suffix = templatesLoading ? "加载中" : templatesError ? "加载失败" : "不可用";
    templateItems[currentTemplateCode] = `${currentTemplateCode}（${suffix}）`;
  }

  return (
    <div className="rounded-md border border-[var(--yak-components-panel-border)] p-3">
      <div className="flex flex-wrap items-center gap-2">
        <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-[var(--yak-color-hover)] text-xs text-[var(--yak-components-muted-text)]">
          {index + 1}
        </span>
        <div className="min-w-[200px] flex-1">
          <Input
            size="small"
            variant="outlined"
            value={rule.ruleName}
            maxLength={100}
            disabled={disabled}
            placeholder="规则名称"
            onChange={(event) => onChange({ ruleName: event.target.value })}
          />
        </div>
        <label className="flex items-center gap-1.5 text-xs text-[var(--yak-components-muted-text)]">
          <Switch
            size="small"
            checked={rule.enabled}
            disabled={disabled}
            onCheckedChange={(checked) => onChange({ enabled: checked === true })}
          />
          启用
        </label>
        <Button
          size="sm"
          variant="ghost"
          className="text-[var(--yak-components-danger-text)]"
          isDisabled={disabled}
          aria-label="删除规则"
          title="删除规则"
          onClick={onRemove}
        >
          <Trash2 size={14} />
        </Button>
      </div>

      <div className="mt-3 grid gap-3 xl:grid-cols-2">
        <EditorField label="规则模板" align="start">
          <Select<string>
            size="small"
            items={templateItems}
            value={currentTemplateCode}
            disabled={disabled || templatesLoading || templatesError}
            onValueChange={(value) => {
              const template = templates.find((item) => item.templateCode === value);
              if (!template) return;
              const patch = rulePatchFromTemplate(template);
              if (!rule.ruleName.trim() || rule.ruleName === "新建检查规则") {
                patch.ruleName = template.templateName;
              }
              onChange(patch);
            }}
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(templateItems).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </EditorField>
        <EditorField label="规则类型" required>
          <Select<string>
            size="small"
            items={Object.fromEntries(RULE_TYPE_OPTIONS)}
            value={rule.ruleType}
            disabled={disabled}
            onValueChange={(value) => {
              if (!value) return;
              const nextType = value as MonitorRuleDraft["ruleType"];
              onChange({
                templateId: undefined,
                templateCode: nextType,
                ruleType: nextType,
                comparisonOperator:
                  nextType === "COLUMN_RANGE" || nextType === "COLUMN_ENUM" ? "EQ" : "GT",
                threshold: "0",
                thresholdEnd: "",
                enumValuesText: "",
                customSql: "",
              });
            }}
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {RULE_TYPE_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </EditorField>

        {needsColumn ? (
          <EditorField label="字段" required={columnRequired}>
            <Select<string>
              size="small"
              items={columnRequired ? fieldItems : { ...fieldItems, __none__: "不指定字段" }}
              value={rule.columnName || (columnRequired ? null : "__none__")}
              disabled={disabled}
              onValueChange={(value) =>
                onChange({ columnName: !value || value === "__none__" ? "" : value })
              }
            >
              <SelectTrigger variant="outlined">
                <SelectValue placeholder={columnRequired ? "选择字段" : "可选字段"} />
              </SelectTrigger>
              <SelectContent>
                {!columnRequired ? (
                  <SelectItem value="__none__">
                    <SelectItemText>不指定字段</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ) : null}
                {columnOptions}
              </SelectContent>
            </Select>
          </EditorField>
        ) : null}

        {!isRange && !isEnum ? (
          <EditorField label="比较方式" required>
            <Select<string>
              size="small"
              items={COMPARISON_OPERATOR_LABELS}
              value={rule.comparisonOperator}
              disabled={disabled}
              onValueChange={(value) =>
                onChange({
                  comparisonOperator: (value ?? "EQ") as MonitorRuleDraft["comparisonOperator"],
                })
              }
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {COMPARISON_OPERATOR_OPTIONS.map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{label}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </EditorField>
        ) : null}

        {isRange ? (
          <>
            <EditorField label="最小值" required>
              <Input
                size="small"
                variant="outlined"
                value={rule.threshold}
                disabled={disabled}
                placeholder="0"
                onChange={(event) => onChange({ threshold: event.target.value })}
              />
            </EditorField>
            <EditorField label="最大值" required>
              <Input
                size="small"
                variant="outlined"
                value={rule.thresholdEnd}
                disabled={disabled}
                placeholder="100"
                onChange={(event) => onChange({ thresholdEnd: event.target.value })}
              />
            </EditorField>
          </>
        ) : !isEnum ? (
          <>
            <EditorField label={isCustom ? "期望指标" : "阈值"} required>
              <Input
                size="small"
                variant="outlined"
                value={rule.threshold}
                disabled={disabled}
                placeholder="0"
                onChange={(event) => onChange({ threshold: event.target.value })}
              />
            </EditorField>
            {rule.comparisonOperator === "BETWEEN" ? (
              <EditorField label="阈值上限" required>
                <Input
                  size="small"
                  variant="outlined"
                  value={rule.thresholdEnd}
                  disabled={disabled}
                  placeholder="100"
                  onChange={(event) => onChange({ thresholdEnd: event.target.value })}
                />
              </EditorField>
            ) : null}
          </>
        ) : null}
      </div>

      {isEnum ? (
        <div className="mt-3">
          <EditorField label="允许值" required align="start">
            <Textarea
              size="small"
              variant="outlined"
              rows={2}
              value={rule.enumValuesText}
              disabled={disabled}
              placeholder="多个值用逗号分隔，例如 PAID, REFUNDED"
              onValueChange={(value) => onChange({ enumValuesText: String(value) })}
            />
          </EditorField>
        </div>
      ) : null}

      {isCustom ? (
        <div className="mt-3">
          <EditorField label="自定义 SQL" required align="start">
            <Textarea
              size="small"
              variant="outlined"
              rows={4}
              className="font-mono"
              value={rule.customSql}
              disabled={disabled}
              placeholder="SELECT COUNT(*) AS metric_value FROM ${table} WHERE ${where}"
              onValueChange={(value) => onChange({ customSql: String(value) })}
            />
          </EditorField>
        </div>
      ) : null}
    </div>
  );
}

export function MonitorRulesSection({
  rules,
  fields,
  templates,
  templatesLoading,
  templatesError,
  disabled,
  onChange,
}: {
  rules: MonitorRuleDraft[];
  fields: DataQualityTableField[];
  templates: DataQualityRuleTemplate[];
  templatesLoading: boolean;
  templatesError: boolean;
  disabled?: boolean;
  onChange: (rules: MonitorRuleDraft[]) => void;
}) {
  const updateRule = (key: string, patch: Partial<MonitorRuleDraft>) => {
    onChange(rules.map((rule) => (rule.key === key ? { ...rule, ...patch } : rule)));
  };
  return (
    <SectionCard
      title={
        <div className="flex w-full items-center justify-between gap-3">
          <span>检查规则</span>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={disabled}
            onClick={() => onChange([...rules, createRuleDraft()])}
          >
            <Plus size={14} />
            新增规则
          </Button>
        </div>
      }
    >
      <div className="space-y-3">
        {rules.map((rule, index) => (
          <RuleEditor
            key={rule.key}
            rule={rule}
            index={index}
            fields={fields}
            templates={templates}
            templatesLoading={templatesLoading}
            templatesError={templatesError}
            disabled={disabled}
            onChange={(patch) => updateRule(rule.key, patch)}
            onRemove={() => onChange(rules.filter((item) => item.key !== rule.key))}
          />
        ))}
      </div>
    </SectionCard>
  );
}
