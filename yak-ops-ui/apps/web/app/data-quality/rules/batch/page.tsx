import { useQuery } from "@tanstack/react-query";
import { PageHeader, Table, type TableColumns } from "@yak-ops/yak-ui";
import { ChevronRight } from "lucide-react";
import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import DatabaseIcons from "@/app/datasource/icons/DatabaseIcons";
import { listQualityRuleTemplates, type DataQualityRuleTemplate } from "@/service/data-quality";
import { QualityFilter, QualitySearch, ResetFilters } from "../../components/quality-list-search";
import { QualityLoadError } from "../../components/quality-page-state";
import {
  QUALITY_DIMENSION_LABELS,
  QUALITY_DIMENSION_OPTIONS,
  RULE_SCOPE_LABELS,
  RULE_SCOPE_OPTIONS,
} from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { RuleSettings, type Settings } from "./rule-settings";
import { GenerateRules, type Target } from "./generate-rules";
import { Verification, type Generation } from "./verification";

const steps = ["规则设定", "生成规则", "规则验证"];
const link = "text-[var(--yak-color-primary)] hover:underline";

function TemplateCatalog({
  templates,
  loading,
}: {
  templates: DataQualityRuleTemplate[];
  loading: boolean;
}) {
  const [search] = useSearchParams();
  const keyword = search.get("keyword")?.trim().toLowerCase();
  const scope = search.get("scope");
  const dimension = search.get("dimension");
  const rows = templates.filter(
    (item) =>
      (!keyword ||
        [item.name, item.description, item.category, item.code]
          .join(" ")
          .toLowerCase()
          .includes(keyword)) &&
      (!scope || item.ruleScope === scope) &&
      (!dimension || item.qualityDimension === dimension),
  );
  const columns: TableColumns<DataQualityRuleTemplate> = [
    { key: "name", title: "模板名称", dataIndex: "name", width: "22%", minWidth: 190 },
    {
      key: "dimension",
      title: "维度",
      width: "10%",
      minWidth: 84,
      render: (_, item) =>
        item.qualityDimensionLabel || QUALITY_DIMENSION_LABELS[item.qualityDimension],
    },
    {
      key: "scope",
      title: "关联范围",
      width: 110,
      render: (_, item) => RULE_SCOPE_LABELS[item.ruleScope],
    },
    {
      key: "engine",
      title: "适用的数据源",
      width: 160,
      render: () => (
        <span className="inline-flex items-center gap-1.5">
          <DatabaseIcons dbType="DORIS" width="15px" height="15px" />
          Doris
        </span>
      ),
    },
    {
      key: "description",
      title: "模板描述",
      minWidth: 285,
      render: (_, item) => <p className="whitespace-normal py-1 leading-5">{item.description}</p>,
    },
    {
      key: "action",
      title: "操作",
      fixed: "right",
      width: 130,
      render: (_, item) => {
        const next = new URLSearchParams(search);
        next.set("templateCode", item.code);
        return (
          <Link className={link} to={`?${next}`} aria-label={`配置监控规则 · ${item.name}`}>
            配置监控规则
          </Link>
        );
      },
    },
  ];
  return (
    <>
      <div className="px-6 pt-3 text-xs text-[var(--yak-components-muted-text)]">
        数据质量 <span className="mx-1">/</span> 规则配置 <span className="mx-1">/</span> 按模板配置
      </div>
      <PageHeader
        title={<span className="text-2xl">按模板配置</span>}
        bordered
        className="shrink-0 px-6 py-3"
      />
      <div className="flex flex-wrap items-center gap-2 px-6 pt-4 pb-2">
        <QualitySearch name="keyword" placeholder="请输入关键字搜索模板" className="w-[300px]" />
        <QualityFilter
          name="scope"
          label="关联范围"
          options={RULE_SCOPE_OPTIONS}
          className="w-52 max-w-full"
        />
        <QualityFilter
          name="dimension"
          label="质量维度"
          options={QUALITY_DIMENSION_OPTIONS}
          className="w-52 max-w-full"
        />
        <div className="ml-auto">
          <ResetFilters />
        </div>
      </div>
      <div className="min-h-0 flex-1 overflow-auto px-6 pb-4">
        <Table
          sticky
          columns={columns}
          dataSource={rows}
          rowKey="code"
          size="small"
          pagination={false}
          loading={loading}
          emptyText={templates.length ? "没有符合筛选条件的模板" : "暂无规则模板"}
        />
      </div>
    </>
  );
}

