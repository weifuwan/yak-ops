import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Button,
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
  toast,
} from "@yak-ops/yak-ui";
import { ChevronDown, CirclePlay, Ellipsis } from "lucide-react";
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  deleteQualityMonitor,
  listAllQualityMonitors,
  listQualityTags,
  updateQualityMonitorTags,
  type DataQualityMonitor,
} from "@/service/data-quality";
import { ConfirmModal } from "../../components/confirm-modal";
import { TagAssignmentModal } from "../../components/quality-tags";
import { RunMonitorModal } from "../../components/run-monitor-modal";
import { useQualityListSearch } from "../../components/quality-list-search";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { OperationLog } from "./operation-log";
import { TRIGGER_TYPE_LABELS } from "../../presentation";

export function useTableMonitors(dimensionTableId: string) {
  const scope = useQualityScope();
  return useQuery({
    queryKey: [...qualityKeys.monitors(scope), "by-table", dimensionTableId],
    queryFn: ({ signal }) => listAllQualityMonitors({ dimensionTableId }, signal),
    staleTime: 30000,
  });
}

export function newMonitorPath(id: string) {
  return "/data-quality/monitors/new?from=table&dimensionTableId=" + encodeURIComponent(id);
}

export function triggerLabel(item: DataQualityMonitor) {
  return item.lastTriggerType
    ? TRIGGER_TYPE_LABELS[item.lastTriggerType]
    : item.lastExecutionNo
      ? "—"
      : "未运行";
}

type Action =
  | { kind: "run" | "delete" | "tags" | "log"; monitor: DataQualityMonitor }
  | { kind: "batch"; ids: number[] };
export function useMonitorActions(onChanged?: () => void) {
  const [action, setAction] = useState<Action>();
  const navigate = useNavigate();
  const client = useQueryClient();
  const scope = useQualityScope();
  const { search, updateSearch } = useQualityListSearch();
  const tags = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    enabled: action?.kind === "tags" || action?.kind === "batch",
    staleTime: 30000,
  });
  const close = () => setAction(undefined);
  const refresh = () => client.invalidateQueries({ queryKey: qualityKeys.all(scope) });
  const dialog =
    action?.kind === "log" ? (
      <OperationLog name={action.monitor.monitorName} onClose={close} />
    ) : action?.kind === "run" ? (
      <RunMonitorModal
        monitor={action.monitor}
        onClose={close}
        onStarted={(no) => navigate("/data-quality/executions/" + encodeURIComponent(no))}
      />
    ) : action?.kind === "delete" ? (
      <ConfirmModal
        open
        danger
        title="删除质量监控"
        message={`确定删除质量监控“${action.monitor.monitorName}”吗？关联规则不会被删除。`}
        confirmLabel="删除"
        onClose={close}
        onConfirm={async () => {
          await deleteQualityMonitor(action.monitor.id);
          if (search.get("monitorId") === String(action.monitor.id))
            updateSearch({ monitorId: undefined });
          onChanged?.();
          toast.success("质量监控已删除");
          await refresh();
        }}
      />
    ) : (
      action && (
        <TagAssignmentModal
          open
          title={
            tags.isError
              ? "标签加载失败"
              : tags.isPending
                ? "正在加载标签…"
                : action.kind === "batch"
                  ? "批量编辑监控标签"
                  : "编辑标签：" + action.monitor.monitorName
          }
          tags={tags.data ?? []}
          mode={action.kind === "batch" ? "batch" : "replace"}
          initialTagIds={
            action.kind === "batch" ? [] : (action.monitor.tags?.map((t) => t.id) ?? [])
          }
          onClose={close}
          onSubmit={async (addTagIds, removeTagIds) => {
            if (!tags.isSuccess) throw new Error("标签不可用，请稍后重试");
            await updateQualityMonitorTags({
              ids: action.kind === "batch" ? action.ids : [action.monitor.id],
              addTagIds,
              removeTagIds,
            });
            onChanged?.();
            toast.success("监控标签已更新");
            await refresh();
          }}
        />
      )
    );
  return { dialog, setAction };
}

export function MonitorActions({
  monitor,
  toolbar = false,
  onAction,
}: {
  monitor: DataQualityMonitor;
  toolbar?: boolean;
  onAction: (value: Action) => void;
}) {
  const edit =
    "/data-quality/monitors/" + monitor.id + "/edit?from=" + (toolbar ? "rules" : "table");
  const navigate = useNavigate();
  const test = () => onAction({ kind: "run", monitor });
  return (
    <div
      className={
        toolbar
          ? "flex shrink-0 items-center gap-1"
          : "flex items-center gap-3 whitespace-nowrap text-xs text-[var(--yak-color-primary)]"
      }
    >
      {toolbar ? (
        <>
          <Button size="sm" variant="outline" isDisabled={!monitor.enabledRuleCount} onClick={test}>
            <CirclePlay size={13} />
            测试运行
          </Button>
          <Button
            size="sm"
            variant="outline"
            onClick={() => navigate(edit + "#notification-settings")}
          >
            告警设置
          </Button>
        </>
      ) : (
        <>
          <Link className="hover:underline" to={edit}>
            编辑
          </Link>
          <button
            type="button"
            className="cursor-pointer hover:underline disabled:cursor-not-allowed disabled:opacity-40"
            disabled={!monitor.enabledRuleCount}
            onClick={test}
          >
            测试
          </button>
        </>
      )}
      <DropdownMenu>
        <DropdownMenuTrigger
          aria-label={monitor.monitorName + " 更多操作"}
          className={
            toolbar
              ? "inline-flex size-7 cursor-pointer items-center justify-center rounded border border-[var(--yak-color-border)]"
              : "inline-flex cursor-pointer items-center gap-1 hover:underline"
          }
        >
          {toolbar ? (
            <Ellipsis size={14} />
          ) : (
            <>
              更多
              <ChevronDown size={12} />
            </>
          )}
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" side="bottom" className="w-32">
          {toolbar ? (
            <DropdownMenuItem onClick={() => navigate(edit)}>编辑监控</DropdownMenuItem>
          ) : (
            <DropdownMenuItem
              onClick={() =>
                navigate(
                  "/data-quality/tables/" +
                    encodeURIComponent(monitor.dimensionTableId) +
                    "?tab=rules&monitorId=" +
                    monitor.id,
                )
              }
            >
              规则管理
            </DropdownMenuItem>
          )}
          <DropdownMenuItem
            onClick={() =>
              navigate("/data-quality/executions?view=monitor&monitorId=" + monitor.id)
            }
          >
            运行记录
          </DropdownMenuItem>
          <DropdownMenuItem onClick={() => onAction({ kind: "tags", monitor })}>
            编辑标签
          </DropdownMenuItem>
          <DropdownMenuItem onClick={() => onAction({ kind: "log", monitor })}>
            操作日志
          </DropdownMenuItem>
          <DropdownMenuSeparator />
          <DropdownMenuItem tone="danger" onClick={() => onAction({ kind: "delete", monitor })}>
            删除监控
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
  );
}
