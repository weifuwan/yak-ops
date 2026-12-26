import { Button, Input, Switch, Textarea } from "@yak-ops/yak-ui";
import { useState, type ReactNode } from "react";
import { useSearchParams } from "react-router-dom";
import type {
  DataQualityRuleBatchGeneratePayload,
  DataQualityRuleTemplate,
} from "@/service/data-quality";
import { QualitySelect } from "../../components/quality-list-search";
import { QUALITY_DIMENSION_OPTIONS, RULE_SCOPE_LABELS, SEVERITY_OPTIONS } from "../../presentation";
import {
  buildTemplateParams,
  defaultsForTemplate,
  paramsTextFromRule,
  TemplateParamsEditor,
  ThresholdEditor,
  validateThresholdValues,
} from "../rule-template-fields";

export type Settings = Omit<
  DataQualityRuleBatchGeneratePayload,
  "dimensionTableIds" | "fieldNames" | "monitorIds"
>;

function Setting({
  label,
  required,
  children,
}: {
  label: string;
  required?: boolean;
  children: ReactNode;
}) {
  return (
    <div className="grid min-h-7 grid-cols-[100px_minmax(0,1fr)] items-start @min-[880px]:grid-cols-[180px_minmax(0,1fr)]">
      <div className="pt-1.5">
        {required && <span className="mr-1 text-[var(--yak-components-danger-text)]">*</span>}
        {label}
      </div>
      <div className="min-w-0">{children}</div>
    </div>
  );
}

function Section({
  title,
  description,
  children,
}: {
  title: string;
  description: string;
  children: ReactNode;
}) {
  return (
    <section className="relative space-y-2 pl-4 pb-6 before:absolute before:top-1.5 before:-left-[5px] before:size-[9px] before:rounded-full before:border before:border-[var(--yak-components-control-border)] before:bg-[var(--yak-components-panel-bg)]">
      <h2 className="text-base font-semibold">{title}</h2>
      <p className="leading-5 text-[var(--yak-components-muted-text)]">{description}</p>
      {children}
    </section>
  );
}

