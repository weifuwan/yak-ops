import { useQuery } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  Empty,
  PageHeader,
  SectionCard,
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
import { useMemo, useState, type ReactNode } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";

import { EChart } from "@/app/operations/dashboard/echart";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  getDataServiceConsumer,
  getDataServiceConsumerUsage,
  pageDataServiceLogs,
  type DataServiceConsumerUsageApi,
  type DataServiceConsumerUsageKey,
  type DataServiceInvocationRecord,
} from "@/service/data-service";
import { formatApiTime } from "@/utils/time";

import { CopyButton } from "../../components/copy-button";
import { formatCount, formatPercent, keyExpiryText, keyLastUsedText } from "../../shared";

const RANGE_ITEMS: Record<string, string> = {
  "24h": "近 24 小时",
  "7d": "近 7 天",
  "30d": "近 30 天",
};

const IP_MODES: Record<string, string> = {
  NONE: "不限制",
  ALLOWLIST: "白名单",
  DENYLIST: "黑名单",
};

function InfoField({
  label,
  value,
  action,
}: {
  label: string;
  value: ReactNode;
  action?: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-1 text-xs">
      <span className="text-black/45">{label}</span>
      <div className="flex items-center gap-2 break-all">
        <span className="min-w-0">{value}</span>
        {action}
      </div>
    </div>
  );
}

