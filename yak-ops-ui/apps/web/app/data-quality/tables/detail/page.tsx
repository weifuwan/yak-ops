import { useQuery, useQueryClient, useIsFetching } from "@tanstack/react-query";
import { Button, Skeleton, Tabs, TabsList, TabsPanel, TabsTab } from "@yak-ops/yak-ui";
import { ChevronRight, Database, RefreshCw, Table2 } from "lucide-react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { getQualityTable } from "@/service/data-quality";
import { QualityLoadError } from "../../components/quality-page-state";
import { formatDateTime } from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { RuleManagement } from "./rule-management";
import { MonitorList } from "./monitor-list";
import { TableReport } from "./table-report";

const tabs = [
  ["rules", "规则管理"],
  ["monitors", "质量监控"],
  ["report", "质量报告"],
] as const;

export function DataQualityTableDetailPage({ reports = false }: { reports?: boolean }) {
  const { dimensionTableId: id = "" } = useParams();
  const scope = useQualityScope();
  const client = useQueryClient();
  const refreshing = useIsFetching({ queryKey: qualityKeys.all(scope) }) > 0;
  const [search, setSearch] = useSearchParams();
  const navigate = useNavigate();
  const tab = reports
    ? "report"
    : (tabs.find(([key]) => key === search.get("tab"))?.[0] ?? "rules");
  const listSearch = new URLSearchParams(search);
  for (const key of ["reportRange", "reportDate", "reportDimension"]) listSearch.delete(key);
  const back = reports
    ? { pathname: "/data-quality/reports", search: listSearch.toString() }
    : "/data-quality/tables";
  const query = useQuery({
    queryKey: qualityKeys.table(scope, id),
    queryFn: ({ signal }) => getQualityTable(id, signal),
    enabled: Boolean(scope && id),
  });
  const table = query.data;
  return (
    <div className="@container flex h-full min-h-0 flex-col overflow-hidden bg-[var(--yak-components-panel-bg)] text-xs text-[var(--yak-components-panel-text)]">
      <header className="shrink-0 px-6 pt-3 pb-2 @max-[760px]:px-4">
        <div className="flex items-center justify-between gap-3 text-[var(--yak-components-muted-text)]">
          <nav aria-label="面包屑" className="flex flex-wrap gap-1">
            <Link to="/data-quality" className="hover:underline">
              数据质量
            </Link>{" "}
            / {reports ? "质量分析" : "质量配置"} /
            <Link to={back} className="hover:underline">
              {reports ? "质量报告" : "按表配置"}
            </Link>{" "}
            / 表质量详情
          </nav>
          <Button
            size="sm"
            variant="ghost"
            isIconOnly
            aria-label="刷新表质量详情"
            title="刷新"
            isDisabled={refreshing}
            onClick={() => void client.invalidateQueries({ queryKey: qualityKeys.all(scope) })}
          >
            <RefreshCw size={14} className={refreshing ? "motion-safe:animate-spin" : undefined} />
          </Button>
        </div>
        {query.isError || !id ? (
          <QualityLoadError
            message={query.error?.message || "模型编号无效"}
            onRetry={() => void query.refetch()}
          />
        ) : (
          <div className="mt-1 flex items-center gap-3">
            <div className="flex size-[60px] shrink-0 items-center justify-center rounded-sm bg-[color-mix(in_srgb,var(--yak-color-primary)_12%,transparent)] text-[var(--yak-color-primary)] @max-[560px]:hidden">
              <Table2 size={19} />
            </div>
            {table ? (
              <div className="min-w-0 space-y-1">
                <h1 className="truncate text-sm font-semibold">
                  {table.dimensionTableName || table.targetTable}
                </h1>
                <div className="truncate text-[var(--yak-components-muted-text)]">
                  {table.tableCnName || table.remark || "—"}
                </div>
                <div className="flex flex-wrap items-center gap-x-8 gap-y-1">
                  <span className="inline-flex min-w-0 max-w-full items-center gap-1">
                    路径{" "}
                    <Database
                      size={12}
                      className="shrink-0 text-[var(--yak-components-muted-text)]"
                    />
                    <span className="truncate">
                      {table.datasourceName || "数据源 #" + table.datasourceId}
                    </span>
                    <ChevronRight size={12} className="shrink-0" />
                    <span className="truncate">
                      {[table.databaseName, table.targetTable].filter(Boolean).join(".")}
                    </span>
                  </span>
                  <span>表责任人：{table.tableOwner || "—"}</span>
                  <span>字段数：{table.fieldCount ?? "—"}</span>
                  <span className="@max-[900px]:hidden">
                    最近发布：{formatDateTime(table.publishTime)}
                  </span>
                </div>
              </div>
            ) : (
              <div aria-busy="true" className="flex min-w-0 flex-1 flex-col gap-1">
                <div className="flex h-5 items-center">
                  <Skeleton width="min(180px, 65%)" height={14} />
                </div>
                <div className="flex h-4 items-center">
                  <Skeleton width="min(136px, 50%)" height={12} />
                </div>
                <div className="flex flex-wrap items-center gap-x-8 gap-y-1">
                  <Skeleton width="min(320px, 100%)" />
                  <Skeleton width={128} />
                  <Skeleton width={64} />
                  <Skeleton width={176} className="@max-[900px]:hidden" />
                </div>
              </div>
            )}
          </div>
        )}
      </header>
      {scope && id && !query.isError && (
        <Tabs
          key={scope + ":" + id}
          className="flex min-h-0 flex-1 flex-col"
          value={tab}
          onValueChange={(value) => {
            if (reports) {
              if (value !== "report")
                navigate("/data-quality/tables/" + encodeURIComponent(id) + "?tab=" + value);
            } else setSearch({ tab: String(value) }, { replace: true });
          }}
        >
          <TabsList className="shrink-0 gap-6 px-4 pt-2">
            {tabs.map(([key, label]) => (
              <TabsTab key={key} value={key} className="pb-1.5 text-xs">
                {label}
              </TabsTab>
            ))}
          </TabsList>
          <TabsPanel value="rules" className="min-h-0 flex-1">
            <RuleManagement tableId={id} table={table} />
          </TabsPanel>
          <TabsPanel
            value="monitors"
            className="min-h-0 flex-1 overflow-auto px-6 py-4 @max-[760px]:px-4"
          >
            <MonitorList tableId={id} monitorCount={table?.monitorCount} />
          </TabsPanel>
          <TabsPanel
            value="report"
            className="min-h-0 flex-1 overflow-auto bg-[var(--yak-color-surface)] p-4"
          >
            <TableReport tableId={id} table={table} />
          </TabsPanel>
        </Tabs>
      )}
    </div>
  );
}
