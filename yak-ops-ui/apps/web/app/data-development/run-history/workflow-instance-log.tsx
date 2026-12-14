import { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Copy, Download, Maximize2, Minimize2, RefreshCw } from "lucide-react";
import { Dialog, DialogContent, DialogTitle, toast } from "@yak-ops/yak-ui";

import { TaskInstanceLogLine } from "@/app/data-sync/detail/log/task-instance-log-line";
import { parseLogContent } from "@/app/data-sync/detail/log/task-instance-log-parser";
import "@/app/data-sync/detail/log/task-instance-log.css";
import { downloadTaskInstanceLog, getTaskInstanceLog } from "@/service/workflow/log";
import type { WorkflowInstanceTask } from "@/service/workflow/management";
import { copyTextToClipboard } from "@/utils/clipboard";
import { isExecutionActiveState } from "../workflow-editor/panels/workflow-side-panel/shared/utils";

const LOG_LIMIT = 1000;
const actionClass = "flex size-7 shrink-0 cursor-pointer items-center justify-center rounded-sm text-[var(--yak-components-muted-text)] hover:bg-[var(--yak-color-hover)] focus-visible:outline focus-visible:outline-1 disabled:cursor-not-allowed disabled:opacity-40";
const SIMPLE_LOG_HEADER = /^(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}(?:[.,]\d+)?)\s+(TRACE|DEBUG|INFO|WARN|ERROR|FATAL)(?=\s|$)/;

export function WorkflowInstanceLog({ task, active, workspaceId }: { task?: WorkflowInstanceTask; active: boolean; workspaceId: string }) {
  const [fullscreen, setFullscreen] = useState(false);
  const [downloading, setDownloading] = useState(false);
  useEffect(() => { if (!active) setFullscreen(false); }, [active]);
  const taskId = task?.id;
  const logQuery = useQuery({
    queryKey: ["data-development", "task-instance-log", workspaceId, taskId],
    queryFn: ({ signal }) => {
      if (taskId === undefined) throw new Error("Missing task instance");
      return getTaskInstanceLog(taskId, 0, LOG_LIMIT, signal);
    },
    enabled: active && Boolean(workspaceId) && taskId !== undefined,
    refetchInterval: active && isExecutionActiveState(task?.state) ? 3000 : false,
    refetchIntervalInBackground: false,
  });

  const content = logQuery.data?.message ?? "";
  const lines = useMemo(() => parseLogContent(content), [content]);
  const copy = async () => {
    try {
      await copyTextToClipboard(content);
      toast.success("已复制当前日志");
    } catch {
      toast.error("复制日志失败");
    }
  };
  const download = async () => {
    if (taskId === undefined || downloading) return;
    setDownloading(true);
    try {
      const blob = await downloadTaskInstanceLog(taskId);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement("a");
      anchor.href = url;
      anchor.download = "task-" + taskId + ".log";
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(url);
    } catch {
      toast.error("日志下载失败");
    } finally {
      setDownloading(false);
    }
  };
  const viewer = (expanded: boolean) => (
    <div className="flex h-full min-h-0 min-w-0 flex-1 flex-col overflow-hidden bg-[var(--yak-components-panel-bg)]">
      <header className="flex h-10 min-w-0 shrink-0 items-center gap-2 border-b border-[var(--yak-components-panel-border)] px-3">
        <span className="shrink-0 text-xs font-medium">任务日志</span>
        {task && <span title={task.name} className="min-w-0 truncate text-[11px] text-[var(--yak-components-muted-text)]">{task.name}</span>}
        <div className="ml-auto flex shrink-0 items-center gap-1">
          <button type="button" title="刷新日志" aria-label="刷新日志" className={actionClass} disabled={!task || logQuery.isFetching} onClick={() => void logQuery.refetch()}><RefreshCw size={14} className={logQuery.isFetching ? "animate-spin" : ""} /></button>
          <button type="button" title="复制当前日志" aria-label="复制当前日志" className={actionClass} disabled={!content} onClick={() => void copy()}><Copy size={14} /></button>
          <button type="button" title="下载完整日志" aria-label="下载完整日志" className={actionClass} disabled={!task || downloading} onClick={() => void download()}><Download size={14} /></button>
          <button type="button" title={expanded ? "退出全屏" : "全屏查看"} aria-label={expanded ? "退出全屏" : "全屏查看"} className={actionClass} disabled={!task && !expanded} onClick={() => setFullscreen(!expanded)}>{expanded ? <Minimize2 size={14} /> : <Maximize2 size={14} />}</button>
        </div>
      </header>
      <div className="relative flex min-h-0 min-w-0 flex-1 flex-col overflow-hidden bg-[#151719]">
        {!task || !content ? (
          <div className="flex min-h-0 flex-1 flex-col items-center justify-center gap-2 text-xs text-[#a1a8b3]">
            {!task ? "选择节点后查看日志" : logQuery.isError ? "日志加载失败" : logQuery.isPending || logQuery.isFetching ? "正在加载日志..." : "暂无日志"}
            {task && logQuery.isError && <button type="button" className="cursor-pointer text-[#8eafff]" onClick={() => void logQuery.refetch()}>重试</button>}
          </div>
        ) : (
          <pre className="yak-log-viewer min-h-0 min-w-0 flex-1 overflow-auto p-3 font-mono text-xs leading-5 whitespace-pre-wrap break-words">
            {lines.map((line, index) => {
              const match = line.kind === "plain" ? SIMPLE_LOG_HEADER.exec(line.raw) : null;
              return match ? (
                <span key={index} className="yak-log-line">
                  <span className="yak-log-timestamp">{match[1]}</span>
                  {line.raw.slice(match[1].length, match[0].length - match[2].length)}
                  <span className="yak-log-level" data-level={match[2].toLowerCase()}>{match[2]}</span>
                  {line.raw.slice(match[0].length)}
                </span>
              ) : <TaskInstanceLogLine key={index} line={line} />;
            })}
          </pre>
        )}
        {content && <div className="flex shrink-0 items-center justify-between gap-2 border-t border-white/10 px-3 py-1.5 text-[11px] text-[#a1a8b3]">
          <span>{logQuery.isError ? "刷新失败，保留上次日志" : "当前预览（最多 " + LOG_LIMIT + " 行）"}</span>
          <span>完整日志可下载</span>
        </div>}
      </div>
    </div>
  );

  return (
    <>
      {viewer(false)}
      <Dialog open={active && fullscreen} onOpenChange={setFullscreen}>
        <DialogContent className="!fixed !inset-0 !h-dvh !max-h-none !w-screen !max-w-none !translate-x-0 !translate-y-0 !rounded-none !border-0 !p-0 !gap-0 overflow-hidden">
          <DialogTitle className="sr-only">任务日志全屏查看</DialogTitle>
          {viewer(true)}
        </DialogContent>
      </Dialog>
    </>
  );
}
