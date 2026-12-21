import { useQuery } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Input,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Table,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { Plus, RefreshCw } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { listQualityMonitors, type DataQualityMonitor } from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { formatDateTime, resultLabel, resultTone } from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { MonitorConfirmDialog } from "../monitor-confirm-dialog";
import { useMonitorActions, type MonitorActionKind } from "../use-monitor-actions";

const PAGE_SIZE = 20;

const ENABLED_ITEMS = { ALL: "全部状态", true: "已启用", false: "已停用" } as const;
const RESULT_ITEMS = {
  ALL: "全部结果",
  PASSED: "通过",
  NOT_PASSED: "未通过",
  ERROR: "异常",
  RUNNING: "运行中",
  NOT_RUN: "未运行",
} as const;

function parsePage(search: URLSearchParams) {
  const raw = Number(search.get("page"));
  return Number.isSafeInteger(raw) && raw > 0 ? raw : 1;
}

function parseEnabledValue(search: URLSearchParams) {
  const raw = search.get("enabled");
  return raw === "true" || raw === "false" ? raw : "ALL";
}

function parseResultValue(search: URLSearchParams) {
  const raw = search.get("lastResult");
  return raw && Object.prototype.hasOwnProperty.call(RESULT_ITEMS, raw) ? raw : "ALL";
}

