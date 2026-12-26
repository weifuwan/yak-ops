import { useQuery } from "@tanstack/react-query";
import { Button, Input, PageHeader } from "@yak-ops/yak-ui";
import {
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Database,
  Layers,
  RefreshCw,
  X,
} from "lucide-react";
import { useMemo, useState, type ReactNode } from "react";

import { getDataSourceTypeLabel, normalizeDataSourceType } from "@/app/datasource/constants";
import DatabaseIcons from "@/app/datasource/icons/DatabaseIcons";
import { listDataSources } from "@/service/datasource";
import { qualityKeys, useQualityScope } from "../query-keys";
import { useQualityListSearch } from "./quality-list-search";

type QualitySource = { id: number; name: string; type: string };

async function loadSources(signal: AbortSignal) {
  const sources: QualitySource[] = [];
  for (let pageNo = 1; ; pageNo++) {
    const page = await listDataSources({ pageNo, pageSize: 100 }, signal);
    for (const item of page.totalList) {
      const id = Number(item.id);
      if (!Number.isSafeInteger(id) || id <= 0) continue;
      sources.push({
        id,
        name: item.name || `数据源 #${id}`,
        type: normalizeDataSourceType(item.dbType),
      });
    }
    if (pageNo >= page.totalPage || !page.totalList.length) break;
  }
  return sources;
}

function useSources() {
  const scope = useQualityScope();
  return useQuery({
    queryKey: [...qualityKeys.all(scope), "list-datasources"],
    queryFn: ({ signal }) => loadSources(signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });
}

const rowClass =
  "flex h-8 w-full cursor-pointer items-center gap-2 rounded-sm px-2 text-left text-xs hover:bg-[var(--yak-color-hover)] aria-pressed:bg-[var(--yak-color-surface)] aria-pressed:font-semibold aria-pressed:text-[var(--yak-color-primary)]";

function SourceTree() {
  const query = useSources();
  const { datasourceId, updateSearch } = useQualityListSearch();
  const [filter, setFilter] = useState("");
  const [folded, setFolded] = useState<Set<string>>(new Set());
  const keyword = filter.trim().toLowerCase();
  const groups = useMemo(() => {
    const result = new Map<string, QualitySource[]>();
    for (const source of query.data ?? []) {
      const label = getDataSourceTypeLabel(source.type);
      if (keyword && !`${label} ${source.name}`.toLowerCase().includes(keyword)) continue;
      const items = result.get(source.type);
      if (items) items.push(source);
      else result.set(source.type, [source]);
    }
    return Array.from(result).sort(([a], [b]) => a.localeCompare(b));
  }, [query.data, keyword]);

  return (
    <>
      <h2 className="mb-2 px-2 text-xs font-semibold">数据源</h2>
      {((query.data?.length ?? 0) > 8 || filter) && (
        <div className="mb-2 px-2">
          <Input
            size="small"
            variant="outlined"
            type="search"
            placeholder="搜索类型或数据源"
            aria-label="搜索类型或数据源"
            value={filter}
            onChange={(event) => {
              setFilter(event.target.value);
              setFolded(new Set());
            }}
          />
        </div>
      )}
      <button
        type="button"
        className={rowClass}
        aria-pressed={!datasourceId}
        onClick={() => updateSearch({ datasourceId: undefined })}
      >
        <Layers size={14} />
        全部数据源
      </button>
      {query.isError ? (
        <div role="alert" className="p-2 text-xs">
          数据源加载失败
          <Button size="sm" variant="ghost" onClick={() => void query.refetch()}>
            重试
          </Button>
        </div>
      ) : query.isPending || !groups.length ? (
        <p className="p-2 text-xs text-[var(--yak-components-muted-text)]">
          {query.isPending ? "加载中…" : keyword ? "无匹配数据源" : "暂无数据源"}
        </p>
      ) : (
        groups.map(([type, items]) => {
          const open = !folded.has(type);
          const Chevron = open ? ChevronDown : ChevronRight;
          return (
            <div key={type} className="mt-1">
              <button
                type="button"
                className={rowClass}
                aria-expanded={open}
                onClick={() => {
                  const next = new Set(folded);
                  if (open) next.add(type);
                  else next.delete(type);
                  setFolded(next);
                }}
              >
                <Chevron size={12} />
                <DatabaseIcons dbType={type} width="14px" height="14px" />
                <span className="flex-1 truncate">{getDataSourceTypeLabel(type)}</span>
                <span
                  className="rounded-full bg-[var(--yak-color-surface)] px-2 text-[11px] font-medium tabular-nums"
                  title="数据源数量"
                >
                  {items.length}
                </span>
              </button>
              {open &&
                items.map(({ id, name }) => (
                  <button
                    key={id}
                    type="button"
                    className={rowClass + " pl-8"}
                    title={name}
                    aria-pressed={id === datasourceId}
                    onClick={() => updateSearch({ datasourceId: id })}
                  >
                    <Database
                      size={13}
                      className="shrink-0 text-[var(--yak-components-muted-text)]"
                    />
                    <span className="truncate">{name}</span>
                  </button>
                ))}
            </div>
          );
        })
      )}
    </>
  );
}

export function QualityListLayout({
  title,
  group,
  description,
  extra,
  children,
}: {
  title: string;
  group: string;
  description?: string;
  extra?: ReactNode;
  children: ReactNode;
}) {
  const [collapsed, setCollapsed] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);
  return (
    <div className="@container flex h-full min-h-0 flex-col overflow-y-auto bg-[var(--yak-components-panel-bg)] text-[var(--yak-components-panel-text)]">
      <div className="px-6 pt-3 text-xs text-[var(--yak-components-muted-text)] max-md:px-4">
        数据质量<span className="mx-1">/</span>
        {group}
        <span className="mx-1">/</span>
        {title}
      </div>
      <PageHeader
        title={<span className="text-2xl">{title}</span>}
        description={description && <span className="text-xs">{description}</span>}
        bordered
        extra={extra}
        className="shrink-0 px-6 py-3 max-md:px-4"
      />
      <div className="relative flex min-h-0 flex-1 @max-[760px]:flex-col">
        <button
          type="button"
          aria-expanded={mobileOpen}
          className="mx-4 mt-2 self-start text-xs text-[var(--yak-color-primary)] @min-[760px]:hidden"
          onClick={() => setMobileOpen(!mobileOpen)}
        >
          {mobileOpen ? "收起数据源" : "展开数据源"}
        </button>
        <aside
          aria-label="数据源筛选"
          className={`w-56 shrink-0 overflow-y-auto px-3 py-4 @min-[1350px]:w-72 @max-[760px]:max-h-52 @max-[760px]:w-full ${collapsed ? "@min-[760px]:hidden" : ""} ${mobileOpen ? "" : "@max-[760px]:hidden"}`}
        >
          <SourceTree />
        </aside>
        <div className="relative w-px shrink-0 bg-[var(--yak-components-panel-border)] @max-[760px]:hidden">
          <button
            type="button"
            aria-expanded={!collapsed}
            aria-label={collapsed ? "展开数据源" : "收起数据源"}
            onClick={() => setCollapsed(!collapsed)}
            className="absolute top-1/2 z-10 flex h-8 w-4 -translate-y-1/2 cursor-pointer items-center justify-center rounded-r border border-[var(--yak-color-border)] bg-[var(--yak-components-panel-bg)] hover:text-[var(--yak-color-primary)]"
          >
            {collapsed ? <ChevronRight size={13} /> : <ChevronLeft size={13} />}
          </button>
        </div>
        <section className="min-h-0 min-w-0 flex-1 overflow-y-auto py-4 pr-6 pl-5 max-md:px-4">
          {children}
        </section>
      </div>
    </div>
  );
}

