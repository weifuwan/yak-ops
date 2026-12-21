import { durationText } from "@/utils/time";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useNavigate } from "react-router-dom";
import {
  Button,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Table,
  Switch,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";

import { useWorkspace } from "@/hooks/use-workspace";
import { ExecutionStatusIndicator } from "@/app/components/execution-status-indicator";
import {
  listDataSyncInstances,
  operateDataSyncInstance,
  type DataSyncInstanceAction,
  type DataSyncInstanceStatus,
  type DataSyncInstanceSummary,
  type DataSyncType,
} from "@/service/data-sync";
import { OperationsPageShell } from "../components/operations-page-shell";
import {
  InstanceActionConfirmDialog,
  dataSyncInstanceActionLabel,
} from "../../data-sync/components/instance-action-dialog";
import { OperationsTableActions } from "../components/table-actions";
import {
  ACTIVE_INSTANCE_STATES,
  INSTANCE_STATUS_ITEMS,
  instanceStatusText,
  triggerText,
} from "../presentation";

const PAGE_SIZE = 20;

function OperationsDataSyncInstancesPage({ syncType }: { syncType: DataSyncType }) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { currentWorkspace } = useWorkspace();
  const scope = currentWorkspace?.id ?? "";
  const [status, setStatus] = useState<DataSyncInstanceStatus | "ALL">("ALL");
  const [pageNo, setPageNo] = useState(1);
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [confirmAction, setConfirmAction] = useState<{
    instance: DataSyncInstanceSummary;
    action: DataSyncInstanceAction;
  }>();

  const refreshSeconds = syncType === "REALTIME" ? 3 : 5;
  const query = useQuery({
    queryKey: ["operations", "data-sync-instances", scope, syncType, pageNo, status],
    queryFn: () =>
      listDataSyncInstances({
        pageNo,
        pageSize: PAGE_SIZE,
        syncType,
        status: status === "ALL" ? undefined : status,
      }),
    enabled: Boolean(scope),
    refetchInterval: autoRefresh ? refreshSeconds * 1000 : false,
  });

  const actionMutation = useMutation({
    mutationFn: ({ instanceId, action, savepoint }: {
      instanceId: string;
      action: DataSyncInstanceAction;
      savepoint?: boolean;
    }) => operateDataSyncInstance(instanceId, action, savepoint),
    onSuccess: async (result, variables) => {
      setConfirmAction(undefined);
      if (variables.action === "STOP" && syncType === "REALTIME") {
        toast.success(variables.savepoint === false
          ? "停止请求已提交，未生成新的 Savepoint"
          : "实时任务已停止，Savepoint 已保存");
      } else if (variables.action === "STOP") {
        toast.success("停止请求已提交");
      } else if (result.newWorkflowInstanceId) {
        toast.success(
          `${dataSyncInstanceActionLabel(syncType, variables.action)}请求已提交，新工作流实例 #${result.newWorkflowInstanceId}`,
        );
      } else {
        toast.success(`${dataSyncInstanceActionLabel(syncType, variables.action)}请求已提交`);
      }
      await queryClient.invalidateQueries({ queryKey: ["operations", "data-sync-instances"] });
    },
    onError: async (error) => {
      toast.error(error instanceof Error ? error.message : "实例操作失败，请刷新状态后重试");
      await queryClient.invalidateQueries({ queryKey: ["operations", "data-sync-instances"] });
    },
  });

  const columns: TableColumns<DataSyncInstanceSummary> = [
    {
      key: "task",
      title: "任务 / 实例",
      width: "30%",
      render: (_v, r) => (
        <div className="flex min-w-0 flex-col gap-1">
          <Link
            to={`/operations/${syncType === "REALTIME" ? "realtime" : "offline"}/tasks?keyword=${encodeURIComponent(r.taskName || String(r.taskId))}`}
            className="truncate text-sm font-medium text-[var(--yak-color-primary)] hover:underline"
            title={r.taskName || `同步任务 #${r.taskId}`}
          >
            {r.taskName || `同步任务 #${r.taskId}`}
          </Link>
          <div className="flex items-center gap-2 text-xs leading-4 text-[var(--yak-components-muted-text)]">
            <span>实例 #{r.id}</span>
            {r.currentAttempt === false ? (
              <span className="rounded border border-[var(--yak-components-panel-border)] px-1.5 py-0.5 text-[10px]">
                历史尝试
              </span>
            ) : null}
          </div>
        </div>
      ),
    },
    {
      key: "trigger",
      title: "触发方式",
      width: "10%",
      render: (_v, r) => (
        <span className="whitespace-nowrap text-xs">{triggerText(r.triggerType)}</span>
      ),
    },
    {
      key: "status",
      title: "执行状态",
      width: "11%",
      render: (_v, r) => <ExecutionStatusIndicator status={r.status} label={instanceStatusText(r.status)} />,
    },
    {
      key: "startTime",
      title: "开始时间",
      width: "15%",
      render: (_v, r) => (
        <span className="whitespace-nowrap text-xs tabular-nums">
          {r.startTime || "-"}
        </span>
      ),
    },
    {
      key: "finishTime",
      title: "结束时间",
      width: "15%",
      render: (_v, r) => (
        <span className="whitespace-nowrap text-xs tabular-nums">
          {r.finishTime || "-"}
        </span>
      ),
    },
    {
      key: "duration",
      title: "运行时长",
      width: "9%",
      render: (_v, r) => (
        <span className="whitespace-nowrap text-xs font-medium tabular-nums">
          {durationText(r.startTime, r.finishTime, ACTIVE_INSTANCE_STATES.has(r.status))}
        </span>
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: "20%",
      fixed: "right",
      align: "center",
      render: (_v, r) => (
        <OperationsTableActions
          actions={[
            {
              key: "detail",
              label: "详情",
              onClick: () => navigate(`/data-sync/${r.taskId}/detail?executionId=${r.id}`),
            },
            ...(r.availableActions ?? []).map((action) => ({
              key: action,
              label: dataSyncInstanceActionLabel(syncType, action),
              tone: action === "STOP" ? "danger" as const : "primary" as const,
              disabled: actionMutation.isPending,
              onClick: () => setConfirmAction({ instance: r, action }),
            })),
          ]}
          busy={actionMutation.isPending}
          after={
            r.recoveryUnavailableReason ? (
              <span
                className="ml-1 max-w-[112px] truncate text-[11px] text-[var(--yak-components-muted-text)]"
                title={r.recoveryUnavailableReason}
              >
                {r.recoveryUnavailableReason}
              </span>
            ) : null
          }
        />
      ),
    },
  ];

  return (
    <>
      <OperationsPageShell
      title={syncType === "REALTIME" ? "实时实例" : "离线实例"}
      extra={<Button size="sm" variant="secondary" onClick={() => void query.refetch()}>刷新</Button>}
    >
      <div className="mb-3 flex min-h-9 flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3">
          <div className="w-[160px]">
            <Select
              size="small"
              items={INSTANCE_STATUS_ITEMS}
              value={status}
              onValueChange={(value) => {
                setStatus(String(value ?? "ALL") as DataSyncInstanceStatus | "ALL");
                setPageNo(1);
              }}
            >
              <SelectTrigger variant="outlined"><SelectValue /></SelectTrigger>
              <SelectContent>
                {Object.entries(INSTANCE_STATUS_ITEMS).map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    <SelectItemText>{label}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>

        <label className="inline-flex cursor-pointer items-center gap-2 text-xs text-[var(--yak-components-muted-text)]">
          <span>自动刷新</span>
          <Switch
            size="small"
            checked={autoRefresh}
            onCheckedChange={setAutoRefresh}
            aria-label="自动刷新"
          />
          {autoRefresh ? <span>每 {refreshSeconds} 秒</span> : null}
        </label>
      </div>

      <div className="min-h-0 flex-1">
        <Table<DataSyncInstanceSummary>
          className="min-h-full [&_th]:!text-[var(--yak-components-muted-text)]"
          columns={columns}
          dataSource={query.data?.totalList ?? []}
          rowKey="id"
          bordered
          size="medium"
          loading={query.isPending}
          scroll={{ x: 1240 }}
          emptyText={query.isError ? "实例列表加载失败" : syncType === "REALTIME" ? "暂无实时实例" : "暂无离线实例"}
          pagination={
            (query.data?.total ?? 0) > 0
              ? { current: pageNo, pageSize: PAGE_SIZE, total: query.data?.total ?? 0, onChange: setPageNo }
              : false
          }
        />
      </div>
    </OperationsPageShell>
      <InstanceActionConfirmDialog
        open={Boolean(confirmAction)}
        syncType={syncType}
        action={confirmAction?.action}
        taskName={confirmAction?.instance.taskName || `同步任务 #${confirmAction?.instance.taskId}`}
        instanceId={confirmAction?.instance.id}
        pending={actionMutation.isPending}
        onCancel={() => setConfirmAction(undefined)}
        onConfirm={(savepoint) => {
          if (!confirmAction) return;
          actionMutation.mutate({
            instanceId: confirmAction.instance.id,
            action: confirmAction.action,
            savepoint: confirmAction.action === "STOP" && syncType === "REALTIME"
              ? savepoint
              : undefined,
          });
        }}
      />
    </>
  );
}

export function OfflineInstancesOperationsPage() {
  return <OperationsDataSyncInstancesPage syncType="OFFLINE" />;
}

export function RealtimeInstancesOperationsPage() {
  return <OperationsDataSyncInstancesPage syncType="REALTIME" />;
}
