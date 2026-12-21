import { useQuery } from "@tanstack/react-query";
import { Badge, Button, Input, Modal, Table, type TableColumns } from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import {
  getQualityTable,
  listQualityTables,
  type DataQualityTable,
  type DataQualityTableField,
} from "@/service/data-quality";
import { QualityPageShell } from "../components/quality-page-shell";
import { QualityLoadError } from "../components/quality-page-state";
import { formatDateTime } from "../presentation";
import { qualityKeys, useQualityScope } from "../query-keys";

const PAGE_SIZE = 20;

function parsePage(search: URLSearchParams) {
  const raw = Number(search.get("page"));
  return Number.isSafeInteger(raw) && raw > 0 ? raw : 1;
}

function FieldsModal({
  dimensionTableId,
  onClose,
}: {
  dimensionTableId: string;
  onClose: () => void;
}) {
  const scope = useQualityScope();
  const query = useQuery({
    queryKey: qualityKeys.table(scope, dimensionTableId),
    queryFn: ({ signal }) => getQualityTable(dimensionTableId, signal),
    enabled: Boolean(scope),
  });
  const fields = query.data?.fields ?? [];
  const columns: TableColumns<DataQualityTableField> = [
    { key: "ordinal", title: "#", dataIndex: "ordinal", width: 56 },
    { key: "fieldName", title: "字段", dataIndex: "fieldName", width: 180, ellipsis: true },
    { key: "cnName", title: "中文名", dataIndex: "cnName", minWidth: 180, ellipsis: true },
    { key: "dataType", title: "类型", dataIndex: "dataType", width: 120 },
    {
      key: "nullable",
      title: "可空",
      width: 72,
      render: (_value, record) => {
        if (record.canNull === null || record.canNull === undefined) return "—";
        return (
          <Badge tone={record.canNull ? "neutral" : "info"}>
            {record.canNull ? "可空" : "非空"}
          </Badge>
        );
      },
    },
    {
      key: "primaryFlag",
      title: "主键",
      width: 72,
      render: (_value, record) => (record.primaryFlag ? <Badge tone="success">主键</Badge> : "—"),
    },
    { key: "remark", title: "备注", dataIndex: "remark", minWidth: 160, ellipsis: true },
  ];
  return (
    <Modal
      open
      onClose={onClose}
      title={`${query.data?.dimensionTableName ?? "模型表"} 字段`}
      width={960}
      footer={
        <Button variant="secondary" size="sm" onClick={onClose}>
          关闭
        </Button>
      }
    >
      {query.isError ? (
        <QualityLoadError
          message={query.error instanceof Error ? query.error.message : "字段加载失败"}
          onRetry={() => void query.refetch()}
        />
      ) : (
        <Table<DataQualityTableField>
          columns={columns}
          dataSource={fields}
          rowKey="fieldId"
          size="small"
          loading={query.isPending}
          pagination={false}
          emptyText="暂无字段元数据"
        />
      )}
    </Modal>
  );
}

export function DataQualityTablesPage() {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const [keywordInput, setKeywordInput] = useState(search.get("keyword") ?? "");
  const [selectedTableId, setSelectedTableId] = useState<string>();
  const pageNo = parsePage(search);
  const keyword = search.get("keyword")?.trim() ?? "";

  useEffect(() => {
    setKeywordInput(keyword);
  }, [keyword]);

  const updateSearch = useCallback(
    (patch: { page?: number; keyword?: string }) => {
      setSearch(
        (current) => {
          const nextPage = patch.page ?? parsePage(current);
          const nextKeyword = patch.keyword ?? current.get("keyword") ?? "";
          const next = new URLSearchParams();
          if (nextPage > 1) next.set("page", String(nextPage));
          if (nextKeyword.trim()) next.set("keyword", nextKeyword.trim());
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );

  const query = useQuery({
    queryKey: [...qualityKeys.tables(scope), pageNo, keyword],
    queryFn: ({ signal }) => listQualityTables({ pageNo, pageSize: PAGE_SIZE, keyword }, signal),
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

  const columns: TableColumns<DataQualityTable> = [
    {
      key: "dimensionTableName",
      title: "模型表",
      minWidth: 220,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-[13px] font-medium text-[var(--yak-components-panel-text)]">
            {record.dimensionTableName ?? record.dimensionTableId}
          </div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.tableCnName || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "target",
      title: "发布物理表",
      minWidth: 240,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-[13px]">
            {[record.databaseName, record.targetTable].filter(Boolean).join(".")}
          </div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.datasourceName ?? `数据源 #${record.datasourceId}`}
          </div>
        </div>
      ),
    },
    {
      key: "publishVersionNumber",
      title: "发布版本",
      dataIndex: "publishVersionNumber",
      width: 96,
      render: (value) => (value ? `V${value}` : "—"),
    },
    {
      key: "publishTime",
      title: "发布时间",
      dataIndex: "publishTime",
      width: 168,
      render: (value) => formatDateTime(value as string | number | null),
    },
    {
      key: "fieldCount",
      title: "字段数",
      dataIndex: "fieldCount",
      width: 80,
      align: "right",
      render: (value) => (value === null || value === undefined ? "—" : String(value)),
    },
    {
      key: "actions",
      title: "操作",
      width: 180,
      align: "right",
      render: (_value, record) => (
        <div className="flex items-center justify-end gap-1">
          <Button
            size="sm"
            variant="ghost"
            onClick={() => setSelectedTableId(record.dimensionTableId)}
          >
            查看字段
          </Button>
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
      title="已发布模型"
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
        <div className="w-[300px]">
          <Input
            size="small"
            variant="outlined"
            value={keywordInput}
            aria-label="搜索已发布模型"
            placeholder="搜索模型名或中文名"
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") updateSearch({ keyword: keywordInput, page: 1 });
            }}
            onBlur={() => {
              if (keywordInput.trim() !== keyword) updateSearch({ keyword: keywordInput, page: 1 });
            }}
          />
        </div>
      </div>
      {query.isError ? (
        <div className="mt-3">
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "已发布模型加载失败"}
            onRetry={() => void query.refetch()}
          />
        </div>
      ) : null}
      <div className="mt-4 min-h-0 flex-1">
        <Table<DataQualityTable>
          columns={columns}
          dataSource={records}
          rowKey="dimensionTableId"
          loading={query.isPending || query.isFetching}
          size="small"
          bordered
          emptyText="暂无可用的已发布模型"
          pagination={{
            current: pageNo,
            pageSize: PAGE_SIZE,
            total,
            showSizeChanger: false,
            onChange: (page) => updateSearch({ page }),
          }}
        />
      </div>
      {selectedTableId ? (
        <FieldsModal
          key={selectedTableId}
          dimensionTableId={selectedTableId}
          onClose={() => setSelectedTableId(undefined)}
        />
      ) : null}
    </QualityPageShell>
  );
}
