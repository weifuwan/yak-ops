import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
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
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { MoreHorizontal, Plus, RefreshCw } from "lucide-react";
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  deleteDataService,
  listDataServiceDirectories,
  listDataServices,
  setDataServiceEnabled,
  type DataServiceApi,
} from "@/service/data-service";
import { copyTextToClipboard } from "@/utils/clipboard";
import { formatApiTime } from "@/utils/time";

import {
  authModeLabel,
  buildCurlCommand,
  buildRuntimeUrl,
  formatCount,
  visibilityLabel,
} from "./shared";
import { useDataSources } from "./use-data-sources";

const STATUS_ITEMS: Record<string, string> = {
  ALL: "全部状态",
  ENABLED: "运行中",
  DISABLED: "已停用",
};

const AUTH_ITEMS: Record<string, string> = {
  ALL: "全部鉴权",
  NONE: "无需鉴权",
  API_KEY: "API Key",
};

export function DataServiceMarketplacePage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const { names: dataSourceNames } = useDataSources(scope);
  const [keyword, setKeyword] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [authFilter, setAuthFilter] = useState("ALL");
  const [directoryFilter, setDirectoryFilter] = useState("ALL");
  const [pageNo, setPageNo] = useState(1);
  const [pendingDelete, setPendingDelete] = useState<DataServiceApi>();
  const [pendingOffline, setPendingOffline] = useState<DataServiceApi>();
  const [busyId, setBusyId] = useState<number>();

  const directoriesQuery = useQuery({
    queryKey: ["data-service", scope, "directories"],
    queryFn: ({ signal }) => listDataServiceDirectories(signal),
    enabled: Boolean(scope),
  });
  const directories = directoriesQuery.data ?? [];
  const directoryItems = {
    ALL: "全部分类",
    ...Object.fromEntries(directories.map((directory) => [directory, directory])),
  };

  const queryKey = [
    "data-service",
    scope,
    "apis",
    keyword,
    statusFilter,
    authFilter,
    directoryFilter,
    pageNo,
  ] as const;
  const query = useQuery({
    queryKey,
    queryFn: ({ signal }) =>
      listDataServices(
        {
          keyword: keyword.trim() || undefined,
          enabled: statusFilter === "ALL" ? undefined : statusFilter === "ENABLED",
          authMode: authFilter === "ALL" ? undefined : authFilter,
          directory: directoryFilter === "ALL" ? undefined : directoryFilter,
          pageNo,
          pageSize: 20,
        },
        signal,
      ),
    enabled: Boolean(scope),
  });

  const refresh = async () => {
    await queryClient.invalidateQueries({ queryKey: ["data-service", scope] });
  };

  const toggleEnabled = async (api: DataServiceApi) => {
    if (api.enabled) {
      setPendingOffline(api);
      return;
    }
    await performToggle(api);
  };

  const performToggle = async (api: DataServiceApi) => {
    setBusyId(api.id);
    try {
      await setDataServiceEnabled(api.id, !api.enabled);
      toast.success(
        api.enabled ? "API 已下线" : api.publishedVersionNo ? "API 已重新上线" : "草稿已发布并上线",
      );
      await refresh();
    } finally {
      setBusyId(undefined);
    }
  };

  const confirmOffline = async () => {
    if (!pendingOffline) return;
    const target = pendingOffline;
    setPendingOffline(undefined);
    await performToggle(target);
  };

  const confirmDelete = async () => {
    if (!pendingDelete) return;
    setBusyId(pendingDelete.id);
    try {
      await deleteDataService(pendingDelete.id);
      toast.success("API 已删除");
      setPendingDelete(undefined);
      await refresh();
    } finally {
      setBusyId(undefined);
    }
  };

  const copyText = async (text: string, message: string) => {
    try {
      await copyTextToClipboard(text);
      toast.success(message);
    } catch {
      toast.error("复制失败，请检查浏览器剪贴板权限");
    }
  };

  const copyRuntimeUrl = (api: DataServiceApi) =>
    copyText(buildRuntimeUrl(api.runtimePath), "调用地址已复制");

  const copyCurl = (api: DataServiceApi) =>
    copyText(
      buildCurlCommand(
        buildRuntimeUrl(api.runtimePath),
        api.parameterNames,
        api.authMode,
        api.paginationEnabled,
      ),
      "cURL 已复制",
    );

  const columns: TableColumns<DataServiceApi> = [
    { key: "id", title: "API ID", width: 86, render: (_value, record) => record.id },
    {
      key: "name",
      title: "API 名称 / 路径",
      minWidth: 220,
      render: (_value, record) => (
        <div className="min-w-0">
          <Link
            to={`/data-service/${record.id}`}
            className="block truncate text-sm font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.name}
          </Link>
          <div className="truncate font-mono text-xs text-[var(--yak-components-muted-text)]">
            {record.path}
          </div>
          {record.directory ? (
            <div className="truncate text-[11px] text-black/40">分类：{record.directory}</div>
          ) : null}
        </div>
      ),
    },
    {
      key: "status",
      title: "状态",
      width: 110,
      render: (_value, record) => (
        <div className="flex flex-col items-start gap-1">
          <Badge
            tone={record.enabled ? "success" : record.publishedVersionNo ? "warning" : "neutral"}
          >
            {record.enabled ? "运行中" : record.publishedVersionNo ? "已下线" : "草稿未发布"}
          </Badge>
          {record.draftDirty ? (
            <span className="text-[11px] text-amber-700">有未发布修改</span>
          ) : null}
        </div>
      ),
    },
    {
      key: "version",
      title: "版本",
      width: 80,
      render: (_value, record) =>
        record.publishedVersionNo ? `V${record.publishedVersionNo}` : "-",
    },
    {
      key: "auth",
      title: "鉴权",
      width: 100,
      render: (_value, record) => (
        <Badge tone={record.authMode === "API_KEY" ? "warning" : "neutral"}>
          {authModeLabel(record.authMode)}
        </Badge>
      ),
    },
    {
      key: "dataSource",
      title: "数据源",
      minWidth: 150,
      render: (_value, record) => {
        const name = dataSourceNames.get(record.dataSourceId);
        return <span className="block truncate">{name ?? `数据源 #${record.dataSourceId}`}</span>;
      },
    },
    {
      key: "tags",
      title: "标签",
      minWidth: 150,
      render: (_value, record) =>
        record.tags && record.tags.length > 0 ? (
          <div className="flex flex-wrap gap-1">
            {record.tags.map((tag) => (
              <Badge key={tag} tone="neutral">
                {tag}
              </Badge>
            ))}
          </div>
        ) : (
          "-"
        ),
    },
    {
      key: "owner",
      title: "负责人 / 可见范围",
      width: 160,
      render: (_value, record) => (
        <div className="flex flex-col items-start gap-1">
          <span className="truncate text-xs">{record.owner || "未指定"}</span>
          <Badge tone={record.visibility === "PRIVATE" ? "warning" : "neutral"}>
            {visibilityLabel(record.visibility)}
          </Badge>
        </div>
      ),
    },
    {
      key: "updateTime",
      title: "更新时间",
      width: 170,
      render: (_value, record) => formatApiTime(record.updateTime),
    },
    {
      key: "actions",
      title: "操作",
      width: 230,
      fixed: "right",
      align: "center",
      render: (_value, record) => (
        <div className="flex items-center justify-center gap-0.5 whitespace-nowrap">
          <Button size="sm" variant="ghost" onClick={() => navigate(`/data-service/${record.id}`)}>
            详情
          </Button>
          <Button
            size="sm"
            variant="ghost"
            isDisabled={record.enabled}
            title={record.enabled ? "请先下线后再编辑" : undefined}
            onClick={() => navigate(`/data-service/${record.id}/edit`)}
          >
            编辑
          </Button>
          <Button
            size="sm"
            variant="ghost"
            isPending={busyId === record.id}
            onClick={() => void toggleEnabled(record)}
          >
            {record.enabled ? "下线" : record.publishedVersionNo ? "重新上线" : "发布草稿"}
          </Button>
          <DropdownMenu>
            <DropdownMenuTrigger
              aria-label={`更多操作：${record.name}`}
              title="更多操作"
              className="button button--ghost button--sm button--icon-only cursor-pointer"
            >
              <MoreHorizontal size={14} />
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end">
              <DropdownMenuItem onClick={() => navigate(`/data-service/debug?apiId=${record.id}`)}>
                调试
              </DropdownMenuItem>
              <DropdownMenuItem onClick={() => void copyRuntimeUrl(record)}>
                复制调用地址
              </DropdownMenuItem>
              <DropdownMenuItem onClick={() => void copyCurl(record)}>复制 cURL</DropdownMenuItem>
              <DropdownMenuSeparator />
              <DropdownMenuItem
                tone="danger"
                disabled={record.enabled}
                title={record.enabled ? "请先下线后再删除" : undefined}
                onClick={() => {
                  if (record.enabled) {
                    toast.error("请先下线后再删除");
                    return;
                  }
                  setPendingDelete(record);
                }}
              >
                {record.enabled ? "删除（需先下线）" : "删除"}
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      ),
    },
  ];

  return (
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader
        title="API 管理"
        bordered
        className="px-6 max-md:px-4"
        extra={
          <Button size="sm" variant="primary" onClick={() => navigate("/data-service/new")}>
            <Plus size={14} />
            新建 API
          </Button>
        }
      />
      <div className="flex min-h-0 flex-1 flex-col gap-3 p-6 max-md:p-4">
        <div className="flex flex-wrap items-center gap-2">
          <div className="w-[280px] max-w-full">
            <Input
              size="small"
              variant="outlined"
              placeholder="搜索名称或路径"
              value={keyword}
              onChange={(event) => {
                setKeyword(event.target.value);
                setPageNo(1);
              }}
            />
          </div>
          <div className="w-36">
            <Select
              size="small"
              items={STATUS_ITEMS}
              value={statusFilter}
              onValueChange={(value) => {
                setStatusFilter(String(value));
                setPageNo(1);
              }}
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {Object.entries(STATUS_ITEMS).map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{label}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="w-36">
            <Select
              size="small"
              items={AUTH_ITEMS}
              value={authFilter}
              onValueChange={(value) => {
                setAuthFilter(String(value));
                setPageNo(1);
              }}
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {Object.entries(AUTH_ITEMS).map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{label}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="w-44">
            <Select
              size="small"
              items={directoryItems}
              value={directoryFilter}
              onValueChange={(value) => {
                setDirectoryFilter(String(value));
                setPageNo(1);
              }}
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="ALL">
                  <SelectItemText>全部分类</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
                {directories.map((directory) => (
                  <SelectItem key={directory} value={directory}>
                    <SelectItemText>{directory}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <Button
            size="sm"
            variant="secondary"
            isPending={query.isFetching}
            onClick={() => void query.refetch()}
          >
            <RefreshCw size={14} />
            刷新
          </Button>
          <span className="ml-auto text-xs text-black/45">
            共 {formatCount(query.data?.total)} 个 API
          </span>
        </div>
        {query.isError ? (
          <div className="rounded border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
            加载失败，请稍后重试。
          </div>
        ) : null}
        <Table
          columns={columns}
          scroll={{ x: 1360 }}
          dataSource={query.data?.totalList ?? []}
          rowKey="id"
          loading={query.isPending}
          bordered
          emptyText="暂无 API，点击右上角「新建 API」开始"
          pagination={
            query.data
              ? {
                  current: query.data.currentPage,
                  pageSize: query.data.pageSize,
                  total: query.data.total,
                  onChange: (page) => setPageNo(page),
                }
              : false
          }
        />
      </div>
      <Modal
        open={Boolean(pendingDelete)}
        onClose={() => setPendingDelete(undefined)}
        title="删除 API"
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setPendingDelete(undefined)}>
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              isPending={busyId === pendingDelete?.id}
              onClick={() => void confirmDelete()}
            >
              删除
            </Button>
          </div>
        }
      >
        <p className="text-sm">
          确认删除「{pendingDelete?.name}」？删除后不可恢复，其 API Key、IP
          访问策略、文档和调用方授权也会一并清理。
        </p>
      </Modal>
      <Modal
        open={Boolean(pendingOffline)}
        onClose={() => setPendingOffline(undefined)}
        title="下线 API"
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setPendingOffline(undefined)}>
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              isPending={busyId === pendingOffline?.id}
              onClick={() => void confirmOffline()}
            >
              确认下线
            </Button>
          </div>
        }
      >
        <p className="text-sm">
          下线「{pendingOffline?.name}」后线上调用将立即中断，调用方会收到
          404，历史调用记录不受影响。
        </p>
      </Modal>
    </div>
  );
}
