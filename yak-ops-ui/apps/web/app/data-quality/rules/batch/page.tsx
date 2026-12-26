import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  Checkbox,
  Field,
  FieldLabel,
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
  Table,
  Textarea,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { ArrowLeft, ArrowRight } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";

import {
  batchGenerateQualityRules,
  listAllQualityRules,
  listAllQualityTables,
  listQualityRuleTemplates,
  type DataQualityQualityDimension,
  type DataQualityRuleThreshold,
  type DataQualityRuleTemplate,
  type DataQualitySeverity,
  type DataQualityTable,
} from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { ThresholdSummary } from "../../components/threshold-summary";
import {
  QUALITY_DIMENSION_LABELS,
  QUALITY_DIMENSION_OPTIONS,
  SEVERITY_LABELS,
  SEVERITY_OPTIONS,
} from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";
import {
  buildTemplateParams,
  defaultsForTemplate,
  paramsTextFromRule,
  TemplateParamsEditor,
  ThresholdEditor,
  validateThresholdValues,
} from "../rule-template-fields";

type BatchStep = 1 | 2 | 3;
type TableFilter = "ALL" | "UNCONFIGURED_TEMPLATE" | "UNENABLED_RULE";

const MAX_SELECTED_TABLES = 200;

function tableDisplayName(table: DataQualityTable) {
  return table.dimensionTableName || table.targetTable || table.dimensionTableId;
}

function batchRuleName(table: DataQualityTable, template: DataQualityRuleTemplate, suffix: string) {
  return `${tableDisplayName(table)}_${template.name}${suffix.trim()}`;
}

