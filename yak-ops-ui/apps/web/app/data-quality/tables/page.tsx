import { useQuery } from "@tanstack/react-query";
import { Alert, Button, Input, Table, type TableColumns } from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import { listQualityTables, type DataQualityTable } from "@/service/data-quality";
import { QualityPageShell } from "../components/quality-page-shell";
import { QualityLoadError } from "../components/quality-page-state";
import { formatDateTime } from "../presentation";
import { qualityKeys, useQualityScope } from "../query-keys";

const PAGE_SIZE = 20;

function parsePage(search: URLSearchParams) {
  const raw = Number(search.get("page"));
  return Number.isSafeInteger(raw) && raw > 0 ? raw : 1;
}

export function DataQualityTablesPage({ reports = false }: { reports?: boolean }) {
  const scope = useQualityScope();
  const { currentUser } = useAuth();
  const [search, setSearch] = useSearchParams();
  const [keywordInput, setKeywordInput] = useState(search.get("keyword") ?? "");
  const pageNo = parsePage(search);
  const keyword = search.get("keyword")?.trim() ?? "";
  const unconfiguredOnly = search.get("unconfiguredOnly") === "true";
  const unenabledRuleOnly = search.get("unenabledRuleOnly") === "true";
  const monitorMissingOnly = search.get("monitorMissingOnly") === "true";
  const mine = search.get("mine") === "true";
  const createRuleIntent = !reports && search.get("intent") === "create-rule";
  const source = Number(search.get("datasourceId"));
  const datasourceId = Number.isSafeInteger(source) && source > 0 ? source : undefined;
  const owner = mine ? currentUser?.userName : undefined;

  useEffect(() => {
    setKeywordInput(keyword);
  }, [keyword]);

  const updateSearch = useCallback(
    (
      patch: Partial<{
        page: number;
        datasourceId: number;
        keyword: string;
        unconfiguredOnly: boolean;
        unenabledRuleOnly: boolean;
        monitorMissingOnly: boolean;
        mine: boolean;
      }>,
    ) => {
      setSearch(
        (current) => {
          const next = new URLSearchParams(current);
          for (const [key, value] of Object.entries(patch)) {
            if (value === undefined || value === null || value === "" || value === false) {
              next.delete(key);
            } else if (key !== "page") {
              next.set(key, String(value));
            }
          }
          if ("page" in patch) {
            const page = patch.page ?? 1;
            if (page > 1) next.set("page", String(page));
            else next.delete("page");
          } else {
            next.delete("page");
          }
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );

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
    enabled: Boolean(scope),
    placeholderData: (previous, previousQuery) =>
      previousQuery?.queryKey[1] === scope ? previous : undefined,
  });
  const records = useMemo(() => query.data?.totalList ?? [], [query.data]);
  const total = query.data?.total ?? 0;

  useEffect(() => {
    if (query.isSuccess && records.length === 0 && total > 0 && pageNo > 1) {
      const lastPage = Math.max(1, Math.ceil(total / PAGE_SIZE));
      if (lastPage !== pageNo) updateSearch({ page: lastPage });
    }
  }, [pageNo, query.isSuccess, records.length, total, updateSearch]);

  const detailLink = (record: DataQualityTable) => ({
    pathname: encodeURIComponent(record.dimensionTableId),
    search: reports ? search.toString() : "",
  });

  const columns: TableColumns<DataQualityTable> = [
    {
      key: "table",
      title: "模型 / 描述 / 路径",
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
            {record.tableCnName || "—"}
          </div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.datasourceName ?? `数据源 #${record.datasourceId}`} / {record.databaseName}.
            {record.targetTable}
          </div>
        </div>
      ),
    },
    {
      key: "rules",
      title: "启用规则数 / 总规则数",
      width: 160,
      render: (_value, record) => `${record.enabledRuleCount ?? 0} / ${record.ruleCount ?? 0}`,
    },
    {
      key: "monitorCount",
      title: "质量监控数",
      dataIndex: "monitorCount",
      width: 100,
      align: "right",
      render: (value) => String(value ?? 0),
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
      width: reports ? 110 : 190,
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

  return (
    <QualityPageShell
      title={reports ? "质量报告" : "按表配置"}
      extra={
        <Button
          size="sm"
          variant="secondary"
          isDisabled={query.isFetching}
          onClick={() => void query.refetch()}
        >
          <RefreshCw size={14} className={query.isFetching ? "animate-spin" : undefined} />
          刷新
        </Button>
      }
    >
      <div className="flex shrink-0 flex-wrap items-center gap-2">
        {datasourceId && (
          <Button
            size="sm"
            variant="secondary"
            aria-label="清除数据源筛选"
            onClick={() => updateSearch({ datasourceId: undefined })}
          >
            {records[0]?.datasourceName || `数据源 #${datasourceId}`} ×
          </Button>
        )}
        <div className="w-[220px]">
          <Input
            size="small"
            variant="outlined"
            value={keywordInput}
            placeholder="搜索模型名或中文名"
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter")
                updateSearch({ keyword: keywordInput.trim() || undefined });
            }}
            onBlur={() => {
              if (keywordInput.trim() !== keyword) {
                updateSearch({ keyword: keywordInput.trim() || undefined });
              }
            }}
          />
        </div>
        <Button
          size="sm"
          variant={unconfiguredOnly ? "primary" : "secondary"}
          onClick={() => updateSearch({ unconfiguredOnly: !unconfiguredOnly })}
        >
          未配置规则
        </Button>
        <Button
          size="sm"
          variant={unenabledRuleOnly ? "primary" : "secondary"}
          onClick={() => updateSearch({ unenabledRuleOnly: !unenabledRuleOnly })}
        >
          未启用规则
        </Button>
        <Button
          size="sm"
          variant={monitorMissingOnly ? "primary" : "secondary"}
          onClick={() => updateSearch({ monitorMissingOnly: !monitorMissingOnly })}
        >
          未配置监控
        </Button>
        <Button
          size="sm"
          variant={mine ? "primary" : "secondary"}
          onClick={() => updateSearch({ mine: !mine })}
        >
          我负责的
        </Button>
        <Button
          size="sm"
          variant="ghost"
          onClick={() => {
            setSearch({}, { replace: true });
            setKeywordInput("");
          }}
        >
          重置
        </Button>
      </div>
      {createRuleIntent ? (
        <Alert className="mt-3">
          <span className="flex-1">
            选择已发布模型后点击「新建规则」，在模型规则管理中完成规则配置。
          </span>
          <Button
            size="sm"
            variant="ghost"
            onClick={() => {
              const next = new URLSearchParams(search);
              next.delete("intent");
              setSearch(next, { replace: true });
            }}
          >
            取消
          </Button>
        </Alert>
      ) : null}
      <div className="mt-3 min-h-0 flex-1 overflow-auto">
        {query.isError ? (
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
            loading={query.isPending || query.isFetching}
            pagination={false}
            emptyText="暂无已发布的模型"
          />
        )}
      </div>
      <div className="flex shrink-0 items-center justify-between pt-3 text-xs text-[var(--yak-components-muted-text)]">
        <span>共 {total} 个已发布模型</span>
        <div className="flex items-center gap-2">
          <Button
            size="sm"
            variant="secondary"
            isDisabled={pageNo <= 1}
            onClick={() => updateSearch({ page: pageNo - 1 > 1 ? pageNo - 1 : undefined })}
          >
            上一页
          </Button>
          <span>
            {pageNo} / {Math.max(1, Math.ceil(total / PAGE_SIZE))}
          </span>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={pageNo >= Math.max(1, Math.ceil(total / PAGE_SIZE))}
            onClick={() => updateSearch({ page: pageNo + 1 })}
          >
            下一页
          </Button>
        </div>
      </div>
    </QualityPageShell>
  );
}