export function DataServiceConsumerDetailPage() {
  const params = useParams<{ consumerId: string }>();
  const consumerId = Number(params.consumerId);
  const validId = Number.isSafeInteger(consumerId) && consumerId > 0;
  const navigate = useNavigate();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const [range, setRange] = useState<"24h" | "7d" | "30d">("24h");

  const consumerQuery = useQuery({
    queryKey: ["data-service", scope, "consumer", consumerId],
    queryFn: ({ signal }) => getDataServiceConsumer(consumerId, signal),
    enabled: Boolean(scope && validId),
  });
  const usageQuery = useQuery({
    queryKey: ["data-service", scope, "consumer-usage", consumerId, range],
    queryFn: ({ signal }) => getDataServiceConsumerUsage(consumerId, range, signal),
    enabled: Boolean(scope && validId),
  });
  const logsQuery = useQuery({
    queryKey: ["data-service", scope, "consumer-logs", consumerId],
    queryFn: ({ signal }) => pageDataServiceLogs({ consumerId, pageNo: 1, pageSize: 10 }, signal),
    enabled: Boolean(scope && validId),
  });

  const consumer = consumerQuery.data;
  const usage = usageQuery.data;
  const hasCalls = (usage?.totalCalls ?? 0) > 0;

  const trendOption = useMemo(
    () => ({
      animation: true,
      grid: { left: 16, right: 20, top: 36, bottom: 8, containLabel: true },
      legend: {
        top: 0,
        left: 0,
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { color: "#667085", fontSize: 11 },
      },
      tooltip: { trigger: "axis", confine: true },
      xAxis: {
        type: "category",
        boundaryGap: false,
        data: (usage?.trend ?? []).map((point) => point.time),
        axisLine: { lineStyle: { color: "#e4e7ec" } },
        axisLabel: { color: "#667085", fontSize: 11 },
      },
      yAxis: {
        type: "value",
        minInterval: 1,
        splitLine: { lineStyle: { color: "#f2f4f7" } },
        axisLabel: { color: "#667085", fontSize: 11 },
      },
      series: [
        {
          name: "调用",
          type: "line",
          smooth: true,
          symbol: "none",
          data: (usage?.trend ?? []).map((point) => point.calls),
          lineStyle: { width: 2, color: "#315EFB" },
          areaStyle: { color: "rgba(49, 94, 251, 0.1)" },
        },
        {
          name: "成功",
          type: "line",
          smooth: true,
          symbol: "none",
          data: (usage?.trend ?? []).map((point) => point.successCalls),
          lineStyle: { width: 2, color: "#12B886" },
        },
        {
          name: "失败",
          type: "line",
          smooth: true,
          symbol: "none",
          data: (usage?.trend ?? []).map((point) => point.failureCalls),
          lineStyle: { width: 2, color: "#E5484D" },
        },
      ],
    }),
    [usage?.trend],
  );

  const apiColumns: TableColumns<DataServiceConsumerUsageApi> = [
    {
      key: "name",
      title: "API",
      minWidth: 200,
      render: (_v, r) => (
        <div className="min-w-0">
          <Link
            to={`/data-service/${r.apiId}`}
            className="block truncate text-[var(--yak-color-primary)] hover:underline"
          >
            {r.name}
          </Link>
          <div className="truncate font-mono text-[11px] text-black/40">{r.path || "-"}</div>
        </div>
      ),
    },
    {
      key: "calls",
      title: "调用次数",
      width: 110,
      align: "right",
      render: (_v, r) => <span className="tabular-nums">{formatCount(r.calls)}</span>,
    },
    {
      key: "successRate",
      title: "成功率",
      width: 100,
      align: "right",
      render: (_v, r) => <span className="tabular-nums">{formatPercent(r.successRate)}</span>,
    },
    {
      key: "duration",
      title: "平均耗时",
      width: 120,
      align: "right",
      render: (_v, r) => (
        <span className="tabular-nums">{formatCount(r.averageDurationMs)} ms</span>
      ),
    },
  ];

  const keyColumns: TableColumns<DataServiceConsumerUsageKey> = [
    {
      key: "name",
      title: "Key 名称",
      minWidth: 160,
      render: (_v, r) => (
        <div className="min-w-0">
          <div className="flex items-center gap-2">
            <span className="truncate font-medium">{r.name}</span>
            <Badge tone={r.enabled ? "success" : "neutral"}>{r.enabled ? "启用" : "停用"}</Badge>
          </div>
          <div className="truncate font-mono text-[11px] text-black/40">{r.keyPrefix}...</div>
        </div>
      ),
    },
    {
      key: "rate",
      title: "限流",
      width: 120,
      render: (_v, r) => <span className="text-xs">{r.rateLimitPerMinute} 次/分钟</span>,
    },
    {
      key: "expires",
      title: "到期时间",
      width: 170,
      render: (_v, r) => <span className="text-xs">{keyExpiryText(r.expiresAt)}</span>,
    },
    {
      key: "lastUsed",
      title: "最近使用",
      width: 170,
      render: (_v, r) => <span className="text-xs">{keyLastUsedText(r.lastUsedAt)}</span>,
    },
    {
      key: "calls",
      title: "区间调用",
      width: 110,
      align: "right",
      render: (_v, r) => <span className="tabular-nums">{formatCount(r.calls)}</span>,
    },
  ];

  const logColumns: TableColumns<DataServiceInvocationRecord> = [
    {
      key: "time",
      title: "时间",
      width: 170,
      render: (_v, r) => formatApiTime(r.createTime),
    },
    {
      key: "requestId",
      title: "Request ID",
      width: 150,
      render: (_v, r) => (
        <span className="block truncate font-mono text-xs" title={r.requestId ?? undefined}>
          {r.requestId || "-"}
        </span>
      ),
    },
    {
      key: "api",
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
      key: "status",
      title: "结果",
      width: 110,
      render: (_v, r) => (
        <Badge tone={r.success ? "success" : "danger"}>
          {r.success ? "成功" : `失败 ${r.httpStatus ?? ""}`}
        </Badge>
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
      width: 80,
      align: "right",
      render: (_v, r) => formatCount(r.rowCount),
    },
  ];

  if (!validId) {
    return (
      <div className="flex flex-col gap-3 p-6">
        <div className="text-sm text-red-600">调用方 ID 无效</div>
        <Button size="sm" variant="secondary" onClick={() => navigate("/data-service/access")}>
          返回 API 调用
        </Button>
      </div>
    );
  }

  if (consumerQuery.isPending) {
    return <div className="p-6 text-sm text-black/50">加载中...</div>;
  }
  if (consumerQuery.isError || !consumer) {
    return (
      <div className="flex flex-col gap-3 p-6">
        <div className="text-sm text-red-600">调用方加载失败</div>
        <Button size="sm" variant="secondary" onClick={() => navigate("/data-service/access")}>
          返回 API 调用
        </Button>
      </div>
    );
  }

  const usageError = usageQuery.isError ? (usageQuery.error as Error)?.message : undefined;

  return (
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader
        title={
          <span className="flex flex-wrap items-center gap-2">
            {consumer.name}
            <Badge tone={consumer.enabled ? "success" : "neutral"}>
              {consumer.enabled ? "启用" : "停用"}
            </Badge>
          </span>
        }
        description={consumer.description || `调用方 #${consumer.id}`}
        bordered
        className="px-6 max-md:px-4"
        extra={
          <>
            <Button
              size="sm"
              variant="secondary"
              onClick={() => navigate(`/data-service/access?consumerId=${consumer.id}`)}
            >
              返回调用方列表
            </Button>
            <Button
              size="sm"
              variant="secondary"
              isPending={consumerQuery.isFetching || usageQuery.isFetching || logsQuery.isFetching}
              onClick={() => {
                void consumerQuery.refetch();
                void usageQuery.refetch();
                void logsQuery.refetch();
              }}
            >
              <RefreshCw size={14} />
              刷新
            </Button>
            <Button
              size="sm"
              variant="primary"
              onClick={() => navigate(`/data-service/access?consumerId=${consumer.id}`)}
            >
              管理 Key 与授权
            </Button>
          </>
        }
      />
      <div className="flex flex-col gap-4 p-6 max-md:p-4">
        <SectionCard title="调用方信息">
          <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
            <InfoField
              label="调用方 ID"
              value={`#${consumer.id}`}
              action={
                <CopyButton
                  text={String(consumer.id)}
                  isIconOnly
                  title="复制调用方 ID"
                  successMessage="调用方 ID 已复制"
                />
              }
            />
            <InfoField label="默认限流" value={`${consumer.defaultRateLimitPerMinute} 次/分钟`} />
            <InfoField
              label="API 授权"
              value={consumer.accessScope === "ALL" ? "全部 API" : `${consumer.apiCount} 个 API`}
            />
            <InfoField
              label="API Key"
              value={`${consumer.activeKeyCount} 个可用 / 共 ${consumer.keyCount} 个`}
            />
            <InfoField
              label="IP 访问策略"
              value={`${IP_MODES[consumer.ipAccessMode] ?? consumer.ipAccessMode}（${consumer.ipRuleCount} 条规则）`}
            />
            <InfoField
              label="更新时间"
              value={consumer.updateTime ? formatApiTime(consumer.updateTime) : "-"}
            />
          </div>
        </SectionCard>

        <SectionCard title="调用用量">
          {usageError ? (
            <Alert className="mb-3">
              <span>调用用量加载失败：{usageError}</span>
            </Alert>
          ) : null}
          <div className="mb-3 flex flex-wrap items-center gap-3">
            <div className="w-36">
              <Select
                size="small"
                items={RANGE_ITEMS}
                value={range}
                onValueChange={(value) => setRange(value as "24h" | "7d" | "30d")}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {Object.entries(RANGE_ITEMS).map(([value, label]) => (
                    <SelectItem key={value} value={value}>
                      <SelectItemText>{label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <span className="text-xs text-black/45">
              {usage?.startTime
                ? `${formatApiTime(usage.startTime)} ~ ${formatApiTime(usage.endTime)}`
                : ""}
            </span>
          </div>
          <div className="mb-4 grid grid-cols-2 gap-3 lg:grid-cols-5">
            <div className="rounded-lg border border-[var(--yak-components-panel-border)] p-4">
              <div className="text-xs text-black/45">总调用</div>
              <div className="mt-1 text-2xl font-semibold tabular-nums">
                {formatCount(usage?.totalCalls)}
              </div>
            </div>
            <div className="rounded-lg border border-[var(--yak-components-panel-border)] p-4">
              <div className="text-xs text-black/45">成功率</div>
              <div className="mt-1 text-2xl font-semibold tabular-nums">
                {formatPercent(usage?.successRate)}
              </div>
            </div>
            <div className="rounded-lg border border-[var(--yak-components-panel-border)] p-4">
              <div className="text-xs text-black/45">失败调用</div>
              <div className="mt-1 text-2xl font-semibold tabular-nums">
                {formatCount(usage?.failureCalls)}
              </div>
            </div>
            <div className="rounded-lg border border-[var(--yak-components-panel-border)] p-4">
              <div className="text-xs text-black/45">平均耗时</div>
              <div className="mt-1 text-2xl font-semibold tabular-nums">
                {formatCount(usage?.averageDurationMs)} ms
              </div>
            </div>
            <div className="rounded-lg border border-[var(--yak-components-panel-border)] p-4">
              <div className="text-xs text-black/45">返回行数</div>
              <div className="mt-1 text-2xl font-semibold tabular-nums">
                {formatCount(usage?.totalRows)}
              </div>
            </div>
          </div>
          {!hasCalls && !usageQuery.isPending ? (
            <Empty
              title="暂无调用数据"
              description="当前时间范围内该调用方没有调用记录"
              className="min-h-40"
            />
          ) : (
            <EChart option={trendOption} className="h-56" ariaLabel="消费方调用趋势图" />
          )}
        </SectionCard>

        <SectionCard title="API 用量">
          <Table
            columns={apiColumns}
            dataSource={usage?.topApis ?? []}
            rowKey="apiId"
            loading={usageQuery.isPending}
            bordered
            pagination={false}
            emptyText="当前时间范围内没有调用该调用方的 API"
          />
        </SectionCard>

        <SectionCard title="API Key 用量">
          <Table
            columns={keyColumns}
            dataSource={usage?.keys ?? []}
            rowKey="keyId"
            loading={usageQuery.isPending}
            bordered
            pagination={false}
            emptyText="该调用方尚未创建 API Key"
          />
        </SectionCard>

        <SectionCard title="最近调用">
          <div className="mb-2 flex justify-end">
            <Link to={`/data-service/logs?consumerId=${consumer.id}`}>
              <Button size="sm" variant="secondary">
                查看全部调用记录
              </Button>
            </Link>
          </div>
          <Table
            columns={logColumns}
            dataSource={logsQuery.data?.totalList ?? []}
            rowKey="id"
            loading={logsQuery.isPending}
            bordered
            pagination={false}
            emptyText="暂无调用记录"
          />
        </SectionCard>
      </div>
    </div>
  );
}