function Wizard({
  template,
  templates,
  scope,
}: {
  template: DataQualityRuleTemplate;
  templates: DataQualityRuleTemplate[];
  scope: string;
}) {
  const [search, setSearch] = useSearchParams();
  const [settings, setSettings] = useState<Settings>();
  const [targets, setTargets] = useState<Target[]>([]);
  const [results, setResults] = useState<Generation[]>();
  const [editing, setEditing] = useState(true);
  const [busy, setBusy] = useState(false);
  const step = results ? 3 : editing ? 1 : 2;
  const back = () => {
    const next = new URLSearchParams(search);
    next.delete("templateCode");
    setSearch(next, { replace: true });
  };
  return (
    <>
      <header className="flex h-[52px] shrink-0 items-center gap-2 border-b border-[var(--yak-components-panel-border)] px-6 text-sm">
        <button
          type="button"
          disabled={busy}
          className="cursor-pointer text-[var(--yak-components-muted-text)] hover:text-[var(--yak-color-primary)]"
          onClick={back}
        >
          按模板配置
        </button>
        <ChevronRight size={13} />
        <h1 className="font-semibold">批量新增监控规则</h1>
      </header>
      <ol
        aria-label="批量新增监控规则"
        className="flex h-9 shrink-0 items-center justify-center gap-3 border-b border-[var(--yak-components-panel-border)] bg-[var(--yak-color-surface)] px-2 text-xs"
      >
        {steps.map((name, i) => (
          <li
            key={name}
            aria-current={step === i + 1 ? "step" : undefined}
            className="flex items-center gap-2 whitespace-nowrap font-semibold"
          >
            <span
              className={`grid size-[18px] place-items-center rounded-sm border text-[11px] font-normal ${step === i + 1 ? "border-[var(--yak-color-primary)] bg-[var(--yak-color-primary)] text-white" : "border-[var(--yak-components-control-border)] bg-[var(--yak-components-panel-bg)] text-[var(--yak-components-muted-text)]"}`}
            >
              {i + 1}
            </span>
            {name}
            {i < 2 && (
              <span
                aria-hidden
                className={`ml-2 w-[clamp(12px,9vw,158px)] border-t max-sm:hidden ${i + 1 === step ? "border-[var(--yak-components-muted-text)]" : "border-[var(--yak-components-control-border)]"}`}
              />
            )}
          </li>
        ))}
      </ol>
      {results ? (
        <Verification
          results={results}
          onFinish={back}
          onRetry={() => {
            setTargets(
              results
                .filter((r) => r.error)
                .map(({ table, monitor, field }) => ({ table, monitor, field })),
            );
            setResults(undefined);
          }}
        />
      ) : editing || !settings ? (
        <RuleSettings
          template={template}
          templates={templates}
          initial={settings}
          onCancel={back}
          onNext={(value) => {
            setSettings(value);
            setEditing(false);
          }}
        />
      ) : (
        <GenerateRules
          scope={scope}
          template={template}
          settings={settings}
          targets={targets}
          onChange={setTargets}
          onBack={() => setEditing(true)}
          onCancel={back}
          onBusy={setBusy}
          onDone={setResults}
        />
      )}
    </>
  );
}

export function DataQualityRuleBatchPage() {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const code = search.get("templateCode")?.trim();
  const query = useQuery({
    queryKey: qualityKeys.ruleTemplates(scope),
    queryFn: ({ signal }) => listQualityRuleTemplates(signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });
  const templates = query.data ?? [];
  const template = templates.find((item) => item.code === code);
  return (
    <div className="@container flex h-full min-h-0 flex-col overflow-hidden bg-[var(--yak-components-panel-bg)] text-xs text-[var(--yak-components-panel-text)]">
      {template ? (
        <Wizard
          key={`${scope}:${template.code}`}
          scope={scope}
          template={template}
          templates={templates}
        />
      ) : query.isError ? (
        <QualityLoadError message="规则模板加载失败" onRetry={() => void query.refetch()} />
      ) : code && query.isSuccess ? (
        <QualityLoadError
          message="该模板已不可用"
          actionLabel="返回模板列表"
          onRetry={() => setSearch({}, { replace: true })}
        />
      ) : (
        <TemplateCatalog templates={templates} loading={query.isPending} />
      )}
    </div>
  );
}
