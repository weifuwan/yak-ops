import { useEffect, useMemo, useState, type ReactNode } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Button, CollapseSection, Field, FieldLabel, toast } from "@yak-ops/yak-ui";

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
import { SqlCodeEditor } from "../sql/sql-code-editor";
import {
  buildProcedureTaskParams,
  getProcedurePlaceholderNames,
  normalizeProcedureDbType,
  parseProcedureTaskForm,
  PROCEDURE_PARAM_TYPE_OPTIONS,
  validateProcedureTaskForm,
  type ProcedureTaskForm,
  type ProcedureTaskUpdateField,
} from "./adapter";

function ProcedureField({
  label,
  children,
  required = false,
  align = "center",
}: {
  label: string;
  children: ReactNode;
  required?: boolean;
  align?: "center" | "start";
}) {
  return (
    <Field
      className={[
        "grid grid-cols-[148px_minmax(0,1fr)] !gap-3 max-md:grid-cols-1",
        align === "center" ? "items-center" : "items-start",
      ].join(" ")}
    >
      <FieldLabel required={required} className={align === "start" ? "pt-1.5" : ""}>
        {label}
      </FieldLabel>
      <div className="min-w-0 max-w-[820px]">{children}</div>
    </Field>
  );
}

function ProcedureTaskWorkspace({
  form,
  readOnly,
  dataSources,
  dataSourcesLoading,
  dataSourcesError,
  onRefreshDataSources,
  updateField,
}: {
  form: ProcedureTaskForm;
  readOnly: boolean;
  dataSources: DataSourceRecord[];
  dataSourcesLoading: boolean;
  dataSourcesError: boolean;
  onRefreshDataSources: () => void;
  updateField: ProcedureTaskUpdateField;
}) {
  const dataSourceOptions = useMemo(() => {
    const options = dataSources.flatMap((item) => item.id ? [{
      value: item.id,
      label: item.name || item.id,
      icon: <DatabaseIcons dbType={item.dbType} width="16px" height="16px" />,
      searchText: [item.dbType, item.database, item.schema].filter(Boolean).join(" "),
    }] : []);
    const legacyDatasourceId = Number(form.datasource);
    if (
      Number.isSafeInteger(legacyDatasourceId) &&
      legacyDatasourceId > 0 &&
      !options.some((item) => item.value === form.datasource)
    ) {
      options.unshift({
        value: form.datasource,
        label: "数据源 #" + legacyDatasourceId,
        icon: <DatabaseIcons dbType={form.type} width="16px" height="16px" />,
        searchText: form.type,
      });
    }
    return options;
  }, [dataSources, form.datasource, form.type]);

  const placeholderNames = getProcedurePlaceholderNames(form.method);
  const inputCount = form.localParams.filter((item) => item.prop.trim() && item.direct === "IN").length;
  const outputCount = form.localParams.filter((item) => item.prop.trim() && item.direct === "OUT").length;

  return (
    <div className="min-h-0 flex-1 overflow-y-auto bg-[var(--yak-components-panel-bg)] p-4">
      <div className="mx-auto max-w-[1120px] space-y-3 pb-4">
        <CollapseSection
          id="procedure-basic"
          title="基础配置"
          triggerClassName="!h-8 rounded-sm px-3"
          contentClassName="space-y-3 pt-3"
        >
          <ProcedureField label="数据源" required>
            <div className="space-y-1.5">
              <DataSyncSearchableSelect
                value={form.datasource || null}
                options={dataSourceOptions}
                placeholder="请选择数据库数据源"
                searchPlaceholder="搜索数据源名称或类型"
                emptyText={dataSourcesLoading ? "正在加载数据源..." : "暂无可用数据源"}
                disabled={readOnly}
                refreshing={dataSourcesLoading}
                onRefresh={onRefreshDataSources}
                onValueChange={(value) => {
                  const source = dataSources.find((item) => item.id === value);
                  updateField("datasource", value);
                  updateField("type", source?.dbType ? normalizeProcedureDbType(source.dbType) : "");
                }}
              />
              {dataSourcesError ? (
                <button
                  type="button"
                  onClick={onRefreshDataSources}
                  className="text-[11px] text-[#315efb] hover:underline"
                >
                  数据源列表加载失败，点击重试
                </button>
              ) : null}
            </div>
          </ProcedureField>
          <ProcedureField label="数据库类型">
            <div className="flex h-8 items-center gap-2 text-xs text-[#475467]">
              <span className="rounded border border-[#e5e7eb] bg-[#f8f9fb] px-2 py-1">
                {form.type || "根据所选数据源自动识别"}
              </span>
              <span className="text-[11px] text-[var(--yak-components-muted-text)]">
                随数据源自动设置，无需手动修改
              </span>
            </div>
          </ProcedureField>
        </CollapseSection>

        <CollapseSection
          id="procedure-call"
          title="存储过程调用"
          triggerClassName="!h-8 rounded-sm px-3"
          contentClassName="space-y-3 pt-3"
        >
          <ProcedureField label="调用语句" required align="start">
            <div className="space-y-2">
              <div className="overflow-hidden rounded-md border border-[var(--yak-components-panel-border)] bg-white">
                <div className="h-[340px] min-h-[280px]">
                  <SqlCodeEditor
                    value={form.method}
                    readOnly={readOnly}
                    onChange={(value) => updateField("method", value)}
                  />
                </div>
                <div className="flex min-h-7 items-center justify-between gap-3 border-t border-[#f0f1f3] px-3 py-1.5 text-[10px] text-[#98a1ad]">
                  <span>CallableStatement · SQL</span>
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    isDisabled={readOnly || Boolean(form.method.trim())}
                    onClick={() => updateField(
                      "method",
                      form.type === "ORACLE"
                        ? "{call procedure_name()}"
                        : "CALL procedure_name()",
                    )}
                    className="!h-6 !px-2 !text-[11px]"
                  >
                    插入调用模板
                  </Button>
                </div>
              </div>
              <p className="text-[11px] leading-5 text-[var(--yak-components-muted-text)]">
                填写数据库可执行的存储过程调用语句。参数使用 ${paramName} 占位符，不要手动添加问号；参数方向、类型和值在右侧「资源与参数」中配置。
              </p>
              {placeholderNames.length ? (
                <div className="flex flex-wrap items-center gap-1.5 text-[11px] text-[#687385]">
                  <span>识别到参数：</span>
                  {placeholderNames.map((name) => (
                    <code
                      key={name}
                      className="rounded border border-[#e5e7eb] bg-[#f8f9fb] px-1.5 py-0.5 text-[#475467]"
                    >
                      ${name}
                    </code>
                  ))}
                </div>
              ) : (
                <p className="text-[11px] text-[#98a1ad]">
                  暂未识别到参数占位符；无参存储过程可以直接调用。
                </p>
              )}
            </div>
          </ProcedureField>
        </CollapseSection>

        <section className="rounded-md border border-[var(--yak-components-panel-border)] bg-white px-3 py-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 className="text-xs font-semibold text-[var(--yak-components-panel-text)]">参数配置概览</h3>
              <p className="mt-1 text-[11px] text-[var(--yak-components-muted-text)]">
                在右侧「资源与参数」面板中维护参数名称、方向和数据类型。
              </p>
            </div>
            <div className="flex items-center gap-2 text-[11px] tabular-nums text-[#687385]">
              <span>{form.localParams.filter((item) => item.prop.trim()).length} 个参数</span>
              <span className="text-[#d0d5dd]">|</span>
              <span>IN {inputCount}</span>
              <span>OUT {outputCount}</span>
            </div>
          </div>
          <p className="mt-2 border-t border-[#f0f1f3] pt-2 text-[11px] leading-5 text-[var(--yak-components-muted-text)]">
            OUT 参数会在存储过程执行后写入工作流变量池，可供下游节点引用。调用语句中的占位符也可以引用上游节点输出变量。
          </p>
        </section>
      </div>
    </div>
  );
}

