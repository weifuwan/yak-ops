import { useQuery } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Input,
  Modal,
  PageHeader,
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
import { RefreshCw } from "lucide-react";
import { useState, type ReactNode } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  listDataServices,
  pageDataServiceLogs,
  type DataServiceInvocationRecord,
} from "@/service/data-service";
import { formatApiTime } from "@/utils/time";

import { CopyButton } from "../components/copy-button";
import { callerTypeLabel, formatCount } from "../shared";

const RESULT_ITEMS: Record<string, string> = {
  ALL: "全部结果",
  SUCCESS: "仅成功",
  FAILURE: "仅失败",
};

const CALLER_ITEMS: Record<string, string> = {
  ALL: "全部调用方",
  PUBLIC: "公网调用",
  API_KEY: "API Key",
  CONSOLE: "控制台调试",
};

function formatJson(value?: string | null): string {
  if (!value) return "-";
  try {
    return JSON.stringify(JSON.parse(value), null, 2);
  } catch {
    return value;
  }
}

function formatDateOnly(date: Date): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

export function DataServiceLogsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const consumerFilter = searchParams.get("consumerId") ?? "";
  const keyword = searchParams.get("keyword") ?? "";
  const apiId = searchParams.get("apiId") ?? "ALL";
  const resultFilter = searchParams.get("result") ?? "ALL";
  const callerFilter = searchParams.get("caller") ?? "ALL";
  const startDate = searchParams.get("startDate") ?? "";
  const endDate = searchParams.get("endDate") ?? "";
  const pageNo = Math.max(1, Number(searchParams.get("pageNo") ?? "1") || 1);
  const pageSize = Math.max(1, Number(searchParams.get("pageSize") ?? "20") || 20);
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const [detail, setDetail] = useState<DataServiceInvocationRecord>();

  const updateParams = (patch: Record<string, string | undefined>, resetPage = true) => {
    setSearchParams(
      (current) => {
        const next = new URLSearchParams(current);
        for (const [key, value] of Object.entries(patch)) {
          if (!value || value === "ALL") next.delete(key);
          else next.set(key, value);
        }
        if (resetPage) next.delete("pageNo");
        return next;
      },
      { replace: true },
    );
  };

  const setDateRange = (days: number | null) => {
    if (days == null) {
      updateParams({ startDate: undefined, endDate: undefined });
      return;
    }
    const end = new Date();
    const start = new Date();
    start.setDate(start.getDate() - days + 1);
    updateParams({ startDate: formatDateOnly(start), endDate: formatDateOnly(end) });
  };

  const apisQuery = useQuery({
    queryKey: ["data-service", scope, "apis", "logs-filter"],
    queryFn: ({ signal }) => listDataServices({ pageNo: 1, pageSize: 200 }, signal),
    enabled: Boolean(scope),
  });
  const apiItems = {
    ALL: "全部 API",
    ...Object.fromEntries(
      (apisQuery.data?.totalList ?? []).map((api) => [String(api.id), api.name]),
    ),
  };

  const query = useQuery({
    queryKey: [
      "data-service",
      scope,
      "logs",
      "page",
      keyword,
      apiId,
      consumerFilter,
      resultFilter,
      callerFilter,
      startDate,
      endDate,
      pageNo,
      pageSize,
    ],
    queryFn: ({ signal }) =>
      pageDataServiceLogs(
        {
          keyword: keyword.trim() || undefined,
          apiId: apiId === "ALL" ? undefined : Number(apiId),
          consumerId: consumerFilter ? Number(consumerFilter) : undefined,
          success: resultFilter === "ALL" ? undefined : resultFilter === "SUCCESS",
          callerType: callerFilter === "ALL" ? undefined : callerFilter,
          startDate: startDate || undefined,
          endDate: endDate || undefined,
          pageNo,
          pageSize,
        },
        signal,
      ),
    enabled: Boolean(scope),
  });

  const reset = () => {
    setSearchParams(new URLSearchParams(), { replace: true });
  };

  const columns: TableColumns<DataServiceInvocationRecord> = [
    {
      key: "time",
      title: "时间",
      width: 165,
      render: (_v, r) => formatApiTime(r.createTime),
    },
    {
      key: "requestId",
      title: "Request ID",
      width: 190,
      render: (_v, r) =>
        r.requestId ? (
          <div className="flex items-center gap-1">
            <span className="block min-w-0 flex-1 truncate font-mono text-xs" title={r.requestId}>
              {r.requestId}
            </span>
            <CopyButton
              text={r.requestId}
              isIconOnly
              variant="ghost"
              title="复制 Request ID"
              successMessage="Request ID 已复制"
            />
          </div>
        ) : (
          "-"
        ),
    },
    {
      key: "service",
      title: "API",
      minWidth: 180,
      render: (_v, r) => (
        <div className="min-w-0">
          <Link
            to={`/data-service/${r.apiId}`}
            className="block truncate text-[var(--yak-color-primary)] hover:underline"
          >
            {r.serviceName}
          </Link>
          <div className="truncate font-mono text-[11px] text-black/40">{r.servicePath}</div>
        </div>
      ),
    },
    {
      key: "caller",
      title: "调用方",
      width: 140,
      render: (_v, r) => callerTypeLabel(r.callerType, r.apiKeyName),
    },
    {
      key: "status",
      title: "结果",
      width: 80,
      render: (_v, r) => (
        <Badge tone={r.success ? "success" : "danger"}>{r.success ? "成功" : "失败"}</Badge>
      ),
    },
    {
      key: "duration",
      title: "耗时",
      width: 95,
      align: "right",
      render: (_v, r) => `${formatCount(r.durationMs)} ms`,
    },
    {
      key: "rows",
      title: "行数",
      width: 70,
      align: "right",
      render: (_v, r) => formatCount(r.rowCount),
    },
    {
      key: "params",
      title: "参数",
      minWidth: 180,
      render: (_v, r) => (
        <span
          className="block max-w-60 truncate font-mono text-xs"
          title={r.paramsJson ?? undefined}
        >
          {r.paramsJson || "-"}
        </span>
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: 80,
      render: (_v, r) => (
        <Button size="sm" variant="secondary" onClick={() => setDetail(r)}>
          详情
        </Button>
      ),
    },
  ];

  return (
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader
        title="调用记录"
        description="支持按 Request ID、API、调用方、结果与日期筛选的脱敏调用审计记录（异步落库，约 1 秒延迟）"
        bordered
        className="px-6 max-md:px-4"
        extra={
          <Button
            size="sm"
            variant="secondary"
            isPending={query.isFetching}
            onClick={() => void query.refetch()}
          >
            <RefreshCw size={14} />
            刷新
          </Button>
        }
      />
      <div className="flex flex-col gap-3 p-6 max-md:p-4">
        <div className="flex flex-wrap items-center gap-2">
          <div className="w-64 max-w-full">
            <Input
              size="small"
              variant="outlined"
              placeholder="Request ID / API / 路径 / 调用方"
              value={keyword}
              onChange={(event) => updateParams({ keyword: event.target.value })}
            />
          </div>
          <div className="w-44">
            <Select
              size="small"
              items={apiItems}
              value={apiId}
              onValueChange={(value) => updateParams({ apiId: String(value) })}
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="ALL">
                  <SelectItemText>全部 API</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
                {(apisQuery.data?.totalList ?? []).map((api) => (
                  <SelectItem key={api.id} value={String(api.id)}>
                    <SelectItemText>{api.name}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="w-28">
            <Select
              size="small"
              items={RESULT_ITEMS}
              value={resultFilter}
              onValueChange={(value) => updateParams({ result: String(value) })}
            >
              <SelectTrigger variant="outlined">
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
          <div className="w-32">
            <Select
              size="small"
              items={CALLER_ITEMS}
              value={callerFilter}
              onValueChange={(value) => updateParams({ caller: String(value) })}
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {Object.entries(CALLER_ITEMS).map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{label}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="flex items-center gap-1 text-xs text-black/50">
            <span>开始</span>
            <div className="w-36">
              <Input
                size="small"
                variant="outlined"
                type="date"
                value={startDate}
                onChange={(event) => updateParams({ startDate: event.target.value })}
              />
            </div>
          </div>
          <div className="flex items-center gap-1 text-xs text-black/50">
            <span>结束</span>
            <div className="w-36">
              <Input
                size="small"
                variant="outlined"
                type="date"
                value={endDate}
                onChange={(event) => updateParams({ endDate: event.target.value })}
              />
            </div>
          </div>
          <div className="flex items-center gap-1">
            <Button size="sm" variant="ghost" onClick={() => setDateRange(7)}>
              近 7 天
            </Button>
            <Button size="sm" variant="ghost" onClick={() => setDateRange(30)}>
              近 30 天
            </Button>
            {startDate || endDate ? (
              <Button size="sm" variant="ghost" onClick={() => setDateRange(null)}>
                清除日期
              </Button>
            ) : null}
          </div>
          <Button size="sm" variant="secondary" onClick={reset}>
            重置筛选
          </Button>
          {consumerFilter ? (
            <>
              <Badge tone="warning">仅消费方 #{consumerFilter}</Badge>
              <Button
                size="sm"
                variant="secondary"
                onClick={() => updateParams({ consumerId: undefined })}
              >
                清除消费方筛选
              </Button>
            </>
          ) : null}
          <span className="ml-auto text-xs text-black/45">
            共 {formatCount(query.data?.total)} 条
          </span>
        </div>
        {query.isError ? (
          <div className="rounded border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
            调用记录加载失败：{(query.error as Error)?.message || "请稍后重试"}
          </div>
        ) : null}
        <Table
          columns={columns}
          dataSource={query.data?.totalList ?? []}
          rowKey="id"
          loading={query.isPending}
          bordered
          emptyText="暂无符合条件的调用记录"
          pagination={
            query.data
              ? {
                  current: query.data.currentPage,
                  pageSize: query.data.pageSize,
                  total: query.data.total,
                  showSizeChanger: true,
                  onChange: (page, size) => {
                    updateParams(
                      {
                        pageNo: String(page),
                        pageSize: size === pageSize ? undefined : String(size),
                      },
                      false,
                    );
                  },
                }
              : false
          }
        />
      </div>

      <Modal
        open={Boolean(detail)}
        onClose={() => setDetail(undefined)}
        title="调用详情"
        footer={
          <div className="flex justify-end">
            <Button size="sm" variant="primary" onClick={() => setDetail(undefined)}>
              关闭
            </Button>
          </div>
        }
      >
        {detail ? (
          <div className="flex flex-col gap-3 text-xs">
            <div className="grid grid-cols-1 gap-2 md:grid-cols-2">
              <DetailField label="时间" value={formatApiTime(detail.createTime)} />
              <DetailField
                label="Request ID"
                value={detail.requestId || "-"}
                mono
                action={
                  detail.requestId ? (
                    <CopyButton
                      text={detail.requestId}
                      isIconOnly
                      title="复制 Request ID"
                      successMessage="Request ID 已复制"
                    />
                  ) : undefined
                }
              />
              <DetailField label="API" value={`${detail.serviceName}（#${detail.apiId}）`} />
              <DetailField label="路径" value={detail.servicePath} mono />
              <DetailField
                label="调用方"
                value={callerTypeLabel(detail.callerType, detail.apiKeyName)}
              />
              <DetailField label="API Key" value={detail.apiKeyName || "-"} />
              <DetailField label="来源 IP" value={detail.clientIp || "-"} mono />
              <DetailField label="结果" value={detail.success ? "成功" : "失败"} />
              <DetailField
                label="HTTP 状态"
                value={detail.httpStatus != null ? String(detail.httpStatus) : "-"}
              />
              <DetailField label="错误码" value={detail.errorCode || "-"} />
              <DetailField label="耗时" value={`${formatCount(detail.durationMs)} ms`} />
              <DetailField label="返回行数" value={formatCount(detail.rowCount)} />
            </div>
            <div>
              <div className="mb-1 text-black/45">脱敏参数</div>
              <pre className="max-h-56 overflow-auto rounded bg-black/5 p-3 text-xs">
                {formatJson(detail.paramsJson)}
              </pre>
            </div>
            {detail.errorMessage ? (
              <div>
                <div className="mb-1 text-black/45">错误信息</div>
                <pre className="max-h-40 overflow-auto whitespace-pre-wrap break-all rounded bg-red-50 p-3 text-xs text-red-700">
                  {detail.errorMessage}
                </pre>
              </div>
            ) : null}
          </div>
        ) : null}
      </Modal>
    </div>
  );
}

function DetailField({
  label,
  value,
  mono,
  action,
}: {
  label: string;
  value: string;
  mono?: boolean;
  action?: ReactNode;
}) {
  return (
    <div className="flex items-start gap-2">
      <span className="w-20 shrink-0 text-black/45">{label}</span>
      <span className={mono ? "min-w-0 flex-1 break-all font-mono" : "min-w-0 flex-1 break-all"}>
        {value}
      </span>
      {action ? <span className="shrink-0">{action}</span> : null}
    </div>
  );
}
