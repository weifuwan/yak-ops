import { useQuery } from "@tanstack/react-query";
import {
  Button,
  Input,
  PageHeader,
  Table,
  Tabs,
  TabsList,
  TabsPanel,
  TabsTab,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { ChevronLeft, ChevronRight, Folder, FolderOpen, RefreshCw, Search } from "lucide-react";
import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { listQualityRuleTemplates, type DataQualityRuleTemplate } from "@/service/data-quality";
import { QualityLoadError } from "../components/quality-page-state";
import { ThresholdSummary } from "../components/threshold-summary";
import {
  QUALITY_DIMENSION_LABELS,
  QUALITY_DIMENSION_OPTIONS,
  RULE_SCOPE_LABELS,
} from "../presentation";
import { qualityKeys, useQualityScope } from "../query-keys";

const columns: TableColumns<DataQualityRuleTemplate> = [
  { key: "name", title: "模板名称", dataIndex: "name", minWidth: 150, ellipsis: true },
  {
    key: "dimension",
    title: "维度",
    width: 76,
    render: (_, row) => row.qualityDimensionLabel ?? QUALITY_DIMENSION_LABELS[row.qualityDimension],
  },
  {
    key: "scope",
    title: "关联范围",
    width: 82,
    render: (_, row) => RULE_SCOPE_LABELS[row.ruleScope],
  },
  {
    key: "ruleCount",
    title: "规则数",
    width: 72,
    render: (_, row) =>
      row.ruleCount > 0 ? (
        <Link
          to={`/data-quality/rules?template=${encodeURIComponent(row.code)}`}
          aria-label={`查看${row.name}的 ${row.ruleCount} 条规则`}
          className="text-[var(--yak-color-primary)] hover:underline"
        >
          {row.ruleCount}
        </Link>
      ) : (
        row.ruleCount
      ),
  },
  {
    key: "description",
    title: "模板描述",
    dataIndex: "description",
    minWidth: 182,
    ellipsis: true,
  },
  {
    key: "thresholds",
    title: "默认阈值",
    width: 146,
    render: (_, row) => <ThresholdSummary thresholds={row.defaultThresholds} />,
  },
  {
    key: "actions",
    title: "操作",
    width: 110,
    fixed: "right",
    render: (_, row) =>
      row.ruleScope === "TABLE" ? (
        <Link
          to={`/data-quality/rules/batch?templateCode=${encodeURIComponent(row.code)}`}
          className="text-[var(--yak-color-primary)] hover:underline"
        >
          批量配置规则
        </Link>
      ) : (
        <span
          className="text-[var(--yak-components-muted-text)]"
          title="字段级模板暂不支持批量配置"
        >
          —
        </span>
      ),
  },
];

const filterClass =
  "flex h-7 w-full cursor-pointer items-center gap-2 px-2 text-left text-xs hover:bg-[var(--yak-components-menu-item-hover)] aria-pressed:bg-[var(--yak-color-primary)]/10 aria-pressed:font-medium aria-pressed:text-[var(--yak-components-tab-text-active)]";
const statClass = "rounded-sm bg-[var(--yak-color-surface)] px-2 py-1";

export function DataQualityTemplatesPage() {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const [collapsed, setCollapsed] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);
  const [folderSearch, setFolderSearch] = useState("");
  const query = useQuery({
    queryKey: qualityKeys.ruleTemplates(scope),
    queryFn: ({ signal }) => listQualityRuleTemplates(signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });

  const templates = query.data ?? [];
  const dimension = QUALITY_DIMENSION_OPTIONS.find(([value]) => value === search.get("dimension"));
  const byDimension = dimension
    ? templates.filter((item) => item.qualityDimension === dimension[0])
    : templates;
  const categories = [...new Set(byDimension.map((item) => item.category))];
  const category = categories.find((value) => value === search.get("category"));
  const folders = categories.filter((value) => value.includes(folderSearch.trim()));
  const keyword = search.get("keyword") ?? "";
  const normalizedKeyword = keyword.trim().toLowerCase();
  const filtered = byDimension.filter(
    (item) =>
      (!category || item.category === category) &&
      item.name.toLowerCase().includes(normalizedKeyword),
  );
  const ruleCount = filtered.reduce((sum, item) => sum + item.ruleCount, 0);

  function selectFilter(key: "dimension" | "category" | "keyword", value: string) {
    const next = new URLSearchParams(search);
    if (key === "dimension") {
      next.delete("category");
      setFolderSearch("");
    }
    if (value) next.set(key, value);
    else next.delete(key);
    setSearch(next, { replace: true });
  }

  return (
    <div className="@container flex h-full min-h-0 flex-col bg-[var(--yak-components-panel-bg)] text-[var(--yak-components-panel-text)]">
      <PageHeader
        title="规则模板库"
        bordered
        className="px-5"
        extra={
          <Button
            size="sm"
            variant="secondary"
            isDisabled={query.isFetching}
            onClick={() => void query.refetch()}
          >
            <RefreshCw
              size={14}
              className={query.isFetching ? "motion-safe:animate-spin" : undefined}
            />
            刷新
          </Button>
        }
      />
      {query.isError ? (
        <div className="p-4">
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "规则模板加载失败"}
            onRetry={() => void query.refetch()}
          />
        </div>
      ) : (
        <div className="relative flex min-h-0 flex-1 @max-[760px]:flex-col">
          <button
            type="button"
            aria-expanded={mobileOpen}
            className="mx-5 mt-2 self-start text-xs text-[var(--yak-color-primary)] @min-[760px]:hidden"
            onClick={() => setMobileOpen(!mobileOpen)}
          >
            {mobileOpen ? "收起筛选" : "展开筛选"}
          </button>
          <aside
            aria-label="模板筛选"
            className={`w-56 shrink-0 overflow-y-auto px-3 py-4 @min-[1400px]:w-68 @max-[760px]:max-h-52 @max-[760px]:w-full ${collapsed ? "@min-[760px]:hidden" : ""} ${mobileOpen ? "" : "@max-[760px]:hidden"}`}
          >
            <h2 className="mb-1 px-2 text-xs font-semibold">质量维度</h2>
            {([["", "全部"], ...QUALITY_DIMENSION_OPTIONS] as const).map(([value, label]) => (
              <button
                type="button"
                key={value}
                aria-pressed={value === (dimension?.[0] ?? "")}
                onClick={() => selectFilter("dimension", value)}
                className={filterClass}
              >
                <span className="flex-1">{label}</span>
                <span className="min-w-7 rounded-full bg-[var(--yak-color-surface)] px-1.5 text-center font-medium leading-5 tabular-nums text-[var(--yak-color-text-secondary)]">
                  {query.isPending
                    ? "—"
                    : value
                      ? templates.filter((item) => item.qualityDimension === value).length
                      : templates.length}
                </span>
              </button>
            ))}
            <h2 className="mt-5 mb-2 px-2 text-xs font-semibold">模板类目</h2>
            <div className="mb-2 px-2">
              <Input
                type="search"
                size="small"
                variant="outlined"
                placeholder="搜索模板类目"
                aria-label="搜索模板类目"
                value={folderSearch}
                onChange={(event) => setFolderSearch(event.target.value)}
              />
            </div>
            <button
              type="button"
              aria-pressed={!category}
              className={filterClass}
              onClick={() => selectFilter("category", "")}
            >
              <FolderOpen size={14} />
              全部类目
            </button>
            {folders.map((name) => (
              <button
                key={name}
                type="button"
                aria-pressed={category === name}
                className={filterClass + " pl-6"}
                onClick={() => selectFilter("category", name)}
              >
                <Folder size={14} />
                {name}
              </button>
            ))}
            {!folders.length && folderSearch.trim() && (
              <p className="p-2 text-xs text-[var(--yak-color-text-secondary)]">未找到匹配类目</p>
            )}
          </aside>
          <div className="relative w-px shrink-0 bg-[var(--yak-components-control-border)] @max-[760px]:hidden">
            <button
              type="button"
              aria-expanded={!collapsed}
              aria-label={collapsed ? "展开筛选" : "收起筛选"}
              onClick={() => setCollapsed(!collapsed)}
              className="absolute top-1/2 z-10 flex h-8 w-4 cursor-pointer -translate-y-1/2 items-center justify-center rounded-r border border-[var(--yak-color-border)] bg-[var(--yak-components-panel-bg)] text-[var(--yak-color-text-secondary)] hover:text-[var(--yak-color-primary)]"
            >
              {collapsed ? <ChevronRight size={13} /> : <ChevronLeft size={13} />}
            </button>
          </div>
          <section className="flex min-h-0 min-w-0 flex-1 flex-col overflow-y-auto px-5 py-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-sm font-semibold">
                {dimension?.[1] ?? "全部"}
                {category && ` / ${category}`}
              </h2>
              <div className="relative w-56 max-w-full">
                <Search
                  size={14}
                  className="pointer-events-none absolute top-1/2 left-2 -translate-y-1/2 text-[var(--yak-components-muted-text)]"
                />
                <Input
                  type="search"
                  size="small"
                  variant="outlined"
                  className="pl-7"
                  placeholder="搜索模板名称"
                  aria-label="搜索模板名称"
                  value={keyword}
                  onChange={(event) => selectFilter("keyword", event.target.value)}
                />
              </div>
            </div>
            <div className="mt-2 flex flex-wrap gap-2 text-xs">
              <span className={statClass}>
                维度类型　<strong>系统维度</strong>
              </span>
              <span className={statClass}>
                关联模板数　<strong>{query.isPending ? "—" : filtered.length}</strong>
              </span>
              <span className={statClass}>
                关联规则数　<strong>{query.isPending ? "—" : ruleCount}</strong>
              </span>
            </div>
            <Tabs defaultValue="system" className="mt-5 flex min-h-56 flex-1 flex-col">
              <TabsList>
                <TabsTab value="system">
                  系统模板（{query.isPending ? "—" : filtered.length}）
                </TabsTab>
                <TabsTab
                  value="custom"
                  disabled
                  title="当前版本暂未开放自定义模板管理"
                  className="data-disabled:opacity-75"
                >
                  自定义模板
                </TabsTab>
              </TabsList>
              <TabsPanel value="system" className="@container-size min-h-48 flex-1 pt-2">
                <Table<DataQualityRuleTemplate>
                  columns={columns}
                  dataSource={filtered}
                  rowKey="code"
                  size="small"
                  loading={query.isPending}
                  pagination={false}
                  scroll={{ x: true, y: "100cqh" }}
                  emptyText={templates.length ? "未找到匹配的规则模板" : "暂无规则模板"}
                />
              </TabsPanel>
            </Tabs>
          </section>
        </div>
      )}
    </div>
  );
}