export function ProcedureTaskEditor({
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

  const initialForm = useMemo(() => parseProcedureTaskForm(task.taskParams), [task.taskParams]);
  const initialCommonSettings = useMemo(() => parseTaskCommonSettings(task), [task]);
  const [form, setForm] = useState<ProcedureTaskForm>(initialForm);
  const [baselineForm, setBaselineForm] = useState<ProcedureTaskForm>(initialForm);
  const [commonSettings, setCommonSettings] = useState<TaskCommonSettings>(initialCommonSettings);
  const [baselineCommonSettings, setBaselineCommonSettings] = useState<TaskCommonSettings>(initialCommonSettings);
  const [currentTask, setCurrentTask] = useState(task);
  const [activeView, setActiveView] = useState<"form" | "json">("form");
  const [saving, setSaving] = useState(false);
  const [running, setRunning] = useState(false);
  const [stopping, setStopping] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [lastWorkflowInstanceId, setLastWorkflowInstanceId] = useState<number | null>(null);

  useEffect(() => {
    setForm(initialForm);
    setBaselineForm(initialForm);
    setCommonSettings(initialCommonSettings);
    setBaselineCommonSettings(initialCommonSettings);
    setCurrentTask(task);
  }, [initialForm, initialCommonSettings, task]);

  const dataSourcesQuery = useQuery({
    queryKey: ["data-development", "procedure-task-data-sources", currentWorkspace?.id ?? ""],
    queryFn: ({ signal }) => listDataSources({ pageNo: 1, pageSize: 200 }, signal),
    enabled: Boolean(currentWorkspace?.id),
    staleTime: 30_000,
  });
  const dataSources = useMemo(
    () => (dataSourcesQuery.data?.totalList ?? []).filter((item) => item.id && item.dbType !== "SSH"),
    [dataSourcesQuery.data],
  );
  const selectedDataSource = dataSources.find((item) => item.id === form.datasource);
  const effectiveForm = useMemo(
    () => ({
      ...form,
      type: selectedDataSource?.dbType
        ? normalizeProcedureDbType(selectedDataSource.dbType)
        : form.type,
    }),
    [form, selectedDataSource],
  );

  const updateField: ProcedureTaskUpdateField = (field, value) => {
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
        taskType: "PROCEDURE",
        taskParams: buildProcedureTaskParams(effectiveForm, currentTask.taskParams),
      },
    }, null, 2);
  }, [commonSettings, currentTask, effectiveForm, workflowCode]);

  const validateBeforeApply = (): boolean => {
    const validationError = validateProcedureTaskForm(effectiveForm);
    if (validationError) {
      toast.warning(validationError);
      return false;
    }
    return true;
  };

  const handleSave = async (): Promise<boolean> => {
    if (readOnly || !validateBeforeApply()) return false;

    let commonPatch;
    try {
      commonPatch = normalizeTaskCommonSettings(commonSettings);
    } catch (error) {
      toast.warning(error instanceof Error ? error.message : "请检查存储过程节点运行配置");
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
        taskType: "PROCEDURE",
        taskParams: buildProcedureTaskParams(effectiveForm, currentTask.taskParams),
      };
      if (!onApplyTask(nextTask)) return false;
      setCurrentTask(nextTask);
      setForm(effectiveForm);
      setBaselineForm(effectiveForm);
      setBaselineCommonSettings(commonSettings);
      toast.success("存储过程节点配置已应用，请保存工作流");
      return true;
    } catch {
      toast.error("保存存储过程节点配置失败，请稍后重试");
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
      toast.success("存储过程节点单节点运行已提交", {
        description: "工作流实例 ID：" + result.workflowInstanceId,
      });
    } catch (error) {
      toast.error("存储过程节点运行失败", {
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
      toast.success("存储过程节点停止请求已提交");
      setLastWorkflowInstanceId(null);
    } catch (error) {
      toast.error("停止存储过程节点失败", {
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

      const nextForm = parseProcedureTaskForm(latestTask.taskParams);
      const nextCommonSettings = parseTaskCommonSettings(latestTask);
      setCurrentTask(latestTask);
      setForm(nextForm);
      setBaselineForm(nextForm);
      setCommonSettings(nextCommonSettings);
      setBaselineCommonSettings(nextCommonSettings);
      await queryClient.invalidateQueries({ queryKey: ["data-development", "workflow-definition"] });
      toast.success("存储过程节点配置已刷新");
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
      taskType="PROCEDURE"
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
          idPrefix={"procedure-" + currentTask.code}
          localParams={form.localParams}
          onLocalParamsChange={(localParams) => updateField("localParams", localParams)}
          localParamTypeOptions={PROCEDURE_PARAM_TYPE_OPTIONS}
          hideOutputValue
          disabled={readOnly}
        />
      }
      runConfig={
        <TaskCommonSettingsSection
          id="procedure-run-config"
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
        <ProcedureTaskWorkspace
          form={effectiveForm}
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