export function DataQualityMonitorListPage() {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const [keywordInput, setKeywordInput] = useState(search.get("keyword") ?? "");
  const [pendingConfirm, setPendingConfirm] = useState<{
    kind: Exclude<MonitorActionKind, "enable">;
    monitor: DataQualityMonitor;
  }>();
  const actions = useMonitorActions(scope);

  const pageNo = parsePage(search);
  const keyword = search.get("keyword")?.trim() ?? "";
  const enabledValue = parseEnabledValue(search);
  const lastResultValue = parseResultValue(search);
  const enabled = enabledValue === "ALL" ? undefined : enabledValue === "true";
  const lastResult = lastResultValue === "ALL" ? undefined : lastResultValue;

  const updateSearch = useCallback(
    (patch: { page?: number; keyword?: string; enabled?: string; lastResult?: string }) => {
      setSearch(
        (current) => {
          const nextPage = patch.page ?? parsePage(current);
          const nextKeyword = patch.keyword ?? current.get("keyword") ?? "";
          const nextEnabled = patch.enabled ?? parseEnabledValue(current);
          const nextResult = patch.lastResult ?? parseResultValue(current);
          const next = new URLSearchParams();
          if (nextPage > 1) next.set("page", String(nextPage));
          if (nextKeyword.trim()) next.set("keyword", nextKeyword.trim());
          if (nextEnabled === "true" || nextEnabled === "false") next.set("enabled", nextEnabled);
          if (nextResult !== "ALL") next.set("lastResult", nextResult);
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );

  useEffect(() => {
    setKeywordInput(keyword);
  }, [keyword]);

  const query = useQuery({
    queryKey: [...qualityKeys.monitors(scope), pageNo, keyword, enabledValue, lastResultValue],
    queryFn: ({ signal }) =>
      listQualityMonitors(
        {
          pageNo,
          pageSize: PAGE_SIZE,
          keyword: keyword || undefined,
          enabled,
          lastResult: lastResult as DataQualityMonitor["lastResult"] | undefined,
        },
        signal,
      ),
    enabled: Boolean(scope),
    placeholderData: (previous, previousQuery) =>
      previousQuery?.queryKey[1] === scope ? previous : undefined,
    refetchInterval: (current) =>
      current.state.data?.totalList.some(
        (monitor) => monitor.activeExecution || monitor.lastResult === "RUNNING",
      )
        ? 3000
        : false,
  });
  const records = useMemo(() => query.data?.totalList ?? [], [query.data]);
  const total = query.data?.total ?? 0;

  useEffect(() => {
    if (query.isSuccess && records.length === 0 && total > 0 && pageNo > 1) {
      const lastPage = Math.max(1, Math.ceil(total / PAGE_SIZE));
      if (lastPage !== pageNo) updateSearch({ page: lastPage });
    }
  }, [pageNo, query.isSuccess, records.length, total, updateSearch]);

  const columns: TableColumns<DataQualityMonitor> = [
    {
      key: "monitorName",
      title: "监控名称",
      minWidth: 220,
      render: (_value, record) => (
        <div className="min-w-0">
          <Link
            to={`/data-quality/monitors/${record.id}`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.monitorName}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.description || record.owner}
          </div>
        </div>
      ),
    },
    {
      key: "target",
      title: "目标表",
      minWidth: 220,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-[13px]">
            {[record.databaseName, record.tableName].filter(Boolean).join(".")}
          </div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.tableCnName || record.dimensionTableName || record.datasourceName || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "enabled",
      title: "状态",
      width: 120,
      render: (_value, record) => (
        <div className="flex flex-wrap items-center gap-1">
          <Badge tone={record.enabled ? "success" : "neutral"}>
            {record.enabled ? "已启用" : "已停用"}
          </Badge>
          {record.stale ? <Badge tone="warning">快照过期</Badge> : null}
        </div>
      ),
    },
    {
      key: "lastResult",
      title: "最近结果",
      dataIndex: "lastResult",
      width: 104,
      render: (value) => (
        <Badge tone={resultTone(value as string)}>{resultLabel(value as string)}</Badge>
      ),
    },
    {
      key: "lastRunTime",
      title: "最近运行",
      dataIndex: "lastRunTime",
      width: 168,
      render: (value, record) =>
        record.lastExecutionNo ? (
          <Link
            to={`/data-quality/executions/${encodeURIComponent(record.lastExecutionNo)}`}
            className="text-xs text-[var(--yak-color-primary)] hover:underline"
          >
            {formatDateTime(value as string | number | null)}
          </Link>
        ) : (
          "—"
        ),
    },
    {
      key: "owner",
      title: "责任人",
      dataIndex: "owner",
      width: 110,
      ellipsis: true,
    },
    {
      key: "actions",
      title: "操作",
      width: 250,
      align: "right",
      render: (_value, record) => {
        const busy = actions.pending;
        return (
          <div className="flex items-center justify-end gap-1">
            <Link
              to={`/data-quality/monitors/${record.id}`}
              className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
            >
              详情
            </Link>
            {record.enabled ? (
              <>
                <Button
                  size="sm"
                  variant="ghost"
                  isPending={actions.pendingKey === `${record.id}:run`}
                  isDisabled={busy || record.activeExecution || record.lastResult === "RUNNING"}
                  onClick={() => setPendingConfirm({ kind: "run", monitor: record })}
                >
                  运行
                </Button>
                <Button
                  size="sm"
                  variant="ghost"
                  isPending={actions.pendingKey === `${record.id}:disable`}
                  isDisabled={busy}
                  onClick={() => setPendingConfirm({ kind: "disable", monitor: record })}
                >
                  停用
                </Button>
              </>
            ) : (
              <>
                <Link
                  to={`/data-quality/monitors/${record.id}/edit`}
                  className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
                >
                  编辑
                </Link>
                <Button
                  size="sm"
                  variant="ghost"
                  isPending={actions.pendingKey === `${record.id}:enable`}
                  isDisabled={busy}
                  onClick={() => actions.execute({ kind: "enable", monitor: record })}
                >
                  启用
                </Button>
                <Button
                  size="sm"
                  variant="ghost"
                  className="text-[var(--yak-components-danger-text)]"
                  isPending={actions.pendingKey === `${record.id}:delete`}
                  isDisabled={busy}
                  onClick={() => setPendingConfirm({ kind: "delete", monitor: record })}
                >
                  删除
                </Button>
              </>
            )}
          </div>
        );
      },
    },
  ];

  return (
    <QualityPageShell
      title="质量监控"
      extra={
        <div className="flex items-center gap-2">
          <Link
            to="/data-quality/monitors/new"
            className="inline-flex h-7 items-center gap-1 rounded-[var(--yak-radius-control-small)] bg-[var(--yak-color-primary)] px-3 text-xs font-medium text-white hover:opacity-90"
          >
            <Plus size={14} />
            新建监控
          </Link>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={query.isFetching}
            onClick={() => void query.refetch()}
          >
            <RefreshCw size={14} className={query.isFetching ? "animate-spin" : undefined} />
            刷新
          </Button>
        </div>
      }
    >
      <div className="flex shrink-0 flex-wrap items-center gap-2">
        <div className="w-[300px]">
          <Input
            size="small"
            variant="outlined"
            value={keywordInput}
            aria-label="搜索质量监控"
            placeholder="搜索监控名称或表名"
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") updateSearch({ keyword: keywordInput, page: 1 });
            }}
            onBlur={() => {
              if (keywordInput.trim() !== keyword) updateSearch({ keyword: keywordInput, page: 1 });
            }}
          />
        </div>
        <div className="w-[140px]">
          <Select<string>
            size="small"
            items={ENABLED_ITEMS}
            value={enabledValue}
            onValueChange={(value) => updateSearch({ enabled: String(value ?? "ALL"), page: 1 })}
          >
            <SelectTrigger variant="outlined" aria-label="按启用状态筛选">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(ENABLED_ITEMS).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[150px]">
          <Select<string>
            size="small"
            items={RESULT_ITEMS}
            value={lastResultValue}
            onValueChange={(value) => updateSearch({ lastResult: String(value ?? "ALL"), page: 1 })}
          >
            <SelectTrigger variant="outlined" aria-label="按最近结果筛选">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(RESULT_ITEMS).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </div>
      {query.isError ? (
        <div className="mt-3">
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "质量监控加载失败"}
            onRetry={() => void query.refetch()}
          />
        </div>
      ) : null}
      <div className="mt-4 min-h-0 flex-1">
        <Table<DataQualityMonitor>
          columns={columns}
          dataSource={records}
          rowKey="id"
          loading={query.isPending}
          size="small"
          bordered
          emptyText="暂无质量监控"
          pagination={{
            current: pageNo,
            pageSize: PAGE_SIZE,
            total,
            showSizeChanger: false,
            onChange: (page) => updateSearch({ page }),
          }}
        />
      </div>
      {pendingConfirm ? (
        <MonitorConfirmDialog
          action={{ kind: pendingConfirm.kind, monitorName: pendingConfirm.monitor.monitorName }}
          pending={actions.pending}
          onClose={() => {
            if (!actions.pending) setPendingConfirm(undefined);
          }}
          onConfirm={() => {
            actions.execute(
              { kind: pendingConfirm.kind, monitor: pendingConfirm.monitor },
              { onSuccess: () => setPendingConfirm(undefined) },
            );
          }}
        />
      ) : null}
    </QualityPageShell>
  );
}
