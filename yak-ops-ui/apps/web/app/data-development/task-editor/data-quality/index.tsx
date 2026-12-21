import { useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "@yak-ops/yak-ui";
import { useEffect, useMemo, useRef, useState } from "react";

import { useWorkspace } from "@/hooks/use-workspace";
import {
  getQualityMonitorTaskParams,
  listAllQualityMonitors,
  type DataQualityTaskParams,
} from "@/service/data-quality";
import { getWorkflowDefinition, type WorkflowTaskRecord } from "@/service/workflow/definition";
import { startWorkflowInstance, stopWorkflowInstance } from "@/service/workflow/execution";
import { NodeEditorFrame } from "../node-editor-frame";
import {
  getTaskGroupValidationError,
  normalizeTaskCommonSettings,
  parseTaskCommonSettings,
  TaskCommonSettingsSection,
  useTaskGroups,
  type TaskCommonSettings,
} from "../task-common-settings-section";
import { parseQualityTaskParams, validateQualityTaskParams } from "./adapter";
import { DataQualityTaskWorkspace } from "./workspace";

export function DataQualityTaskEditor({
  workflowCode,
  task,
  taskName,
  isDraft,
  readOnly,
  canRun,
  onApplyTask,
  onDirtyChange,
  onBackToWorkflow,
}: {
  workflowCode: number;
  task: WorkflowTaskRecord;
  taskName: string;
  isDraft: boolean;
  readOnly: boolean;
  canRun: boolean;
  onApplyTask: (task: WorkflowTaskRecord) => boolean;
  onDirtyChange: (dirty: boolean) => void;
  onBackToWorkflow: () => void;
}) {
  const queryClient = useQueryClient();
  const { currentWorkspace } = useWorkspace();
  const { projectCode, taskGroups, taskGroupsQuery } = useTaskGroups();
  const initialParams = useMemo(() => parseQualityTaskParams(task.taskParams), [task.taskParams]);
  const initialCommonSettings = useMemo(() => parseTaskCommonSettings(task), [task]);

  const [params, setParams] = useState<DataQualityTaskParams | null>(initialParams);
  const [baselineParams, setBaselineParams] = useState<DataQualityTaskParams | null>(initialParams);
  const [selectedMonitorId, setSelectedMonitorId] = useState(
    initialParams ? String(initialParams.monitorId) : "",
  );
  const [currentTask, setCurrentTask] = useState(task);
  const [commonSettings, setCommonSettings] = useState<TaskCommonSettings>(initialCommonSettings);
  const [baselineCommonSettings, setBaselineCommonSettings] =
    useState<TaskCommonSettings>(initialCommonSettings);
  const [activeView, setActiveView] = useState<"form" | "json">("form");
  const [saving, setSaving] = useState(false);
  const [running, setRunning] = useState(false);
  const [stopping, setStopping] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [snapshotLoading, setSnapshotLoading] = useState(false);
  const [lastWorkflowInstanceId, setLastWorkflowInstanceId] = useState<number | null>(null);
  const snapshotRequestSeq = useRef(0);

  useEffect(() => {
    setParams(initialParams);
    setBaselineParams(initialParams);
    setSelectedMonitorId(initialParams ? String(initialParams.monitorId) : "");
    setCommonSettings(initialCommonSettings);
    setBaselineCommonSettings(initialCommonSettings);
    setCurrentTask(task);
  }, [initialParams, initialCommonSettings, task]);

  const monitorsQuery = useQuery({
    queryKey: ["data-development", "data-quality-monitors", currentWorkspace?.id ?? ""],
    queryFn: ({ signal }) => listAllQualityMonitors({ enabled: true }, signal),
    enabled: Boolean(currentWorkspace?.id),
    staleTime: 30_000,
  });
  const monitors = useMemo(() => monitorsQuery.data ?? [], [monitorsQuery.data]);
  const selectedMonitor = monitors.find((item) => String(item.id) === selectedMonitorId);
  const stale = Boolean(
    params &&
    selectedMonitor &&
    (selectedMonitor.stale || selectedMonitor.publishId !== params.publishId),
  );

  const isDirty =
    JSON.stringify(params) !== JSON.stringify(baselineParams) ||
    JSON.stringify(commonSettings) !== JSON.stringify(baselineCommonSettings);

  useEffect(() => {
    onDirtyChange(isDirty);
  }, [isDirty, onDirtyChange]);

  useEffect(() => () => onDirtyChange(false), [onDirtyChange]);

  const jsonText = useMemo(() => {
    let commonFields: Record<string, unknown>;
    try {
      commonFields = normalizeTaskCommonSettings(commonSettings);
    } catch {
      commonFields = commonSettings;
    }
    return JSON.stringify(
      {
        workflowCode,
        task: {
          ...currentTask,
          ...commonFields,
          taskType: "DATA_QUALITY",
          taskParams: params ?? currentTask.taskParams ?? {},
        },
      },
      null,
      2,
    );
  }, [commonSettings, currentTask, params, workflowCode]);

  const handleSelectMonitor = async (monitorId: string) => {
    if (readOnly) return;
    const previousMonitorId = params?.monitorId ? String(params.monitorId) : "";
    const requestId = ++snapshotRequestSeq.current;
    setSelectedMonitorId(monitorId);
    if (!monitorId) {
      setSnapshotLoading(false);
      return;
    }
    setSnapshotLoading(true);
    try {
      const snapshot = await getQualityMonitorTaskParams(Number(monitorId));
      if (requestId !== snapshotRequestSeq.current) return;
      setParams(snapshot);
      toast.success("已加载质量监控快照");
    } catch (error) {
      if (requestId !== snapshotRequestSeq.current) return;
      setSelectedMonitorId(previousMonitorId);
      toast.error("加载质量监控快照失败", {
        description: error instanceof Error ? error.message : "请稍后重试。",
      });
    } finally {
      if (requestId === snapshotRequestSeq.current) setSnapshotLoading(false);
    }
  };

  const handleRefreshSnapshot = async () => {
    if (readOnly || snapshotLoading) return;
    if (!params?.monitorId) {
      toast.info("请先选择质量监控");
      return;
    }
    if (isDirty) {
      toast.warning("当前配置有未保存修改，请先保存后再刷新");
      return;
    }
    const requestId = ++snapshotRequestSeq.current;
    setSnapshotLoading(true);
    try {
      const snapshot = await getQualityMonitorTaskParams(params.monitorId);
      if (requestId !== snapshotRequestSeq.current) return;
      setParams(snapshot);
      toast.success("监控快照已刷新，请保存工作流");
    } catch (error) {
      if (requestId !== snapshotRequestSeq.current) return;
      toast.error("刷新质量监控快照失败", {
        description: error instanceof Error ? error.message : "请稍后重试。",
      });
    } finally {
      if (requestId === snapshotRequestSeq.current) setSnapshotLoading(false);
    }
  };

  const handleSave = async (): Promise<boolean> => {
    if (readOnly) return false;
    if (snapshotLoading) {
      toast.warning("正在加载质量监控快照，请稍候");
      return false;
    }
    const validation = validateQualityTaskParams(params);
    if (validation) {
      toast.warning(validation);
      return false;
    }

    let commonPatch;
    try {
      commonPatch = normalizeTaskCommonSettings(commonSettings);
    } catch (error) {
      toast.warning(error instanceof Error ? error.message : "请检查节点运行配置");
      return false;
    }
    const taskGroupError = getTaskGroupValidationError(commonSettings, {
      projectCode,
      taskGroups,
      isPending: taskGroupsQuery.isPending,
      isError: taskGroupsQuery.isError,
    });
    if (taskGroupError) {
      toast.warning(taskGroupError);
      return false;
    }

    setSaving(true);
    try {
      const nextTask: WorkflowTaskRecord = {
        ...currentTask,
        ...commonPatch,
        taskType: "DATA_QUALITY",
        taskParams: params,
      };
      if (!onApplyTask(nextTask)) return false;
      setCurrentTask(nextTask);
      setBaselineParams(params);
      setBaselineCommonSettings(commonSettings);
      toast.success("数据质量节点配置已应用，请保存工作流");
      return true;
    } catch {
      toast.error("应用数据质量节点配置失败，请稍后重试");
      return false;
    } finally {
      setSaving(false);
    }
  };

  const handleRun = async () => {
    if (isDraft || !canRun) {
      toast.warning("请先保存并发布工作流，再运行节点");
      return;
    }
    if (isDirty) {
      toast.warning("当前节点有未保存修改，请先保存工作流");
      return;
    }
    if (snapshotLoading) {
      toast.warning("正在加载质量监控快照，请稍候");
      return;
    }
    const validation = validateQualityTaskParams(params);
    if (validation) {
      toast.warning(validation);
      return;
    }
    setRunning(true);
    try {
      const result = await startWorkflowInstance(String(workflowCode), {
        startNodeList: currentTask.code,
        taskDependType: "TASK_ONLY",
      });
      setLastWorkflowInstanceId(result.workflowInstanceId);
      toast.success("数据质量节点单节点运行已提交", {
        description: "工作流实例 ID：" + result.workflowInstanceId,
      });
    } catch (error) {
      toast.error("数据质量节点运行失败", {
        description: error instanceof Error ? error.message : "请稍后重试。",
      });
    } finally {
      setRunning(false);
    }
  };

  const handleStop = async () => {
    if (!lastWorkflowInstanceId) return;
    setStopping(true);
    try {
      await stopWorkflowInstance(lastWorkflowInstanceId);
      toast.success("数据质量节点停止请求已提交");
      setLastWorkflowInstanceId(null);
    } catch (error) {
      toast.error("停止数据质量节点失败", {
        description: error instanceof Error ? error.message : "请稍后重试。",
      });
    } finally {
      setStopping(false);
    }
  };

  const handleRefresh = async () => {
    if (isDirty) {
      toast.warning("当前配置有未保存修改，请先保存后再刷新");
      return;
    }
    if (isDraft) {
      toast.info("新建节点尚未保存到后端，暂无可刷新的服务端配置");
      return;
    }
    setRefreshing(true);
    try {
      const monitorsResult = await monitorsQuery.refetch();
      if (monitorsResult.isError) {
        throw monitorsResult.error ?? new Error("质量监控列表刷新失败");
      }
      const dag = await getWorkflowDefinition(workflowCode);
      const latestTask = dag.taskDefinitionList.find((item) => item.code === currentTask.code);
      if (!latestTask) throw new Error("节点不存在或已被删除");
      if (!onApplyTask(latestTask)) return;
      const nextParams = parseQualityTaskParams(latestTask.taskParams);
      const nextCommonSettings = parseTaskCommonSettings(latestTask);
      setCurrentTask(latestTask);
      setParams(nextParams);
      setBaselineParams(nextParams);
      setSelectedMonitorId(nextParams ? String(nextParams.monitorId) : "");
      setCommonSettings(nextCommonSettings);
      setBaselineCommonSettings(nextCommonSettings);
      await queryClient.invalidateQueries({
        queryKey: ["data-development", "workflow-definition"],
      });
      toast.success("节点信息已刷新");
    } catch (error) {
      toast.error("刷新失败", {
        description: error instanceof Error ? error.message : "请稍后重试。",
      });
    } finally {
      setRefreshing(false);
    }
  };

  return (
    <NodeEditorFrame
      task={currentTask}
      taskName={taskName}
      taskType="DATA_QUALITY"
      workflowCode={workflowCode}
      activeView={activeView}
      onActiveViewChange={setActiveView}
      isDirty={isDirty}
      saving={saving}
      running={running}
      stopping={stopping}
      refreshing={refreshing || monitorsQuery.isFetching || snapshotLoading}
      lastWorkflowInstanceId={lastWorkflowInstanceId}
      canRun={canRun}
      readOnly={readOnly}
      onRun={() => void handleRun()}
      onStop={() => void handleStop()}
      onSave={() => void handleSave()}
      onRefresh={() => void handleRefresh()}
      onBack={onBackToWorkflow}
      runConfig={
        <TaskCommonSettingsSection
          id="data-quality-run-config"
          settings={commonSettings}
          onChange={setCommonSettings}
          disabled={readOnly}
          compact
        />
      }
    >
      {activeView === "json" ? (
        <div className="min-h-0 flex-1 overflow-auto bg-[var(--yak-components-panel-bg)] p-4">
          <pre className="w-full overflow-auto rounded-sm border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] p-4 font-mono text-xs leading-5 text-[var(--yak-components-panel-text)]">
            {jsonText}
          </pre>
        </div>
      ) : (
        <DataQualityTaskWorkspace
          params={params}
          monitors={monitors}
          selectedMonitorId={selectedMonitorId}
          monitorsLoading={monitorsQuery.isPending}
          monitorsError={monitorsQuery.isError}
          snapshotLoading={snapshotLoading}
          stale={stale}
          readOnly={readOnly}
          onRetryMonitors={() => void monitorsQuery.refetch()}
          onSelectMonitor={(monitorId) => void handleSelectMonitor(monitorId)}
          onRefreshSnapshot={() => void handleRefreshSnapshot()}
        />
      )}
    </NodeEditorFrame>
  );
}
