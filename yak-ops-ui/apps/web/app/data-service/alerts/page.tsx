import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  PageHeader,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Table,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  acknowledgeAllDataServiceAlertEvents,
  acknowledgeDataServiceAlertEvent,
  getDataServiceAlertUnreadCount,
  listDataServices,
  pageDataServiceAlertEvents,
  type DataServiceAlertEvent,
} from "@/service/data-service";
import { formatApiTime } from "@/utils/time";

import { alertThresholdText, webhookStatusLabel } from "../shared";

const READ_ITEMS: Record<string, string> = {
  ALL: "全部状态",
  UNREAD: "仅未读",
  READ: "仅已读",
};

const WEBHOOK_TONES: Record<string, "success" | "warning" | "danger" | "neutral"> = {
  SENT: "success",
  PENDING: "warning",
  FAILED: "danger",
  SKIPPED: "neutral",
};

export function DataServiceAlertsPage() {
  const queryClient = useQueryClient();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const [apiId, setApiId] = useState("ALL");
  const [readFilter, setReadFilter] = useState("ALL");
  const [pageNo, setPageNo] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [acknowledgingAll, setAcknowledgingAll] = useState(false);

  const apisQuery = useQuery({
    queryKey: ["data-service", scope, "apis", "alerts-filter"],
    queryFn: ({ signal }) => listDataServices({ pageNo: 1, pageSize: 200 }, signal),
    enabled: Boolean(scope),
  });
  const apiItems = {
    ALL: "全部 API",
    ...Object.fromEntries(
      (apisQuery.data?.totalList ?? []).map((api) => [String(api.id), api.name]),
    ),
  };
  const unreadQuery = useQuery({
    queryKey: ["data-service", scope, "alert-unread", "all"],
    queryFn: ({ signal }) => getDataServiceAlertUnreadCount(undefined, signal),
    enabled: Boolean(scope),
  });
  const query = useQuery({
    queryKey: ["data-service", scope, "alert-events", "all", apiId, readFilter, pageNo, pageSize],
    queryFn: ({ signal }) =>
      pageDataServiceAlertEvents(
        {
          apiId: apiId === "ALL" ? undefined : Number(apiId),
          acknowledged: readFilter === "ALL" ? undefined : readFilter === "READ" ? true : false,
          pageNo,
          pageSize,
        },
        signal,
      ),
    enabled: Boolean(scope),
  });

  const refresh = async () => {
    await Promise.all([
      query.refetch(),
      queryClient.invalidateQueries({ queryKey: ["data-service", scope, "alert-unread"] }),
    ]);
  };

  const acknowledge = async (event: DataServiceAlertEvent) => {
    try {
      await acknowledgeDataServiceAlertEvent(event.id);
      toast.success("告警已标记为已读");
      await queryClient.invalidateQueries({
        queryKey: ["data-service", scope, "alert-events"],
      });
      await queryClient.invalidateQueries({ queryKey: ["data-service", scope, "alert-unread"] });
    } catch (error) {
      toast.error((error as Error)?.message || "标记告警已读失败");
    }
  };

  const acknowledgeAll = async () => {
    setAcknowledgingAll(true);
    try {
      const count = await acknowledgeAllDataServiceAlertEvents();
      toast.success(count > 0 ? `已将 ${count} 条告警标记为已读` : "没有未读告警");
      await queryClient.invalidateQueries({
        queryKey: ["data-service", scope, "alert-events"],
      });
      await queryClient.invalidateQueries({ queryKey: ["data-service", scope, "alert-unread"] });
    } catch (error) {
      toast.error((error as Error)?.message || "批量标记告警失败");
    } finally {
      setAcknowledgingAll(false);
    }
  };

  const columns: TableColumns<DataServiceAlertEvent> = [
    {
      key: "createTime",
      title: "触发时间",
      width: 170,
      render: (_v, r) => formatApiTime(r.createTime),
    },
    {
      key: "api",
      title: "API",
      minWidth: 170,
      render: (_v, r) => (
        <div className="min-w-0">
          <Link
            to={`/data-service/${r.apiId}`}
            className="block truncate text-[var(--yak-color-primary)] hover:underline"
          >
            {r.apiName || `API #${r.apiId}`}
          </Link>
          <div className="truncate font-mono text-[11px] text-black/40">{r.apiPath || "-"}</div>
        </div>
      ),
    },
    {
      key: "message",
      title: "告警内容",
      minWidth: 300,
      render: (_v, r) => (
        <div className="min-w-0">
          <div className="text-xs">{r.message}</div>
          <div className="mt-0.5 text-[11px] text-black/40">
            {r.ruleName} · 近 {r.windowMinutes} 分钟 · {r.sampleCount} 次样本
          </div>
        </div>
      ),
    },
    {
      key: "observed",
      title: "观测 / 阈值",
      width: 160,
      render: (_v, r) => (
        <span className="text-xs tabular-nums">
          {alertThresholdText(r.metric, r.observedValue)} /{" "}
          {alertThresholdText(r.metric, r.thresholdValue)}
        </span>
      ),
    },
    {
      key: "webhook",
      title: "Webhook",
      width: 130,
      render: (_v, r) => (
        <div title={r.webhookError ?? undefined}>
          <Badge tone={WEBHOOK_TONES[r.webhookStatus] ?? "neutral"}>
            {webhookStatusLabel(r.webhookStatus)}
          </Badge>
        </div>
      ),
    },
    {
      key: "acknowledged",
      title: "状态",
      width: 90,
      render: (_v, r) =>
        r.acknowledged ? <Badge tone="neutral">已读</Badge> : <Badge tone="warning">未读</Badge>,
    },
    {
      key: "actions",
      title: "操作",
      width: 110,
      render: (_v, r) =>
        r.acknowledged ? (
          <span className="text-xs text-black/35">-</span>
        ) : (
          <Button size="sm" variant="secondary" onClick={() => void acknowledge(r)}>
            标记已读
          </Button>
        ),
    },
  ];

  return (
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader
        title={
          <span className="flex items-center gap-2">
            API 告警
            {unreadQuery.data ? <Badge tone="warning">{unreadQuery.data} 条未读</Badge> : null}
          </span>
        }
        description="数据服务失败率、服务端错误率或耗时达到阈值时生成的站内告警记录"
        bordered
        className="px-6 max-md:px-4"
        extra={
          <>
            {(unreadQuery.data ?? 0) > 0 ? (
              <Button
                size="sm"
                variant="secondary"
                isPending={acknowledgingAll}
                onClick={() => void acknowledgeAll()}
              >
                全部标记已读
              </Button>
            ) : null}
            <Button
              size="sm"
              variant="secondary"
              isPending={query.isFetching}
              onClick={() => void refresh()}
            >
              <RefreshCw size={14} />
              刷新
            </Button>
          </>
        }
      />
      <div className="flex flex-col gap-3 p-6 max-md:p-4">
        <div className="flex flex-wrap items-center gap-2">
          <div className="w-52">
            <Select
              size="small"
              items={apiItems}
              value={apiId}
              onValueChange={(value) => {
                setApiId(String(value));
                setPageNo(1);
              }}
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
          <div className="w-36">
            <Select
              size="small"
              items={READ_ITEMS}
              value={readFilter}
              onValueChange={(value) => {
                setReadFilter(String(value));
                setPageNo(1);
              }}
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {Object.entries(READ_ITEMS).map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{label}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <span className="ml-auto text-xs text-black/45">共 {query.data?.total ?? 0} 条</span>
        </div>
        {query.isError ? (
          <div className="rounded border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
            API 告警加载失败：{(query.error as Error)?.message || "请稍后重试"}
          </div>
        ) : null}
        <Table
          columns={columns}
          dataSource={query.data?.totalList ?? []}
          rowKey="id"
          loading={query.isPending}
          bordered
          emptyText="暂无告警事件"
          pagination={
            query.data
              ? {
                  current: query.data.currentPage,
                  pageSize: query.data.pageSize,
                  total: query.data.total,
                  showSizeChanger: true,
                  onChange: (page, size) => {
                    setPageNo(page);
                    setPageSize(size);
                  },
                }
              : false
          }
        />
      </div>
    </div>
  );
}
