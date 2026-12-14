import { useEffect, useRef, useState } from "react";
import { RefreshCw, Square } from "lucide-react";
import { Button, toast } from "@yak-ops/yak-ui";
import { useQuery } from "@tanstack/react-query";

import { ExecutionStatusIndicator } from "@/app/components/execution-status-indicator";
import { useWorkspace } from "@/hooks/use-workspace";
import { getWorkflowInstanceDetail, getWorkflowInstanceTasks } from "@/service/workflow/management";
import { stopWorkflowInstance } from "@/service/workflow/execution";
import { TaskTypeBadgeIcon } from "../workflow-editor/components/task-type-badge-icon";
import { formatDuration, isExecutionActiveState } from "../workflow-editor/panels/workflow-side-panel/shared/utils";
import { WorkflowInstanceLog } from "./workflow-instance-log";

const MIN_NODE_WIDTH = 180;
const MAX_NODE_WIDTH = 420;
const DEFAULT_NODE_WIDTH = 240;

export function WorkflowInstanceView({
  instanceId, title, active,
}: {
  instanceId: number;
  title: string;
  active: boolean;
}) {
  const { currentWorkspace } = useWorkspace();
  const workspaceId = currentWorkspace?.id ?? "";
  const [selectedTaskId, setSelectedTaskId] = useState<number | null>(null);
  const [nodeWidth, setNodeWidth] = useState(DEFAULT_NODE_WIDTH);
  const [stopping, setStopping] = useState(false);
  const drag = useRef<{ x: number; width: number } | null>(null);
  const resize = (width: number) => setNodeWidth(Math.max(MIN_NODE_WIDTH, Math.min(MAX_NODE_WIDTH, width)));

  const detailQuery = useQuery({
    queryKey: ["data-development", "workflow-instance", workspaceId, instanceId],
    queryFn: ({ signal }) => getWorkflowInstanceDetail(instanceId, signal),
    enabled: active && Boolean(workspaceId),
    refetchInterval: active ? 5000 : false,
  });
  const tasksQuery = useQuery({
    queryKey: ["data-development", "workflow-instance-tasks", workspaceId, instanceId],
    queryFn: ({ signal }) => getWorkflowInstanceTasks(instanceId, signal),
    enabled: active && Boolean(workspaceId),
    refetchInterval: active ? 5000 : false,
  });

  const detail = detailQuery.data;
  const tasks = tasksQuery.data?.taskList ?? [];
  const selectedTask = tasks.find((task) => task.id === selectedTaskId) ?? tasks[0];
  useEffect(() => {
    if (selectedTask && selectedTask.id !== selectedTaskId) setSelectedTaskId(selectedTask.id);
  }, [selectedTask?.id, selectedTaskId]);
  const canStop = detail && ["RUNNING_EXECUTION", "READY_PAUSE", "READY_STOP", "SUBMITTED_SUCCESS"].includes(detail.state);
  const refresh = async () => {
    await Promise.all([detailQuery.refetch(), tasksQuery.refetch()]);
  };
  const stop = async () => {
    if (stopping) return;
    setStopping(true);
    try {
      await stopWorkflowInstance(instanceId);
      await refresh();
    } catch {
      toast.error("停止运行实例失败");
    } finally {
      setStopping(false);
    }
  };

  const displayName = title.replace(/\s*·\s*运行 #\d+$/, "").trim() || "运行实例";
  const duration = formatDuration(detail?.duration, detail?.startTime, detail?.endTime, isExecutionActiveState(detail?.state));
  const businessType = detail?.businessType === "DATA_SYNC_REALTIME" ? "实时同步"
    : detail?.businessType === "DATA_SYNC_OFFLINE" ? "离线同步" : detail?.businessType === "WORKFLOW" ? "工作流" : undefined;

  if (detailQuery.isLoading) {
    return <div className="flex min-h-0 flex-1 items-center justify-center text-xs text-[#8b919b]">加载运行实例...</div>;
  }

  return (
    <section className="flex h-full min-h-0 min-w-0 flex-1 flex-col overflow-hidden bg-[var(--yak-components-panel-bg)]">
      <header className="shrink-0 border-b border-[var(--yak-components-panel-border)] px-4 py-3">
        <div className="flex min-w-0 items-center gap-3">
          <h2 title={displayName} className="min-w-0 truncate text-[15px] font-semibold text-[var(--yak-components-panel-text)]">{displayName}</h2>
          {detail?.state && <ExecutionStatusIndicator status={detail.state} size={15} />}
          <div className="ml-auto flex shrink-0 items-center gap-2">
            <Button size="sm" variant="secondary" onClick={() => void refresh()} isDisabled={detailQuery.isFetching || tasksQuery.isFetching}>
              <RefreshCw size={13} className={detailQuery.isFetching || tasksQuery.isFetching ? "animate-spin" : ""} />刷新
            </Button>
            {canStop && <Button size="sm" variant="secondary" onClick={() => void stop()} isDisabled={stopping}>
              <Square size={12} fill="currentColor" />{stopping ? "停止中..." : "停止"}
            </Button>}
          </div>
        </div>
        <div className="mt-1 text-[11px] text-[var(--yak-components-muted-text)]">
          实例 #{instanceId}{businessType ? " · " + businessType : ""}
        </div>
        {detailQuery.isError && <div className="mt-2 text-xs text-[var(--yak-components-danger-text)]">实例信息加载失败，请刷新重试</div>}
        <dl className="mt-3 flex flex-wrap gap-x-8 gap-y-2 text-xs">
          {[
            ["开始时间", detail?.startTime],
            ["运行耗时", duration],
            ["执行人", detail?.executorName],
            ["Worker Group", detail?.workerGroup],
            ["Host", detail?.host],
          ].map(([label, value]) => (
            <div key={label} className="min-w-0 max-w-full">
              <dt className="text-[11px] text-[var(--yak-components-muted-text)]">{label}</dt>
              <dd title={value || "-"} className="mt-1 truncate font-medium text-[var(--yak-components-panel-text)]">{value || "-"}</dd>
            </div>
          ))}
        </dl>
      </header>

      <div className="flex min-h-0 min-w-0 flex-1 overflow-hidden">
        <aside aria-label="执行节点" style={{ width: nodeWidth, maxWidth: "45%" }} className="flex min-h-0 min-w-0 shrink-0 flex-col">
          <div className="flex h-10 shrink-0 items-center justify-between border-b border-[var(--yak-components-panel-border)] px-3">
            <span className="text-xs font-medium">执行节点</span>
            <span className="text-[11px] tabular-nums text-[var(--yak-components-muted-text)]">{tasks.length}</span>
          </div>
          <div className="min-h-0 flex-1 overflow-y-auto px-1.5 py-1.5">
            {tasksQuery.isLoading ? <p className="p-3 text-center text-xs text-[var(--yak-components-muted-text)]">加载节点...</p>
              : tasksQuery.isError && !tasks.length ? <p className="p-3 text-center text-xs text-[var(--yak-components-danger-text)]">节点加载失败</p>
              : !tasks.length ? <p className="p-3 text-center text-xs text-[var(--yak-components-muted-text)]">暂无执行节点</p>
              : tasks.map((task) => (
                <button key={task.id} type="button" aria-pressed={selectedTask?.id === task.id}
                  onClick={() => setSelectedTaskId(task.id)}
                  className={["flex w-full cursor-pointer items-start gap-2 rounded-sm px-2 py-2.5 text-left", selectedTask?.id === task.id ? "bg-[#e8eeff] text-[#293c78]" : "hover:bg-[var(--yak-color-hover)]"].join(" ")}>
                  <span className="mt-0.5 shrink-0"><TaskTypeBadgeIcon taskType={task.taskType} size={16} /></span>
                  <span className="min-w-0 flex-1">
                    <span title={task.name} className="block truncate text-xs font-medium">{task.name}</span>
                    <span className="mt-1 flex items-center gap-2 text-[11px] text-[var(--yak-components-muted-text)]">
                      <ExecutionStatusIndicator status={task.state} size={12} />
                      <span className="truncate tabular-nums">{formatDuration(task.duration, task.startTime, task.endTime, isExecutionActiveState(task.state))}</span>
                    </span>
                  </span>
                </button>
              ))}
          </div>
        </aside>
        <div role="separator" aria-label="调整节点列表宽度" aria-orientation="vertical"
          aria-valuemin={MIN_NODE_WIDTH} aria-valuemax={MAX_NODE_WIDTH} aria-valuenow={nodeWidth} tabIndex={0}
          className="relative z-10 w-1 shrink-0 cursor-col-resize touch-none border-l border-[var(--yak-components-panel-border)] hover:bg-[#b6c7fa] focus-visible:bg-[#b6c7fa] focus-visible:outline-none"
          onPointerDown={(event) => {
            if (event.button !== 0) return;
            event.preventDefault();
            drag.current = { x: event.clientX, width: event.currentTarget.previousElementSibling?.getBoundingClientRect().width ?? nodeWidth };
            event.currentTarget.setPointerCapture(event.pointerId);
          }}
          onPointerMove={(event) => { if (drag.current) resize(drag.current.width + event.clientX - drag.current.x); }}
          onLostPointerCapture={() => { drag.current = null; }}
          onDoubleClick={() => resize(DEFAULT_NODE_WIDTH)}
          onKeyDown={(event) => {
            if (event.key === "ArrowLeft" || event.key === "ArrowRight") {
              event.preventDefault();
              resize(nodeWidth + (event.key === "ArrowLeft" ? -16 : 16));
            }
          }}
        />
        <WorkflowInstanceLog key={selectedTask?.id ?? "empty"} task={selectedTask} active={active} workspaceId={workspaceId} />
      </div>
    </section>
  );
}
