import {
  Alert,
  Button,
  Field,
  FieldLabel,
  Input,
  Modal,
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
import { useState, type ReactNode } from "react";

import type {
  DataQualityRuleTemplate,
  DataQualityRuleTemplatePayload,
  DataQualityRuleType,
} from "@/service/data-quality";
import {
  COMPARISON_OPERATOR_LABELS,
  COMPARISON_OPERATOR_OPTIONS,
  RULE_TYPE_OPTIONS,
} from "../presentation";
import {
  buildTemplatePayload,
  createTemplateDraft,
  defaultOperator,
  templateToDraft,
  validateTemplateDraft,
  type TemplateDraft,
} from "./model";

function FormRow({
  label,
  required = false,
  align = "center",
  children,
}: {
  label: ReactNode;
  required?: boolean;
  align?: "center" | "start";
  children: ReactNode;
}) {
  return (
    <Field
      className={`grid grid-cols-[104px_minmax(0,1fr)] !gap-3 ${
        align === "start" ? "items-start" : "items-center"
      }`}
    >
      <FieldLabel required={required} className={align === "start" ? "pt-1.5" : undefined}>
        {label}
      </FieldLabel>
      <div className="min-w-0">{children}</div>
    </Field>
  );
}

export function TemplateFormModal({
  template,
  initialFolderId,
  folderItems,
  pending,
  onClose,
  onSubmit,
}: {
  template?: DataQualityRuleTemplate;
  initialFolderId?: number;
  folderItems: Record<string, string>;
  pending: boolean;
  onClose: () => void;
  onSubmit: (payload: DataQualityRuleTemplatePayload) => void;
}) {
  const [draft, setDraft] = useState<TemplateDraft>(() =>
    template ? templateToDraft(template) : createTemplateDraft(initialFolderId),
  );
  const [error, setError] = useState<string>();
  const update = (patch: Partial<TemplateDraft>) => {
    setDraft((current) => ({ ...current, ...patch }));
    setError(undefined);
  };
  const isRange = draft.ruleType === "COLUMN_RANGE";
  const isEnum = draft.ruleType === "COLUMN_ENUM";
  const isCustom = draft.ruleType === "CUSTOM_SQL";

  const submit = () => {
    const validationError = validateTemplateDraft(draft);
    if (validationError) {
      setError(validationError);
      return;
    }
    onSubmit(buildTemplatePayload(draft));
  };

  return (
    <Modal
      open
      centered
      width={760}
      title={template ? "编辑规则模板" : "新建规则模板"}
      onClose={() => {
        if (!pending) onClose();
      }}
      footer={
        <>
          <Button size="sm" variant="secondary" isDisabled={pending} onClick={onClose}>
            取消
          </Button>
          <Button
            size="sm"
            variant="primary"
            isPending={pending}
            isDisabled={pending}
            onClick={submit}
          >
            保存
          </Button>
        </>
      }
    >
      <div className="space-y-3">
        {error ? <Alert>{error}</Alert> : null}
        <FormRow label="模板名称" required>
          <Input
            size="small"
            variant="outlined"
            value={draft.templateName}
            maxLength={100}
            disabled={pending}
            placeholder="例如：订单金额范围校验"
            onChange={(event) => update({ templateName: event.target.value })}
          />
        </FormRow>
        <FormRow label="模板编码" required>
          <Input
            size="small"
            variant="outlined"
            value={draft.templateCode}
            maxLength={64}
            disabled={pending}
            placeholder="2-64 位字母、数字或下划线，例如 ORDER_AMOUNT_RANGE"
            onChange={(event) => update({ templateCode: event.target.value.toUpperCase() })}
          />
        </FormRow>
        <FormRow label="规则类型" required>
          <Select<string>
            size="small"
            items={Object.fromEntries(RULE_TYPE_OPTIONS)}
            value={draft.ruleType}
            disabled={pending}
            onValueChange={(value) => {
              if (!value) return;
              const nextType = value as DataQualityRuleType;
              update({
                ruleType: nextType,
                comparisonOperator: defaultOperator(nextType),
                threshold: nextType === "COLUMN_ENUM" ? "" : "0",
                thresholdEnd: nextType === "COLUMN_RANGE" ? "100" : "",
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
        </FormRow>
        <FormRow label="质量维度">
          <Input
            size="small"
            variant="outlined"
            value={draft.qualityDimension}
            maxLength={40}
            disabled={pending}
            placeholder="留空使用规则类型默认维度"
            onChange={(event) => update({ qualityDimension: event.target.value })}
          />
        </FormRow>
        <FormRow label="所属目录">
          <Select<string>
            size="small"
            items={folderItems}
            value={draft.folderId || "__root__"}
            disabled={pending}
            onValueChange={(value) =>
              update({ folderId: !value || value === "__root__" ? "" : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(folderItems).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </FormRow>
        <FormRow label="模板说明" align="start">
          <Textarea
            size="small"
            variant="outlined"
            rows={2}
            maxLength={500}
            value={draft.description}
            disabled={pending}
            placeholder="说明模板的检查目标和使用场景"
            onValueChange={(value) => update({ description: String(value) })}
          />
        </FormRow>

        <div className="border-t border-[var(--yak-components-panel-border)] pt-3">
          <div className="mb-2 text-xs font-medium text-[var(--yak-components-panel-text)]">
            默认规则参数
          </div>
          <div className="space-y-3">
            {!isRange && !isEnum ? (
              <FormRow label="比较方式" required>
                <Select<string>
                  size="small"
                  items={COMPARISON_OPERATOR_LABELS}
                  value={draft.comparisonOperator}
                  disabled={pending}
                  onValueChange={(value) =>
                    update({
                      comparisonOperator: (value ?? "EQ") as TemplateDraft["comparisonOperator"],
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
              </FormRow>
            ) : null}
            {isRange ? (
              <>
                <FormRow label="最小值" required>
                  <Input
                    size="small"
                    variant="outlined"
                    value={draft.threshold}
                    disabled={pending}
                    placeholder="0"
                    onChange={(event) => update({ threshold: event.target.value })}
                  />
                </FormRow>
                <FormRow label="最大值" required>
                  <Input
                    size="small"
                    variant="outlined"
                    value={draft.thresholdEnd}
                    disabled={pending}
                    placeholder="100"
                    onChange={(event) => update({ thresholdEnd: event.target.value })}
                  />
                </FormRow>
              </>
            ) : isEnum ? (
              <FormRow label="允许值" required align="start">
                <Textarea
                  size="small"
                  variant="outlined"
                  rows={2}
                  value={draft.enumValuesText}
                  disabled={pending}
                  placeholder="多个值用逗号分隔，例如 PAID, REFUNDED"
                  onValueChange={(value) => update({ enumValuesText: String(value) })}
                />
              </FormRow>
            ) : (
              <>
                <FormRow label={isCustom ? "期望指标" : "阈值"} required>
                  <Input
                    size="small"
                    variant="outlined"
                    value={draft.threshold}
                    disabled={pending}
                    placeholder="0"
                    onChange={(event) => update({ threshold: event.target.value })}
                  />
                </FormRow>
                {draft.comparisonOperator === "BETWEEN" ? (
                  <FormRow label="阈值上限" required>
                    <Input
                      size="small"
                      variant="outlined"
                      value={draft.thresholdEnd}
                      disabled={pending}
                      placeholder="100"
                      onChange={(event) => update({ thresholdEnd: event.target.value })}
                    />
                  </FormRow>
                ) : null}
                {isCustom ? (
                  <FormRow label="自定义 SQL" required align="start">
                    <Textarea
                      size="small"
                      variant="outlined"
                      rows={4}
                      className="font-mono"
                      value={draft.customSql}
                      disabled={pending}
                      placeholder="SELECT COUNT(*) AS metric_value FROM ${table} WHERE ${where}"
                      onValueChange={(value) => update({ customSql: String(value) })}
                    />
                  </FormRow>
                ) : null}
              </>
            )}
            <FormRow label="排序">
              <Input
                size="small"
                variant="outlined"
                type="number"
                min={0}
                step={1}
                value={draft.sortOrder}
                disabled={pending}
                onChange={(event) => update({ sortOrder: event.target.value })}
              />
            </FormRow>
            <FormRow label="启用">
              <label className="flex items-center gap-2 text-xs text-[var(--yak-components-panel-text)]">
                <Switch
                  size="small"
                  checked={draft.enabled}
                  disabled={pending}
                  onCheckedChange={(checked) => update({ enabled: checked === true })}
                />
                {draft.enabled ? "启用" : "停用"}
              </label>
            </FormRow>
          </div>
        </div>
      </div>
    </Modal>
  );
}
