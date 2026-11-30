import { useEffect, useMemo, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "@yak-ops/yak-ui";

import DatabaseIcons from "@/app/datasource/icons/DatabaseIcons";
import { DataSyncSearchableSelect } from "@/app/data-sync/components/searchable-select";
import { useWorkspace } from "@/hooks/use-workspace";
import { listDataSources, type DataSourceRecord } from "@/service/datasource";
import { getWorkflowDefinition, type WorkflowTaskRecord } from "@/service/workflow/definition";
import {
  startWorkflowInstance,
  stopWorkflowInstance,
} from "@/service/workflow/execution";

import { NodeResourceParamsPanel } from "../common/node-resource-params";
import { NodeEditorFrame } from "../node-editor-frame";
import {
  getTaskGroupValidationError,
  normalizeTaskCommonSettings,
  parseTaskCommonSettings,
  TaskCommonSettingsSection,
  useTaskGroups,
  type TaskCommonSettings,
} from "../task-common-settings-section";
import { ScriptEditorPanel } from "../script/script-editor-panel";
import {
  buildRemoteShellTaskParams,
  parseRemoteShellTaskForm,
  validateRemoteShellTaskForm,
  type RemoteShellTaskForm,
  type RemoteShellTaskUpdateField,
} from "./adapter";

type RemoteShellTaskEditorProps = {
  workflowCode: number;
  task: WorkflowTaskRecord;
  taskName: string;
  isDraft: boolean;
  readOnly: boolean;
  canRun: boolean;
  onApplyTask: (task: WorkflowTaskRecord) => boolean;
  onDirtyChange: (dirty: boolean) => void;
  onBackToWorkflow: () => void;
};

function RemoteShellTaskWorkspace({
  form,
  readOnly,
  dataSources,
  dataSourcesLoading,
  dataSourcesError,
  onRefreshDataSources,
  updateField,
}: {
  form: RemoteShellTaskForm;
  readOnly: boolean;
  dataSources: DataSourceRecord[];
  dataSourcesLoading: boolean;
  dataSourcesError: boolean;
  onRefreshDataSources: () => void;
  updateField: RemoteShellTaskUpdateField;
}) {
  const dataSourceOptions = useMemo(() => {
    const options = dataSources.flatMap((item) => item.id ? [{
      value: item.id,
      label: item.name || ("SSH 数据源 #" + item.id),
      icon: <DatabaseIcons dbType="SSH" width="16px" height="16px" />,
      searchText: [item.name, item.dbType, item.database, item.schema]
        .filter(Boolean)
        .join(" "),
    }] : []);

    const legacyDatasourceId = Number(form.datasource);
    if (
      Number.isSafeInteger(legacyDatasourceId) &&
      legacyDatasourceId > 0 &&
      !options.some((item) => item.value === form.datasource)
    ) {
      options.unshift({
        value: form.datasource,
        label: "SSH 数据源 #" + legacyDatasourceId,
        icon: <DatabaseIcons dbType="SSH" width="16px" height="16px" />,
        searchText: "SSH",
      });
    }

    return options;
  }, [dataSources, form.datasource]);

  return (
    <div className="flex min-h-0 min-w-0 flex-1 flex-col overflow-hidden bg-white">
      <div className="shrink-0 border-b border-[#e5e7eb] bg-white px-4 py-3">
        <div className="mx-auto flex w-full max-w-[1120px] flex-wrap items-center gap-x-3 gap-y-2">
          <label className="w-[112px] shrink-0 text-xs font-medium text-[#344054]">
            SSH 数据源 <span className="text-[#d92d20]">*</span>
          </label>
          <div className="min-w-0 w-full max-w-[520px]">
            <DataSyncSearchableSelect
              value={form.datasource || null}
              options={dataSourceOptions}
              ariaLabel="SSH 数据源"
              placeholder="请选择 SSH 数据源"
              searchPlaceholder="搜索 SSH 数据源名称"
              emptyText={dataSourcesLoading ? "正在加载 SSH 数据源..." : "暂无 SSH 数据源，请先在数据源管理中创建"}
              disabled={readOnly}
              refreshing={dataSourcesLoading}
              onRefresh={onRefreshDataSources}
              onValueChange={(value) => updateField("datasource", value)}
            />
          </div>
          <span className="text-[11px] text-[#98a1ad]">
            连接凭据由数据源管理统一维护
          </span>
        </div>
        {dataSourcesError ? (
          <div className="mx-auto mt-1 w-full max-w-[1120px] pl-[124px]">
            <button
              type="button"
              disabled={readOnly}
              onClick={onRefreshDataSources}
              className="text-[11px] text-[#315efb] hover:underline disabled:opacity-50"
            >
              SSH 数据源列表加载失败，点击重试
            </button>
          </div>
        ) : null}
      </div>

      <div className="min-h-0 min-w-0 flex-1 overflow-hidden p-3">
        <section className="flex h-full min-h-0 min-w-0 flex-col overflow-hidden rounded-md border border-[var(--yak-components-panel-border)] bg-white">
          <header className="flex h-9 shrink-0 items-center justify-between border-b border-[#edf0f3] px-3">
            <span className="text-xs font-medium text-[#344054]">远程 Shell 脚本</span>
            <span className="text-[11px] text-[#98a1ad]">Bash</span>
          </header>
          <div className="min-h-0 min-w-0 flex-1">
            <ScriptEditorPanel
              rawScript={form.rawScript}
              readOnly={readOnly}
              onChange={(value) => updateField("rawScript", value)}
              language="shell"
              scriptLabel="RemoteShell"
            />
          </div>
        </section>
      </div>
    </div>
  );
}

export function RemoteShellTaskEditor({
  workflowCode,
  task,
  taskName,
  isDraft,
  readOnly,
  canRun,
  onApplyTask,
  onDirtyChange,
  onBackToWorkflow,
}: RemoteShellTaskEditorProps) {
  const queryClient = useQueryClient();
  const { currentWorkspace } = useWorkspace();
  const { projectCode, taskGroups, taskGroupsQuery } = useTaskGroups();

  const initialForm = useMemo(
    () => parseRemoteShellTaskForm(task.taskParams),
    [task.taskParams],
  );
  const initialCommonSettings = useMemo(() => parseTaskCommonSettings(task), [task]);
  const [form, setForm] = useState<RemoteShellTaskForm>(initialForm);
  const [baselineForm, setBaselineForm] = useState<RemoteShellTaskForm>(initialForm);
  const [commonSettings, setCommonSettings] = useState<TaskCommonSettings>(initialCommonSettings);
  const [baselineCommonSettings, setBaselineCommonSettings] = useState<TaskCommonSettings>(initialCommonSettings);
  const [currentTask, setCurrentTask] = useState(task);
  const [activeView, setActiveView] = useState<"form" | "json">("form");
  const [saving, setSaving] = useState(false);
  const [running, setRunning] = useState(false);
  const [stopping, setStopping] = useState(false);
  const [refreshing, setRefreshing] = useState(false);

  useEffect(() => {
    setForm(initialForm);
    setBaselineForm(initialForm);
    setCommonSettings(initialCommonSettings);
    setBaselineCommonSettings(initialCommonSettings);
    setCurrentTask(task);
  }, [initialForm, initialCommonSettings, task]);

  const dataSourcesQuery = useQuery({
    queryKey: ["data-development", "remote-shell-task-ssh-data-sources", currentWorkspace?.id ?? ""],
    queryFn: ({ signal }) => listDataSources(
      { pageNo: 1, pageSize: 200, dbType: "SSH" },
      signal,
    ),
    enabled: Boolean(currentWorkspace?.id),
    staleTime: 30_000,
  });

  const dataSources = useMemo(
    () => (dataSourcesQuery.data?.totalList ?? [])
      .filter((item) => item.id && item.dbType?.toUpperCase() === "SSH"),
    [dataSourcesQuery.data],
  );

  const updateField: RemoteShellTaskUpdateField = (field, value) => {
    setForm((current) => ({ ...current, [field]: value }));
  };

  const isDirty =
    JSON.stringify(form) !== JSON.stringify(baselineForm) ||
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

    return JSON.stringify({
      workflowCode,
      task: {
        ...currentTask,
        ...commonFields,
        taskType: "REMOTESHELL",
        taskParams: buildRemoteShellTaskParams(form, currentTask.taskParams),
      },
    }, null, 2);
  }, [commonSettings, currentTask, form, workflowCode]);

  const validateBeforeApply = (): boolean => {
    const validationError = validateRemoteShellTaskForm(form);
    if (validationError) {
      toast.warning(validationError);
      return false;
    }
    return true;
  };

  const handleSave = async (): Promise<boolean> => {
    if (readOnly || !currentTask || !validateBeforeApply()) return false;

    let commonPatch;
    try {
      commonPatch = normalizeTaskCommonSettings(commonSettings);
    } catch (error) {
      toast.warning(error instanceof Error ? error.message : "请检查 RemoteShell 运行配置");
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
      const nextTask = {
        ...currentTask,
        ...commonPatch,
        taskType: "REMOTESHELL",
        taskParams: buildRemoteShellTaskParams(form, currentTask.taskParams),
      };
      if (!onApplyTask(nextTask)) return false;

      setCurrentTask(nextTask);
      setBaselineForm(form);
      setBaselineCommonSettings(commonSettings);
      toast.success("RemoteShell 节点配置已应用，请保存工作流");
      return true;
    } catch {
      toast.error("保存 RemoteShell 节点配置失败，请稍后重试");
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
    if (!validateBeforeApply()) return;

    setRunning(true);
    try {
      const result = await startWorkflowInstance(String(workflowCode), {
        startNodeList: currentTask.code,
        taskDependType: "TASK_ONLY",
      });
      setLastWorkflowInstanceId(result.workflowInstanceId);
      toast.success("RemoteShell 节点单节点运行已提交", {
        description: "工作流实例 ID：" + result.workflowInstanceId,
      });
    } catch (error) {
      toast.error("RemoteShell 节点运行失败", {
        description: error instanceof Error ? error.message : "请稍后重试。",
      });
    } finally {
      setRunning(false);
    }
  };

  const [lastWorkflowInstanceId, setLastWorkflowInstanceId] = useState<number | null>(null);

  const handleStop = async () => {
    if (!lastWorkflowInstanceId) return;

    setStopping(true);
    try {
      await stopWorkflowInstance(lastWorkflowInstanceId);
      toast.success("RemoteShell 节点停止请求已提交");
      setLastWorkflowInstanceId(null);
    } catch (error) {
      toast.error("停止 RemoteShell 节点失败", {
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
      await dataSourcesQuery.refetch();
      const dag = await getWorkflowDefinition(workflowCode);
      const latestTask = dag.taskDefinitionList.find((item) => item.code === currentTask.code);
      if (!latestTask) throw new Error("节点不存在或已被删除");
      if (!onApplyTask(latestTask)) return;

      const nextForm = parseRemoteShellTaskForm(latestTask.taskParams);
      const nextCommonSettings = parseTaskCommonSettings(latestTask);
      setCurrentTask(latestTask);
      setForm(nextForm);
      setBaselineForm(nextForm);
      setCommonSettings(nextCommonSettings);
      setBaselineCommonSettings(nextCommonSettings);
      await queryClient.invalidateQueries({
        queryKey: ["data-development", "workflow-definition"],
      });
      toast.success("RemoteShell 节点配置已刷新");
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
      taskType="REMOTESHELL"
      workflowCode={workflowCode}
      activeView={activeView}
      onActiveViewChange={setActiveView}
      isDirty={isDirty}
      saving={saving}
      running={running}
      stopping={stopping}
      refreshing={refreshing || dataSourcesQuery.isFetching}
      lastWorkflowInstanceId={lastWorkflowInstanceId}
      canRun={canRun}
      readOnly={readOnly}
      onRun={() => void handleRun()}
      onStop={() => void handleStop()}
      onSave={() => void handleSave()}
      onRefresh={() => void handleRefresh()}
      onBack={onBackToWorkflow}
      resourceParams={
        <NodeResourceParamsPanel
          idPrefix={"remote-shell-" + currentTask.code}
          localParams={form.localParams}
          onLocalParamsChange={(localParams) => updateField("localParams", localParams)}
          hideOutputValue
          disabled={readOnly}
        />
      }
      runConfig={
        <TaskCommonSettingsSection
          id="remote-shell-run-config"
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
        <RemoteShellTaskWorkspace
          form={form}
          readOnly={readOnly}
          dataSources={dataSources}
          dataSourcesLoading={dataSourcesQuery.isPending || dataSourcesQuery.isFetching}
          dataSourcesError={dataSourcesQuery.isError}
          onRefreshDataSources={() => void dataSourcesQuery.refetch()}
          updateField={updateField}
        />
      )}
    </NodeEditorFrame>
  );
}
