import { useQuery, useQueryClient } from "@tanstack/react-query";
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
  Skeleton,
  Switch,
  Textarea,
  toast,
} from "@yak-ops/yak-ui";
import { useMemo, useState } from "react";

import {
  createQualityRule,
  getQualityTable,
  listQualityRuleTemplates,
  updateQualityRule,
  type DataQualityCompareMode,
  type DataQualityQualityDimension,
  type DataQualityRule,
  type DataQualityRulePayload,
  type DataQualityRuleTemplate,
  type DataQualityRuleThreshold,
  type DataQualitySeverity,
  type DataQualityTable,
  type DataQualityTableField,
} from "@/service/data-quality";
import {
  COMPARE_MODE_OPTIONS,
  QUALITY_DIMENSION_OPTIONS,
  RULE_SCOPE_LABELS,
} from "@/service/data-quality/presentation";
import { qualityKeys, useQualityScope } from "../query-keys";
import {
  buildTemplateParams,
  defaultsForTemplate,
  paramsTextFromRule,
  TemplateParamsEditor,
  ThresholdEditor,
  validateThresholdValues,
} from "./rule-template-fields";

function RuleEditorForm({
  mode,
  dimensionTableId,
  rule,
  createInMonitor,
  templates,
  table,
  onClose,
  onSaved,
}: {
  mode: "create" | "edit";
  dimensionTableId: string;
  rule?: DataQualityRule;
  createInMonitor?: (payload: DataQualityRulePayload) => Promise<void>;
  templates: DataQualityRuleTemplate[];
  table?: DataQualityTable;
  onClose: () => void;
  onSaved: (rule: DataQualityRule) => void;
}) {
  const scope = useQualityScope();
  const queryClient = useQueryClient();
  const fields = useMemo<DataQualityTableField[]>(() => table?.fields ?? [], [table]);
  const initialTemplate = useMemo(() => {
    if (rule) {
      return templates.find((item) => item.code === rule.templateCode) ?? templates[0];
    }
    return templates[0];
  }, [rule, templates]);
  const [ruleName, setRuleName] = useState(rule?.ruleName ?? initialTemplate?.name ?? "");
  const [templateCode, setTemplateCode] = useState(
    rule?.templateCode ?? initialTemplate?.code ?? "",
  );
  const [fieldName, setFieldName] = useState(rule?.fieldName ?? "");
  const [severity, setSeverity] = useState<DataQualitySeverity>(rule?.severity ?? "WEAK");
  const [compareMode, setCompareMode] = useState<DataQualityCompareMode>(
    rule?.compareMode ?? "FIXED",
  );
  const [baselineDays, setBaselineDays] = useState(String(rule?.baselineDays ?? 1));
  const [qualityDimension, setQualityDimension] = useState<DataQualityQualityDimension>(
    rule?.qualityDimension ?? initialTemplate?.qualityDimension ?? "COMPLETENESS",
  );
  const [thresholds, setThresholds] = useState<DataQualityRuleThreshold[]>(
    rule?.thresholds?.length
      ? rule.thresholds
      : initialTemplate
        ? defaultsForTemplate(initialTemplate)
        : [],
  );
  const [paramsText, setParamsText] = useState<Record<string, string>>(
    initialTemplate ? paramsTextFromRule(initialTemplate, rule?.params) : {},
  );
  const [description, setDescription] = useState(rule?.description ?? "");
  const [enabled, setEnabled] = useState(rule?.enabled ?? true);
  const [error, setError] = useState<string>();
  const [saving, setSaving] = useState(false);

  const template = templates.find((item) => item.code === templateCode) ?? initialTemplate;
  const categoryOrder: string[] = [];
  const grouped = new Map<string, DataQualityRuleTemplate[]>();
  for (const item of templates) {
    if (!grouped.has(item.category)) {
      grouped.set(item.category, []);
      categoryOrder.push(item.category);
    }
    grouped.get(item.category)!.push(item);
  }

  if (!template) {
    return (
      <div className="p-4">
        <Alert>暂无可用的规则模板</Alert>
      </div>
    );
  }

  const selectTemplate = (next: DataQualityRuleTemplate) => {
    setTemplateCode(next.code);
    setQualityDimension(next.qualityDimension);
    setThresholds(defaultsForTemplate(next));
    setParamsText(paramsTextFromRule(next, undefined));
    if (!next.supportsHistoricalBaseline) {
      setCompareMode("FIXED");
      setBaselineDays("1");
    }
    if (next.ruleScope === "TABLE") {
      setFieldName("");
    }
    if (!ruleName.trim() || templates.some((item) => item.name === ruleName)) {
      setRuleName(next.name);
    }
    setError(undefined);
  };

  const submit = async () => {
    if (!ruleName.trim()) {
      setError("请填写规则名称");
      return;
    }
    if (template.ruleScope === "COLUMN" && !fieldName) {
      setError("字段级规则需要选择字段");
      return;
    }
    let params: Record<string, unknown>;
    try {
      params = buildTemplateParams(template, paramsText);
    } catch (paramsError) {
      setError(paramsError instanceof Error ? paramsError.message : "模板参数配置不正确");
      return;
    }
    const thresholdError = validateThresholdValues(thresholds);
    if (thresholdError) {
      setError(thresholdError);
      return;
    }
    const normalizedBaselineDays = Number(baselineDays);
    if (
      template.supportsHistoricalBaseline &&
      compareMode !== "FIXED" &&
      (!Number.isInteger(normalizedBaselineDays) ||
        normalizedBaselineDays < 1 ||
        normalizedBaselineDays > 90)
    ) {
      setError("基准天数必须为 1-90 的整数");
      return;
    }
    const payload: DataQualityRulePayload = {
      compareMode: template.supportsHistoricalBaseline ? compareMode : "FIXED",
      baselineDays:
        template.supportsHistoricalBaseline && compareMode !== "FIXED" ? normalizedBaselineDays : 1,
      dimensionTableId,
      fieldName: template.ruleScope === "COLUMN" ? fieldName : null,
      ruleName: ruleName.trim(),
      templateCode: template.code,
      qualityDimension,
      severity,
      thresholds: thresholds.map((item) => ({
        level: item.level,
        operator: item.operator,
        value: item.value.trim(),
      })),
      params,
      description: description.trim() || null,
      enabled,
    };
    setSaving(true);
    setError(undefined);
    try {
      const saved =
        mode === "edit" && rule
          ? await updateQualityRule(rule.id, payload)
          : createInMonitor
            ? await createInMonitor(payload)
            : await createQualityRule(payload);
      toast.success(mode === "edit" ? "规则已保存" : "规则已创建");
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
      if (saved) onSaved(saved);
      else onClose();
    } catch (submitError) {
      setError(submitError instanceof Error ? submitError.message : "保存规则失败");
    } finally {
      setSaving(false);
    }
  };

  const fieldItems = Object.fromEntries(
    fields.map((field) => [
      field.fieldName,
      `${field.fieldName}${field.dataType ? ` (${field.dataType})` : ""}${field.cnName ? ` · ${field.cnName}` : ""}`,
    ]),
  );

  return (
    <>
      <div className="grid min-h-0 flex-1 grid-cols-[228px_minmax(0,1fr)] overflow-hidden">
        <aside className="min-h-0 overflow-y-auto border-r border-[var(--yak-components-panel-border)] pr-3">
          <div className="mb-2 text-sm font-medium">从规则模板新建</div>
          {categoryOrder.map((category) => (
            <div key={category} className="mb-3">
              <div className="mb-1 text-xs font-medium text-[var(--yak-components-muted-text)]">
                {category}
              </div>
              <div className="space-y-0.5">
                {grouped.get(category)!.map((item) => {
                  const active = item.code === template.code;
                  return (
                    <button
                      key={item.code}
                      type="button"
                      className={`block w-full rounded px-2 py-1.5 text-left text-xs ${
                        active
                          ? "bg-[var(--yak-color-hover)] text-[var(--yak-color-primary)]"
                          : "text-[var(--yak-components-panel-text)] hover:bg-[var(--yak-color-hover)]"
                      }`}
                      onClick={() => selectTemplate(item)}
                    >
                      {item.name}
                    </button>
                  );
                })}
              </div>
            </div>
          ))}
        </aside>
        <div className="min-h-0 space-y-3 overflow-y-auto pl-4">
          {error ? <Alert>{error}</Alert> : null}
          <div className="rounded-md border border-[var(--yak-components-panel-border)] px-3 py-2 text-xs">
            <div className="flex items-center justify-between">
              <span className="text-[var(--yak-components-muted-text)]">规则模板</span>
              <span className="font-medium">{template.name}</span>
            </div>
            <div className="mt-1 text-[var(--yak-components-muted-text)]">
              {template.description}
            </div>
          </div>
          <div className="grid gap-3 xl:grid-cols-2">
            <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
              <FieldLabel required>规则名称</FieldLabel>
              <Input
                size="small"
                variant="outlined"
                value={ruleName}
                maxLength={200}
                disabled={saving}
                onChange={(event) => setRuleName(event.target.value)}
              />
            </Field>
            <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
              <FieldLabel>质量维度</FieldLabel>
              <Select<string>
                size="small"
                items={Object.fromEntries(QUALITY_DIMENSION_OPTIONS)}
                value={qualityDimension}
                disabled={saving}
                onValueChange={(value) => {
                  if (value) setQualityDimension(value as DataQualityQualityDimension);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {QUALITY_DIMENSION_OPTIONS.map(([value, label]) => (
                    <SelectItem key={value} value={value}>
                      <SelectItemText>{label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </Field>
            <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
              <FieldLabel>关联范围</FieldLabel>
              <div className="text-xs">{RULE_SCOPE_LABELS[template.ruleScope]}</div>
            </Field>
            {template.ruleScope === "COLUMN" ? (
              <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
                <FieldLabel required>规则字段</FieldLabel>
                <Select<string>
                  size="small"
                  items={fieldItems}
                  value={fieldName || null}
                  disabled={saving}
                  onValueChange={(value) => {
                    if (value) setFieldName(value);
                  }}
                >
                  <SelectTrigger variant="outlined">
                    <SelectValue placeholder="选择字段" />
                  </SelectTrigger>
                  <SelectContent>
                    {fields.map((field) => (
                      <SelectItem key={field.fieldName} value={field.fieldName}>
                        <SelectItemText>
                          {field.fieldName}
                          {field.dataType ? ` (${field.dataType})` : ""}
                        </SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </Field>
            ) : null}
            <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
              <FieldLabel>重要程度</FieldLabel>
              <Select<DataQualitySeverity>
                size="small"
                items={{ STRONG: "强规则", WEAK: "弱规则" }}
                value={severity}
                disabled={saving}
                onValueChange={(value) => {
                  if (value) setSeverity(value);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {(["STRONG", "WEAK"] as const).map((item) => (
                    <SelectItem key={item} value={item}>
                      <SelectItemText>{item === "STRONG" ? "强规则" : "弱规则"}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </Field>
            <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
              <FieldLabel>启用状态</FieldLabel>
              <div>
                <Switch
                  size="small"
                  checked={enabled}
                  disabled={saving}
                  onCheckedChange={(checked) => setEnabled(checked === true)}
                />
              </div>
            </Field>
            {template.supportsHistoricalBaseline ? (
              <>
                <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
                  <FieldLabel>比较方式</FieldLabel>
                  <Select<DataQualityCompareMode>
                    size="small"
                    items={Object.fromEntries(COMPARE_MODE_OPTIONS)}
                    value={compareMode}
                    disabled={saving}
                    onValueChange={(value) => {
                      if (value) setCompareMode(value);
                    }}
                  >
                    <SelectTrigger variant="outlined">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {COMPARE_MODE_OPTIONS.map(([value, label]) => (
                        <SelectItem key={value} value={value}>
                          <SelectItemText>{label}</SelectItemText>
                          <SelectItemIndicator />
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </Field>
                {compareMode !== "FIXED" ? (
                  <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
                    <FieldLabel required>基准天数</FieldLabel>
                    <Input
                      size="small"
                      variant="outlined"
                      type="number"
                      min={1}
                      max={90}
                      value={baselineDays}
                      disabled={saving}
                      onChange={(event) => setBaselineDays(event.target.value)}
                    />
                  </Field>
                ) : null}
              </>
            ) : null}
          </div>
          <TemplateParamsEditor
            template={template}
            paramsText={paramsText}
            disabled={saving}
            onChange={setParamsText}
          />
          <ThresholdEditor thresholds={thresholds} disabled={saving} onChange={setThresholds} />
          <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-start !gap-3">
            <FieldLabel className="pt-1.5">描述</FieldLabel>
            <Textarea
              size="small"
              variant="outlined"
              rows={2}
              value={description}
              maxLength={500}
              disabled={saving}
              placeholder={template.description}
              onValueChange={(next) => setDescription(String(next))}
            />
          </Field>
        </div>
      </div>
      <footer className="flex shrink-0 items-center justify-end gap-2 border-t border-[var(--yak-components-panel-border)] px-5 py-3">
        <Button size="sm" variant="secondary" isDisabled={saving} onClick={onClose}>
          取消
        </Button>
        <Button size="sm" variant="primary" isPending={saving} isDisabled={saving} onClick={submit}>
          确定
        </Button>
      </footer>
    </>
  );
}

export function RuleEditorModal({
  open,
  mode,
  dimensionTableId,
  rule,
  createInMonitor,
  onClose,
  onSaved,
}: {
  open: boolean;
  mode: "create" | "edit";
  dimensionTableId: string;
  rule?: DataQualityRule;
  createInMonitor?: (payload: DataQualityRulePayload) => Promise<void>;
  onClose: () => void;
  onSaved: (rule: DataQualityRule) => void;
}) {
  const scope = useQualityScope();
  const templatesQuery = useQuery({
    queryKey: qualityKeys.ruleTemplates(scope),
    queryFn: ({ signal }) => listQualityRuleTemplates(signal),
    enabled: open && Boolean(scope),
    staleTime: 60_000,
  });
  const tableQuery = useQuery({
    queryKey: qualityKeys.table(scope, dimensionTableId),
    queryFn: ({ signal }) => getQualityTable(dimensionTableId, signal),
    enabled: open && Boolean(scope && dimensionTableId),
    staleTime: 30_000,
  });
  const ready = templatesQuery.isSuccess && tableQuery.isSuccess;
  return (
    <Modal
      open={open}
      onClose={() => {
        if (!open) return;
        onClose();
      }}
      title={mode === "edit" ? "修改规则" : createInMonitor ? "新建规则并关联当前监控" : "新建规则"}
      width={1040}
    >
      {templatesQuery.isError || tableQuery.isError ? (
        <div className="p-4">
          <Alert>
            {templatesQuery.error instanceof Error
              ? templatesQuery.error.message
              : tableQuery.error instanceof Error
                ? tableQuery.error.message
                : "规则配置加载失败"}
          </Alert>
        </div>
      ) : !ready ? (
        <div className="space-y-3 p-4">
          <Skeleton className="h-10 rounded-md" />
          <Skeleton className="h-48 rounded-md" />
        </div>
      ) : (
        <div className="flex max-h-[70vh] min-h-[420px] min-w-0 flex-col">
          <RuleEditorForm
            mode={mode}
            createInMonitor={createInMonitor}
            dimensionTableId={dimensionTableId}
            rule={rule}
            templates={templatesQuery.data ?? []}
            table={tableQuery.data}
            onClose={onClose}
            onSaved={onSaved}
          />
        </div>
      )}
    </Modal>
  );
}