export function QualityListToolbar({
  children,
  busy,
  onRefresh,
}: {
  children?: ReactNode;
  busy: boolean;
  onRefresh: () => void;
}) {
  const { datasourceId, updateSearch } = useQualityListSearch();
  const sources = useSources();
  const source = sources.data?.find((item) => item.id === datasourceId);
  return (
    <div className="my-2 flex flex-wrap items-center justify-end gap-2 text-xs">
      <div className="mr-auto flex min-w-0 max-w-full items-center gap-2 rounded-sm bg-[var(--yak-color-surface)] px-2 py-1">
        {source && <DatabaseIcons dbType={source.type} width="14px" height="14px" />}
        <span className="truncate">
          {source
            ? `${getDataSourceTypeLabel(source.type)} / ${source.name}`
            : datasourceId
              ? `数据源 #${datasourceId}`
              : "全部数据源"}
        </span>
        {datasourceId && (
          <button
            type="button"
            className="cursor-pointer"
            aria-label="清除数据源筛选"
            onClick={() => updateSearch({ datasourceId: undefined })}
          >
            <X size={13} />
          </button>
        )}
      </div>
      {children}
      <Button
        size="sm"
        variant="outline"
        isIconOnly
        aria-label="刷新"
        title="刷新"
        isDisabled={busy || sources.isFetching}
        onClick={() => {
          onRefresh();
          void sources.refetch();
        }}
      >
        <RefreshCw
          size={14}
          className={busy || sources.isFetching ? "motion-safe:animate-spin" : undefined}
        />
      </Button>
    </div>
  );
}