export function DataQualityRuleBatchPage() {
  const scope = useQualityScope();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [search] = useSearchParams();
  const [step, setStep] = useState<BatchStep>(1);
  const [templateCode, setTemplateCode] = useState(search.get("templateCode")?.trim() ?? "");
  const [initializedTemplate, setInitializedTemplate] = useState("");
  const [qualityDimension, setQualityDimension] =
    useState<DataQualityQualityDimension>("COMPLETENESS");
  const [severity, setSeverity] = useState<DataQualitySeverity>("WEAK");
  const [thresholds, setThresholds] = useState<DataQualityRuleThreshold[]>([]);
  const [paramsText, setParamsText] = useState<Record<string, string>>({});
  const [nameSuffix, setNameSuffix] = useState("");
  const [description, setDescription] = useState("");
  const [enabled, setEnabled] = useState(true);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [tableKeyword, setTableKeyword] = useState("");
  const [datasourceFilter, setDatasourceFilter] = useState("ALL");
  const [tableFilter, setTableFilter] = useState<TableFilter>("ALL");
  const [error, setError] = useState<string>();
  const [submitting, setSubmitting] = useState(false);

  const templatesQuery = useQuery({
    queryKey: qualityKeys.ruleTemplates(scope),
    queryFn: ({ signal }) => listQualityRuleTemplates(signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });
  const tableTemplates = useMemo(
    () => (templatesQuery.data ?? []).filter((template) => template.ruleScope === "TABLE"),
    [templatesQuery.data],
  );
  const template = tableTemplates.find((item) => item.code === templateCode);

  useEffect(() => {
    if (!templatesQuery.isSuccess || tableTemplates.length === 0) return;
    const nextTemplate =
      tableTemplates.find((item) => item.code === templateCode) ?? tableTemplates[0];
    if (!nextTemplate) return;
    if (nextTemplate.code !== templateCode) {
      setTemplateCode(nextTemplate.code);
    }
    if (initializedTemplate !== nextTemplate.code) {
      setInitializedTemplate(nextTemplate.code);
      setQualityDimension(nextTemplate.qualityDimension);
      setThresholds(defaultsForTemplate(nextTemplate));
      setParamsText(paramsTextFromRule(nextTemplate, undefined));
    }
  }, [initializedTemplate, tableTemplates, templateCode, templatesQuery.isSuccess]);

  const tablesQuery = useQuery({
    queryKey: ["data-quality", scope, "batch-tables"],
    queryFn: ({ signal }) => listAllQualityTables({}, signal),
    enabled: Boolean(scope),
    staleTime: 30_000,
  });
  const tables = useMemo(() => tablesQuery.data ?? [], [tablesQuery.data]);
  const tablesById = useMemo(() => {
    const map = new Map<string, DataQualityTable>();
    for (const table of tables) {
      map.set(table.dimensionTableId, table);
    }
    return map;
  }, [tables]);

  const configuredRulesQuery = useQuery({
    queryKey: ["data-quality", scope, "batch-template-rules", templateCode],
    queryFn: ({ signal }) => listAllQualityRules({ templateCode }, signal),
    enabled: Boolean(scope && templateCode),
    staleTime: 30_000,
  });
  const configuredTableIds = useMemo(() => {
    const ids = new Set<string>();
    for (const rule of configuredRulesQuery.data ?? []) {
      if (!rule.fieldName) ids.add(rule.dimensionTableId);
    }
    return ids;
  }, [configuredRulesQuery.data]);

  const datasourceOptions = useMemo(() => {
    const options = new Map<string, string>();
    for (const table of tables) {
      const key = String(table.datasourceId);
      if (!options.has(key)) {
        options.set(key, table.datasourceName || `数据源 #${table.datasourceId}`);
      }
    }
    return Array.from(options.entries());
  }, [tables]);

  const filteredTables = useMemo(() => {
    const keyword = tableKeyword.trim().toLowerCase();
    return tables.filter((table) => {
      if (
        keyword &&
        !`${table.dimensionTableName ?? ""} ${table.tableCnName ?? ""} ${table.targetTable} ${table.dimensionTableId}`
          .toLowerCase()
          .includes(keyword)
      ) {
        return false;
      }
      if (datasourceFilter !== "ALL" && String(table.datasourceId) !== datasourceFilter) {
        return false;
      }
      if (
        tableFilter === "UNCONFIGURED_TEMPLATE" &&
        configuredTableIds.has(table.dimensionTableId)
      ) {
        return false;
      }
      if (tableFilter === "UNENABLED_RULE" && (table.enabledRuleCount ?? 0) > 0) {
        return false;
      }
      return true;
    });
  }, [configuredTableIds, datasourceFilter, tableFilter, tableKeyword, tables]);

  const selectedSet = useMemo(() => new Set(selectedIds), [selectedIds]);
  const selectedTables = useMemo(
    () =>
      selectedIds
        .map((id) => tablesById.get(id))
        .filter((table): table is DataQualityTable => Boolean(table)),
    [selectedIds, tablesById],
  );
  const selectedConfiguredCount = selectedTables.filter((table) =>
    configuredTableIds.has(table.dimensionTableId),
  ).length;

  const selectTemplate = (code: string) => {
    const next = tableTemplates.find((item) => item.code === code);
    if (!next) return;
    setTemplateCode(next.code);
    setInitializedTemplate(next.code);
    setQualityDimension(next.qualityDimension);
    setThresholds(defaultsForTemplate(next));
    setParamsText(paramsTextFromRule(next, undefined));
    setError(undefined);
  };

  const validateTemplateSettings = () => {
    if (!template) {
      setError("请选择表级规则模板");
      return false;
    }
    try {
      buildTemplateParams(template, paramsText);
    } catch (paramsError) {
      setError(paramsError instanceof Error ? paramsError.message : "模板参数配置不正确");
      return false;
    }
    const thresholdError = validateThresholdValues(thresholds);
    if (thresholdError) {
      setError(thresholdError);
      return false;
    }
    return true;
  };

  const toggleTable = (dimensionTableId: string, checked: boolean) => {
    setError(undefined);
    if (checked) {
      if (selectedSet.has(dimensionTableId)) return;
      if (selectedIds.length >= MAX_SELECTED_TABLES) {
        setError(`单次最多选择 ${MAX_SELECTED_TABLES} 个模型`);
        return;
      }
      setSelectedIds((current) => [...current, dimensionTableId]);
    } else {
      setSelectedIds((current) => current.filter((id) => id !== dimensionTableId));
    }
  };

  const selectFilteredTables = () => {
    setError(undefined);
    const additions = filteredTables
      .map((table) => table.dimensionTableId)
      .filter((id) => !selectedSet.has(id));
    if (selectedIds.length + additions.length > MAX_SELECTED_TABLES) {
      setError(`单次最多选择 ${MAX_SELECTED_TABLES} 个模型`);
      return;
    }
    setSelectedIds((current) => [...current, ...additions]);
  };

  const submit = async () => {
    if (!template) {
      setError("请选择表级规则模板");
      setStep(1);
      return;
    }
    if (!validateTemplateSettings()) {
      setStep(1);
      return;
    }
    if (selectedIds.length === 0) {
      setError("请至少选择一个模型");
      setStep(2);
      return;
    }
    let params: Record<string, unknown>;
    try {
      params = buildTemplateParams(template, paramsText);
    } catch (paramsError) {
      setError(paramsError instanceof Error ? paramsError.message : "模板参数配置不正确");
      setStep(1);
      return;
    }
    setSubmitting(true);
    setError(undefined);
    try {
      const result = await batchGenerateQualityRules({
        templateCode: template.code,
        nameSuffix: nameSuffix.trim() || undefined,
        description: description.trim() || null,
        qualityDimension,
        severity,
        thresholds: thresholds.map((threshold) => ({
          level: threshold.level,
          operator: threshold.operator,
          value: threshold.value.trim(),
        })),
        params,
        enabled,
        dimensionTableIds: selectedIds,
      });
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
      const summary =
        result.skippedCount > 0
          ? `已创建 ${result.createdCount} 条，跳过 ${result.skippedCount} 条已存在规则`
          : `已创建 ${result.createdCount} 条规则`;
      toast.success("批量生成完成", { description: summary });
      const nextSearch = new URLSearchParams();
      nextSearch.set("template", template.code);
      if (selectedTables.length === 1) {
        nextSearch.set("tableKeyword", tableDisplayName(selectedTables[0]));
      }
      navigate(`/data-quality/rules?${nextSearch.toString()}`);
    } catch (submitError) {
      setError(submitError instanceof Error ? submitError.message : "批量生成规则失败");
    } finally {
      setSubmitting(false);
    }
  };

  const tableColumns: TableColumns<DataQualityTable> = [
    {
      key: "select",
      title: "",
      width: 48,
      render: (_value, record) => (
        <Checkbox
          checked={selectedSet.has(record.dimensionTableId)}
          onCheckedChange={(checked) => toggleTable(record.dimensionTableId, checked === true)}
        />
      ),
    },
    {
      key: "model",
      title: "模型",
      minWidth: 240,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-[13px] font-medium">{tableDisplayName(record)}</div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.tableCnName || record.dimensionTableId}
          </div>
        </div>
      ),
    },
    {
      key: "datasource",
      title: "数据源 / 目标表",
      minWidth: 210,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-xs">
            {record.datasourceName || `#${record.datasourceId}`}
          </div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.databaseName}.{record.targetTable}
          </div>
        </div>
      ),
    },
    {
      key: "rules",
      title: "启用 / 总规则",
      width: 120,
      render: (_value, record) => `${record.enabledRuleCount ?? 0} / ${record.ruleCount ?? 0}`,
    },
    {
      key: "templateStatus",
      title: "此模板状态",
      width: 140,
      render: (_value, record) =>
        configuredTableIds.has(record.dimensionTableId) ? (
          <Badge tone="warning">已配置，将跳过</Badge>
        ) : (
          <Badge tone="success">未配置</Badge>
        ),
    },
  ];

  const previewColumns: TableColumns<DataQualityTable> = [
    {
      key: "model",
      title: "模型",
      minWidth: 200,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-[13px] font-medium">{tableDisplayName(record)}</div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.dimensionTableId}
          </div>
        </div>
      ),
    },
    {
      key: "datasource",
      title: "数据源",
      minWidth: 160,
      render: (_value, record) =>
        `${record.datasourceName || `#${record.datasourceId}`} / ${record.databaseName}.${record.targetTable}`,
    },
    {
      key: "ruleName",
      title: "生成规则名称",
      minWidth: 260,
      render: (_value, record) => (template ? batchRuleName(record, template, nameSuffix) : "—"),
    },
    {
      key: "result",
      title: "预计结果",
      width: 140,
      render: (_value, record) =>
        configuredTableIds.has(record.dimensionTableId) ? (
          <Badge tone="warning">已存在，跳过</Badge>
        ) : (
          <Badge tone="success">将创建</Badge>
        ),
    },
  ];

  const ready = templatesQuery.isSuccess && tablesQuery.isSuccess;
  return (
    <QualityPageShell
      title="按模板批量配置规则"
      description="基于表级模板为多个已发布模型批量生成质量规则"
      extra={
        <Link
          to="/data-quality/templates"
          className="inline-flex h-7 items-center gap-1 rounded border border-[var(--yak-components-control-border)] px-3 text-xs hover:bg-[var(--yak-color-hover)]"
        >
          <ArrowLeft size={13} />
          返回模板库
        </Link>
      }
    >
      <div className="mb-4 flex shrink-0 items-center gap-2 text-xs">
        {(
          [
            [1, "规则设定"],
            [2, "选择模型"],
            [3, "生成确认"],
          ] as Array<[BatchStep, string]>
        ).map(([value, label]) => (
          <div key={value} className="flex items-center gap-2">
            <span
              className={`inline-flex size-5 items-center justify-center rounded-full ${
                step === value
                  ? "bg-[var(--yak-color-primary)] text-white"
                  : step > value
                    ? "bg-[var(--yak-color-success)] text-white"
                    : "bg-[var(--yak-components-panel-border)] text-[var(--yak-components-muted-text)]"
              }`}
            >
              {value}
            </span>
            <span
              className={
                step === value
                  ? "font-medium text-[var(--yak-components-panel-text)]"
                  : "text-[var(--yak-components-muted-text)]"
              }
            >
              {label}
            </span>
            {value < 3 ? <span className="text-[var(--yak-components-muted-text)]">/</span> : null}
          </div>
        ))}
      </div>

      {templatesQuery.isError || tablesQuery.isError ? (
        <QualityLoadError
          message={
            templatesQuery.error instanceof Error
              ? templatesQuery.error.message
              : tablesQuery.error instanceof Error
                ? tablesQuery.error.message
                : "配置数据加载失败"
          }
          onRetry={() => {
            void templatesQuery.refetch();
            void tablesQuery.refetch();
          }}
        />
      ) : !ready ? (
        <div className="text-xs text-[var(--yak-components-muted-text)]">正在加载模板与模型...</div>
      ) : tableTemplates.length === 0 ? (
        <Alert>当前没有可批量配置的表级规则模板。</Alert>
      ) : (
        <div className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto">
          {error ? <Alert>{error}</Alert> : null}

          {step === 1 && template ? (
            <SectionCard title="步骤 1：规则设定">
              <div className="space-y-3">
                <div className="grid gap-3 xl:grid-cols-2">
                  <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
                    <FieldLabel required>规则模板</FieldLabel>
                    <Select<string>
                      size="small"
                      items={Object.fromEntries(
                        tableTemplates.map((item) => [
                          item.code,
                          `${item.name}（${item.category}）`,
                        ]),
                      )}
                      value={template.code}
                      onValueChange={(value) => {
                        if (value) selectTemplate(value);
                      }}
                    >
                      <SelectTrigger variant="outlined">
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        {tableTemplates.map((item) => (
                          <SelectItem key={item.code} value={item.code}>
                            <SelectItemText>
                              {item.name}（{item.category}）
                            </SelectItemText>
                            <SelectItemIndicator />
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </Field>
                  <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
                    <FieldLabel>模板范围</FieldLabel>
                    <div className="text-xs">表级</div>
                  </Field>
                  <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
                    <FieldLabel>名称后缀</FieldLabel>
                    <Input
                      size="small"
                      variant="outlined"
                      value={nameSuffix}
                      maxLength={100}
                      placeholder="可选，例如 _每日巡检"
                      onChange={(event) => setNameSuffix(event.target.value)}
                    />
                  </Field>
                  <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
                    <FieldLabel>质量维度</FieldLabel>
                    <Select<DataQualityQualityDimension>
                      size="small"
                      items={Object.fromEntries(QUALITY_DIMENSION_OPTIONS)}
                      value={qualityDimension}
                      onValueChange={(value) => {
                        if (value) setQualityDimension(value);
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
                    <FieldLabel>重要程度</FieldLabel>
                    <Select<DataQualitySeverity>
                      size="small"
                      items={Object.fromEntries(SEVERITY_OPTIONS)}
                      value={severity}
                      onValueChange={(value) => {
                        if (value) setSeverity(value);
                      }}
                    >
                      <SelectTrigger variant="outlined">
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        {SEVERITY_OPTIONS.map(([value, label]) => (
                          <SelectItem key={value} value={value}>
                            <SelectItemText>{label}</SelectItemText>
                            <SelectItemIndicator />
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </Field>
                  <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-center !gap-3">
                    <FieldLabel>默认启用</FieldLabel>
                    <div>
                      <Switch
                        size="small"
                        checked={enabled}
                        onCheckedChange={(checked) => setEnabled(checked === true)}
                      />
                    </div>
                  </Field>
                </div>
                <div className="rounded-md border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] px-3 py-2 text-xs">
                  <span className="text-[var(--yak-components-muted-text)]">
                    规则名称将自动生成为：
                  </span>
                  <span className="ml-1 font-medium">
                    {"{模型表名}"}_{template.name}
                    {nameSuffix.trim()}
                  </span>
                </div>
                <div className="text-xs text-[var(--yak-components-muted-text)]">
                  模板说明：{template.description}
                </div>
                <TemplateParamsEditor
                  template={template}
                  paramsText={paramsText}
                  onChange={setParamsText}
                />
                <ThresholdEditor thresholds={thresholds} onChange={setThresholds} />
                <Field className="grid grid-cols-[100px_minmax(0,1fr)] items-start !gap-3">
                  <FieldLabel className="pt-1.5">描述</FieldLabel>
                  <Textarea
                    size="small"
                    variant="outlined"
                    rows={2}
                    value={description}
                    maxLength={500}
                    placeholder={template.description}
                    onValueChange={(value) => setDescription(String(value))}
                  />
                </Field>
                <div className="flex justify-end gap-2 border-t border-[var(--yak-components-panel-border)] pt-3">
                  <Link
                    to="/data-quality/templates"
                    className="inline-flex h-7 items-center rounded border border-[var(--yak-components-control-border)] px-3 text-xs hover:bg-[var(--yak-color-hover)]"
                  >
                    取消
                  </Link>
                  <Button
                    size="sm"
                    variant="primary"
                    onClick={() => {
                      if (validateTemplateSettings()) {
                        setError(undefined);
                        setStep(2);
                      }
                    }}
                  >
                    下一步
                    <ArrowRight size={13} />
                  </Button>
                </div>
              </div>
            </SectionCard>
          ) : null}

          {step === 2 ? (
            <SectionCard title="步骤 2：选择模型">
              <div className="space-y-3">
                <div className="flex flex-wrap items-center gap-2">
                  <div className="w-[200px]">
                    <Input
                      size="small"
                      variant="outlined"
                      value={tableKeyword}
                      placeholder="搜索模型名称/表名"
                      onChange={(event) => setTableKeyword(event.target.value)}
                    />
                  </div>
                  <div className="w-[180px]">
                    <Select<string>
                      size="small"
                      items={{ ALL: "全部数据源", ...Object.fromEntries(datasourceOptions) }}
                      value={datasourceFilter}
                      onValueChange={(value) => {
                        if (value) setDatasourceFilter(value);
                      }}
                    >
                      <SelectTrigger variant="outlined">
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        <SelectItem value="ALL">
                          <SelectItemText>全部数据源</SelectItemText>
                          <SelectItemIndicator />
                        </SelectItem>
                        {datasourceOptions.map(([value, label]) => (
                          <SelectItem key={value} value={value}>
                            <SelectItemText>{label}</SelectItemText>
                            <SelectItemIndicator />
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </div>
                  <div className="w-[170px]">
                    <Select<TableFilter>
                      size="small"
                      items={{
                        ALL: "全部模型",
                        UNCONFIGURED_TEMPLATE: "未配置此模板",
                        UNENABLED_RULE: "未启用规则",
                      }}
                      value={tableFilter}
                      onValueChange={(value) => {
                        if (value) setTableFilter(value);
                      }}
                    >
                      <SelectTrigger variant="outlined">
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        {(
                          [
                            ["ALL", "全部模型"],
                            ["UNCONFIGURED_TEMPLATE", "未配置此模板"],
                            ["UNENABLED_RULE", "未启用规则"],
                          ] as Array<[TableFilter, string]>
                        ).map(([value, label]) => (
                          <SelectItem key={value} value={value}>
                            <SelectItemText>{label}</SelectItemText>
                            <SelectItemIndicator />
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </div>
                  <Button size="sm" variant="secondary" onClick={selectFilteredTables}>
                    全选当前结果
                  </Button>
                  <Button
                    size="sm"
                    variant="ghost"
                    isDisabled={selectedIds.length === 0}
                    onClick={() => setSelectedIds([])}
                  >
                    清空已选
                  </Button>
                  <span className="text-xs text-[var(--yak-components-muted-text)]">
                    已选择 {selectedIds.length} / {MAX_SELECTED_TABLES} 个模型
                    {configuredRulesQuery.isFetching ? " · 正在加载模板配置状态" : ""}
                  </span>
                </div>
                {configuredRulesQuery.isError ? (
                  <Alert>模板已配置状态加载失败，生成时仍会由服务端跳过已存在规则。</Alert>
                ) : null}
                <div className="max-h-[520px] overflow-auto">
                  <Table<DataQualityTable>
                    columns={tableColumns}
                    dataSource={filteredTables}
                    rowKey="dimensionTableId"
                    size="small"
                    pagination={false}
                    emptyText="没有符合条件的已发布模型"
                  />
                </div>
                <div className="flex justify-between gap-2 border-t border-[var(--yak-components-panel-border)] pt-3">
                  <Button size="sm" variant="secondary" onClick={() => setStep(1)}>
                    <ArrowLeft size={13} />
                    上一步
                  </Button>
                  <Button
                    size="sm"
                    variant="primary"
                    isDisabled={selectedIds.length === 0}
                    onClick={() => {
                      setError(undefined);
                      setStep(3);
                    }}
                  >
                    下一步
                    <ArrowRight size={13} />
                  </Button>
                </div>
              </div>
            </SectionCard>
          ) : null}

          {step === 3 && template ? (
            <SectionCard title="步骤 3：生成确认">
              <div className="space-y-3">
                <div className="grid gap-2 rounded-md border border-[var(--yak-components-panel-border)] p-3 text-xs md:grid-cols-2 xl:grid-cols-4">
                  <div>
                    <span className="text-[var(--yak-components-muted-text)]">规则模板：</span>
                    <span className="font-medium">{template.name}</span>
                  </div>
                  <div>
                    <span className="text-[var(--yak-components-muted-text)]">重要程度：</span>
                    <span className="font-medium">{SEVERITY_LABELS[severity]}</span>
                  </div>
                  <div>
                    <span className="text-[var(--yak-components-muted-text)]">质量维度：</span>
                    <span className="font-medium">
                      {QUALITY_DIMENSION_LABELS[qualityDimension]}
                    </span>
                  </div>
                  <div>
                    <span className="text-[var(--yak-components-muted-text)]">默认启用：</span>
                    <span className="font-medium">{enabled ? "是" : "否"}</span>
                  </div>
                  <div className="md:col-span-2 xl:col-span-4">
                    <span className="text-[var(--yak-components-muted-text)]">监控阈值：</span>
                    <ThresholdSummary templateName={template.name} thresholds={thresholds} />
                  </div>
                  {description.trim() ? (
                    <div className="md:col-span-2 xl:col-span-4">
                      <span className="text-[var(--yak-components-muted-text)]">描述：</span>
                      <span>{description.trim()}</span>
                    </div>
                  ) : null}
                </div>
                <Alert>
                  将处理 {selectedTables.length} 个模型，其中 {selectedConfiguredCount}{" "}
                  个模型已存在同模板规则将跳过；已存在规则不会被覆盖。任一模型校验失败时整批不创建。
                </Alert>
                <div className="max-h-[420px] overflow-auto">
                  <Table<DataQualityTable>
                    columns={previewColumns}
                    dataSource={selectedTables}
                    rowKey="dimensionTableId"
                    size="small"
                    pagination={false}
                    emptyText="未选择模型"
                  />
                </div>
                <div className="flex justify-between gap-2 border-t border-[var(--yak-components-panel-border)] pt-3">
                  <Button size="sm" variant="secondary" onClick={() => setStep(2)}>
                    <ArrowLeft size={13} />
                    上一步
                  </Button>
                  <Button
                    size="sm"
                    variant="primary"
                    isPending={submitting}
                    isDisabled={submitting || selectedIds.length === 0}
                    onClick={() => void submit()}
                  >
                    生成 {selectedIds.length} 条规则
                  </Button>
                </div>
              </div>
            </SectionCard>
          ) : null}
        </div>
      )}
    </QualityPageShell>
  );
}