export function RuleSettings({
  template,
  templates,
  initial,
  onNext,
  onCancel,
}: {
  template: DataQualityRuleTemplate;
  templates: DataQualityRuleTemplate[];
  initial?: Settings;
  onNext: (settings: Settings) => void;
  onCancel: () => void;
}) {
  const [search, setSearch] = useSearchParams();
  const [suffix, setSuffix] = useState(initial?.nameSuffix ?? "");
  const [description, setDescription] = useState(initial?.description ?? "");
  const [dimension, setDimension] = useState(
    initial?.qualityDimension ?? template.qualityDimension,
  );
  const [severity, setSeverity] = useState(initial?.severity ?? "WEAK");
  const [enabled, setEnabled] = useState(initial?.enabled ?? true);
  const [thresholds, setThresholds] = useState(
    () => initial?.thresholds ?? defaultsForTemplate(template),
  );
  const [params, setParams] = useState(() => paramsTextFromRule(template, initial?.params));
  const [error, setError] = useState<string>();
  function next() {
    const problem = validateThresholdValues(thresholds);
    if (problem) {
      setError(problem);
      return;
    }
    try {
      onNext({
        templateCode: template.code,
        nameSuffix: suffix.trim(),
        description: description.trim() || null,
        qualityDimension: dimension,
        severity,
        enabled,
        thresholds: thresholds.map(({ level, operator, value }) => ({
          level,
          operator,
          value: value.trim(),
        })),
        params: buildTemplateParams(template, params),
      });
    } catch (e) {
      setError(e instanceof Error ? e.message : "请检查模板参数");
    }
  }
  return (
    <>
      <div className="min-h-0 flex-1 overflow-auto px-[4.1667%] py-6">
        <div className="border-l border-dashed border-[var(--yak-components-control-border)]">
          <Section
            title="1.1 基本属性"
            description="所选表将共用以下设置。系统根据表名和模板自动生成规则名称，可填写后缀。"
          >
            <Setting required label="数据源类型">
              <Input
                size="small"
                variant="outlined"
                aria-label="数据源类型"
                value="Doris"
                readOnly
              />
            </Setting>
            <Setting required label="规则来源">
              <Input
                size="small"
                variant="outlined"
                aria-label="规则来源"
                value="内置模板"
                readOnly
              />
            </Setting>
            <Setting required label="规则模板">
              <QualitySelect
                label="规则模板"
                className="w-full"
                options={templates.map(
                  (t) => [t.code, `${t.name}（${RULE_SCOPE_LABELS[t.ruleScope]}）`] as const,
                )}
                value={template.code}
                onChange={(code) => {
                  const next = new URLSearchParams(search);
                  next.set("templateCode", code);
                  setSearch(next, { replace: true });
                }}
              />
            </Setting>
            <Setting label="规则名称">
              <div className="flex min-w-0 items-stretch max-md:flex-col">
                <span className="flex max-w-full items-center break-all rounded-l border border-[var(--yak-components-control-border)] bg-[var(--yak-color-surface)] px-2 py-1 md:max-w-[60%] md:border-r-0">
                  {template.ruleScope === "COLUMN" ? "{表名}_{字段名}_" : "{表名}_"}
                  {template.name}
                </span>
                <div className="min-w-0 flex-1">
                  <Input
                    aria-label="名称后缀"
                    size="small"
                    variant="outlined"
                    className="md:rounded-l-none"
                    value={suffix}
                    maxLength={100}
                    placeholder="可选，例如 _每日巡检"
                    onChange={(e) => setSuffix(e.target.value)}
                  />
                </div>
              </div>
            </Setting>
            <Setting label="描述">
              <Textarea
                size="small"
                aria-label="描述"
                variant="outlined"
                rows={3}
                maxLength={500}
                value={description}
                placeholder={template.description}
                onValueChange={(v) => setDescription(String(v))}
              />
            </Setting>
            <TemplateParamsEditor template={template} paramsText={params} onChange={setParams} />
          </Section>
          <Section title="1.2 高级属性" description="设置质量维度、重要程度和监控阈值。">
            <Setting required label="质量维度">
              <QualitySelect
                label="质量维度"
                className="max-w-[600px]"
                options={QUALITY_DIMENSION_OPTIONS}
                value={dimension}
                onChange={(value) => {
                  const option = QUALITY_DIMENSION_OPTIONS.find(([key]) => key === value);
                  if (option) setDimension(option[0]);
                }}
              />
            </Setting>
            <Setting required label="重要程度">
              <div className="flex h-7 items-center gap-6">
                {SEVERITY_OPTIONS.map(([value, label]) => (
                  <label key={value} className="inline-flex cursor-pointer items-center gap-2">
                    <input
                      type="radio"
                      name="severity"
                      className="accent-[var(--yak-color-primary)]"
                      checked={severity === value}
                      onChange={() => setSeverity(value)}
                    />
                    {label}
                  </label>
                ))}
              </div>
            </Setting>
            <Setting required label="比较方式">
              <p className="py-1.5">固定值</p>
            </Setting>
            <Setting required label="监控阈值">
              <ThresholdEditor inline thresholds={thresholds} onChange={setThresholds} />
            </Setting>
            <Setting label="启用状态">
              <div className="pt-1">
                <Switch
                  aria-label="启用状态"
                  size="small"
                  checked={enabled}
                  onCheckedChange={(value) => setEnabled(value === true)}
                />
              </div>
            </Setting>
          </Section>
        </div>
      </div>
      <footer className="flex shrink-0 flex-wrap items-center gap-3 border-t border-[var(--yak-components-panel-border)] px-6 py-3.5">
        <Button size="sm" variant="primary" onClick={next}>
          下一步
        </Button>
        <Button size="sm" variant="secondary" onClick={onCancel}>
          取消
        </Button>
        {error && (
          <span role="alert" className="text-[var(--yak-components-danger-text)]">
            {error}
          </span>
        )}
      </footer>
    </>
  );
}
