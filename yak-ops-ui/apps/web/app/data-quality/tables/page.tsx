import { useQuery } from "@tanstack/react-query";
import { Alert, Button, Table, type TableColumns } from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { Link } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import { listQualityTables, type DataQualityTable } from "@/service/data-quality";
import { QualityListLayout, QualityListToolbar } from "../components/quality-list-layout";
import {
  PAGE_SIZE,
  QualitySearch,
  QualityToggle,
  ResetFilters,
  useQualityListSearch,
  useQualityPagination,
} from "../components/quality-list-search";
import { QualityPageShell } from "../components/quality-page-shell";
import { QualityLoadError } from "../components/quality-page-state";
import { formatDateTime } from "../presentation";
import { useQualitySourceFilter } from "../published-sources";
import { qualityKeys, useQualityScope } from "../query-keys";

export function DataQualityTablesPage({ reports = false }: { reports?: boolean }) {
  const scope = useQualityScope();
  const { currentUser } = useAuth();
  const { search, updateSearch, pageNo } = useQualityListSearch();
  const { datasourceId, ready, sources } = useQualitySourceFilter();
  const keyword = search.get("keyword")?.trim() ?? "";
  const unconfiguredOnly = search.get("unconfiguredOnly") === "true";
  const unenabledRuleOnly = search.get("unenabledRuleOnly") === "true";
  const monitorMissingOnly = search.get("monitorMissingOnly") === "true";
  const mine = search.get("mine") === "true";
  const createRuleIntent = !reports && search.get("intent") === "create-rule";
  const owner = mine ? currentUser?.userName : undefined;

  const query = useQuery({
    queryKey: [
      ...qualityKeys.tables(scope),
      pageNo,
      datasourceId,
      keyword,
      unconfiguredOnly,
      unenabledRuleOnly,
      monitorMissingOnly,
      mine ? (owner ?? "self") : "",
    ],
    queryFn: ({ signal }) =>
      listQualityTables(
        {
          pageNo,
          pageSize: PAGE_SIZE,
          datasourceId,
          keyword: keyword || undefined,
          owner,
          unconfiguredOnly: unconfiguredOnly || undefined,
          unenabledRuleOnly: unenabledRuleOnly || undefined,
          monitorMissingOnly: monitorMissingOnly || undefined,
        },
        signal,
      ),
    enabled: Boolean(scope) && ready,
  });
  const records = ready ? (query.data?.totalList ?? []) : [];
  const pagination = useQualityPagination(ready ? query.data?.total : undefined);

  const detailLink = (record: DataQualityTable) => ({
    pathname: encodeURIComponent(record.dimensionTableId),
    search: reports ? search.toString() : "",
  });

  const columns: TableColumns<DataQualityTable> = [
    {
      key: "table",
      title: "表名 / 描述 / 路径",
      minWidth: 260,
      render: (_value, record) => (
        <div className="min-w-0">
          <Link
            to={detailLink(record)}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.dimensionTableName ?? record.dimensionTableId}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.tableCnName || record.remark || "—"}
          </div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.datasourceName ?? `数据源 #${record.datasourceId}`} /{" "}
            {[record.databaseName, record.targetTable].filter(Boolean).join(".")}
          </div>
        </div>
      ),
    },
    {
      key: "enabledRuleCount",
      title: "启用规则数",
      width: 105,
      align: "right",
      render: (_value, record) => record.enabledRuleCount ?? 0,
    },
    {
      key: "ruleCount",
      title: "总规则数",
      width: 100,
      align: "right",
      render: (_value, record) => record.ruleCount ?? 0,
    },
    {
      key: "monitorCount",
      title: "质量监控数",
      dataIndex: "monitorCount",
      width: 100,
      align: "right",
      render: (_value, record) =>
        record.monitorCount ? (
          <Link
            className="text-[var(--yak-color-primary)] hover:underline"
            to={`/data-quality/monitors?dimensionTableId=${encodeURIComponent(record.dimensionTableId)}`}
          >
            {record.monitorCount}
          </Link>
        ) : (
          "0"
        ),
    },
    {
      key: "owner",
      title: "表责任人",
      dataIndex: "tableOwner",
      width: 140,
      ellipsis: true,
      render: (value) => (value ? String(value) : "—"),
    },
    {
      key: "publishTime",
      title: "最近发布时间",
      dataIndex: "publishTime",
      width: 170,
      render: (value) => formatDateTime(value as string | number | null),
    },
    {
      key: "actions",
      title: "操作",
      fixed: "right",
      width: reports ? 100 : 166,
      render: (_value, record) =>
        reports ? (
          <Link
            to={detailLink(record)}
            className="text-xs text-[var(--yak-color-primary)] hover:underline"
          >
            查看报告
          </Link>
        ) : (
          <div className="flex items-center gap-1">
            {createRuleIntent ? (
              <Link
                to={`/data-quality/tables/${encodeURIComponent(record.dimensionTableId)}?tab=rules&create=1`}
                className="inline-flex h-7 items-center rounded bg-[var(--yak-color-primary)] px-2 text-xs text-white hover:opacity-90"
              >
                新建规则
              </Link>
            ) : (
              <Link
                to={`/data-quality/tables/${encodeURIComponent(record.dimensionTableId)}?tab=rules`}
                className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
              >
                规则管理
              </Link>
            )}
            <Link
              to={`/data-quality/monitors/new?dimensionTableId=${encodeURIComponent(record.dimensionTableId)}`}
              className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
            >
              新建监控
            </Link>
          </div>
        ),
    },
  ];

  const content = (
    <>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <QualitySearch
          name="keyword"
          placeholder="搜索模型名、中文名或物理表名"
          className="min-w-48 flex-1"
        />
        <QualityToggle name="unconfiguredOnly" label="未配置规则" />
        <QualityToggle name="unenabledRuleOnly" label="未启用规则" />
        <QualityToggle name="monitorMissingOnly" label="未配置监控" />
        <QualityToggle name="mine" label="我负责的" />
        <ResetFilters />
      </div>
      {!reports ? (
        <QualityListToolbar
          busy={!ready || query.isFetching}
          onRefresh={() => void query.refetch()}
        />
      ) : datasourceId ? (
        <Button
          size="sm"
          variant="ghost"
          className="mt-2 self-start"
          onClick={() => updateSearch({ datasourceId: undefined })}
        >
          {records[0]?.datasourceName || `数据源 #${datasourceId}`} ×
        </Button>
      ) : null}
      {createRuleIntent ? (
        <Alert className="mt-3">
          <span className="flex-1">
            选择已发布模型后点击「新建规则」，在模型规则管理中完成规则配置。
          </span>
          <Button size="sm" variant="ghost" onClick={() => updateSearch({ intent: undefined })}>
            取消
          </Button>
        </Alert>
      ) : null}
      <div className={reports || createRuleIntent ? "mt-3 min-h-0 overflow-auto" : undefined}>
        {!ready && sources.isError ? (
          <QualityLoadError
            message="无法确认已发布的 Doris 数据源"
            onRetry={() => void sources.refetch()}
          />
        ) : query.isError ? (
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "模型列表加载失败"}
            onRetry={() => void query.refetch()}
          />
        ) : (
          <Table<DataQualityTable>
            columns={columns}
            dataSource={records}
            rowKey="dimensionTableId"
            size="small"
            loading={!ready || query.isPending || query.isFetching}
            scroll={{ x: true }}
            pagination={pagination}
            emptyText="暂无已发布的模型"
          />
        )}
      </div>
    </>
  );
  if (reports)
    return (
      <QualityPageShell
        title="质量报告"
        extra={
          <Button
            size="sm"
            variant="secondary"
            isDisabled={!ready || query.isFetching}
            onClick={() => void query.refetch()}
          >
            <RefreshCw
              size={14}
              className={query.isFetching ? "motion-safe:animate-spin" : undefined}
            />
            刷新
          </Button>
        }
      >
        {content}
      </QualityPageShell>
    );
  return (
    <QualityListLayout title="按表配置" group="质量配置">
      {content}
    </QualityListLayout>
  );
}
