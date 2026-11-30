import { useEffect, useMemo, useState, type ReactNode } from "react";
import { useQueryClient } from "@tanstack/react-query";
import type { WorkflowTaskRecord } from "@/service/workflow/definition";
import { getWorkflowDefinition } from "@/service/workflow/definition";
import {
  startWorkflowInstance,
  stopWorkflowInstance,
} from "@/service/workflow/execution";
import {
  CollapseSection,
  Input,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  toast,
} from "@yak-ops/yak-ui";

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
import {
  buildGrpcTaskParams,
  GRPC_STATUS_CODES,
  parseGrpcTaskForm,
  validateGrpcTaskForm,
  type GrpcTaskForm,
  type GrpcTaskUpdateField,
} from "./adapter";
import { GrpcJsonCodeEditor } from "./grpc-json-code-editor";

type GrpcTaskEditorProps = {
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

function GrpcField({
  label,
  children,
  required = false,
}: {
  label: string;
  children: ReactNode;
  required?: boolean;
}) {
  return (
    <div className="min-w-0 space-y-1.5">
      <label className="block text-xs font-medium text-[#344054]">
        {label}{required ? <span className="ml-1 text-[#d92d20]">*</span> : null}
      </label>
      {children}
    </div>
  );
}

function GrpcJsonEditor({
  title,
  value,
  onChange,
  readOnly,
  height,
}: {
  title: string;
  value: string;
  onChange: (value: string) => void;
  readOnly: boolean;
  height: string;
}) {
  return (
    <div className="overflow-hidden rounded-md border border-[var(--yak-components-panel-border)] bg-white">
      <div className="flex h-8 items-center justify-between border-b border-[#edf0f3] bg-[#fafafa] px-3">
        <span className="text-xs font-medium text-[#475467]">{title}</span>
        <span className="text-[10px] text-[#98a1ad]">JSON</span>
      </div>
      <div className={["min-h-[140px] min-w-0", height].join(" ")}>
        <GrpcJsonCodeEditor
          value={value}
          readOnly={readOnly}
          onChange={onChange}
          ariaLabel={title}
        />
      </div>
    </div>
  );
}

function GrpcTaskWorkspace({
  form,
  readOnly,
  updateField,
}: {
  form: GrpcTaskForm;
  readOnly: boolean;
  updateField: GrpcTaskUpdateField;
}) {
  const checkConditionItems = {
    STATUS_CODE_DEFAULT: "默认状态码（OK）",
    STATUS_CODE_CUSTOM: "自定义状态码",
    STATUS_CODE_DESCRIPTION_CONTAIN: "状态描述包含（暂不支持）",
  };

  return (
    <div className="min-h-0 flex-1 overflow-y-auto bg-[var(--yak-components-panel-bg)] p-4">
      <div className="mx-auto max-w-[1120px] space-y-3 pb-4">
        <CollapseSection
          id="grpc-connection"
          title="连接配置"
          triggerClassName="!h-8 rounded-sm px-3"
          contentClassName="pt-3"
        >
          <div className="grid grid-cols-1 gap-3 md:grid-cols-[minmax(0,1.5fr)_minmax(220px,1fr)_minmax(160px,0.7fr)]">
            <GrpcField label="服务地址" required>
              <Input
                size="small"
                variant="outlined"
                value={form.url}
                disabled={readOnly}
                onChange={(event) => updateField("url", event.target.value)}
                placeholder="127.0.0.1:50051"
                aria-label="gRPC 服务地址"
                className="w-full"
              />
            </GrpcField>

            <GrpcField label="连接凭证">
              <Select<string>
                size="small"
                items={{
                  INSECURE: "明文连接（INSECURE）",
                  TLS_DEFAULT: "TLS（系统默认凭证）",
                }}
                value={form.channelCredentialType}
                disabled={readOnly}
                onValueChange={(value) => {
                  if (value === "INSECURE" || value === "TLS_DEFAULT") {
                    updateField("channelCredentialType", value);
                  }
                }}
              >
                <SelectTrigger variant="outlined" className="w-full" aria-label="gRPC 连接凭证">
                  <SelectValue placeholder="选择连接凭证" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="INSECURE">
                    <SelectItemText>明文连接（INSECURE）</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                  <SelectItem value="TLS_DEFAULT">
                    <SelectItemText>TLS（系统默认凭证）</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                </SelectContent>
              </Select>
            </GrpcField>

            <GrpcField label="连接超时">
              <div className="flex items-center gap-2">
                <Input
                  size="small"
                  variant="outlined"
                  type="number"
                  min={1}
                  step={1}
                  value={form.grpcConnectTimeoutMs}
                  disabled={readOnly}
                  onChange={(event) => updateField("grpcConnectTimeoutMs", event.target.value)}
                  aria-label="gRPC 连接超时"
                  className="min-w-0 flex-1"
                />
                <span className="shrink-0 text-xs text-[var(--yak-components-muted-text)]">毫秒</span>
              </div>
            </GrpcField>
          </div>
        </CollapseSection>

        <CollapseSection
          id="grpc-service-definition"
          title="Protobuf 服务定义"
          extra={<span className="text-[10px] text-[var(--yak-components-muted-text)]">JSON Descriptor</span>}
          triggerClassName="!h-8 rounded-sm px-3"
          contentClassName="space-y-2 pt-3"
        >
          <GrpcJsonEditor
            title="服务定义 JSON"
            value={form.grpcServiceDefinitionJSON}
            readOnly={readOnly}
            onChange={(value) => updateField("grpcServiceDefinitionJSON", value)}
            height="h-[300px]"
          />
        </CollapseSection>

        <CollapseSection
          id="grpc-request"
          title="RPC 调用"
          triggerClassName="!h-8 rounded-sm px-3"
          contentClassName="space-y-3 pt-3"
        >
          <div className="max-w-[560px]">
            <GrpcField label="RPC 方法" required>
              <Input
                size="small"
                variant="outlined"
                value={form.methodName}
                disabled={readOnly}
                onChange={(event) => updateField("methodName", event.target.value)}
                placeholder="ServiceName/MethodName"
                aria-label="gRPC RPC 方法"
                className="w-full"
              />
            </GrpcField>
          </div>
          <GrpcJsonEditor
            title="请求消息"
            value={form.message}
            readOnly={readOnly}
            onChange={(value) => updateField("message", value)}
            height="h-[220px]"
          />
        </CollapseSection>

        <CollapseSection
          id="grpc-response-check"
          title="响应检查"
          triggerClassName="!h-8 rounded-sm px-3"
          contentClassName="space-y-3 pt-3"
        >
          <div className="grid grid-cols-1 gap-3 md:grid-cols-[minmax(240px,360px)_minmax(220px,360px)]">
            <GrpcField label="检查方式">
              <Select<string>
                size="small"
                items={checkConditionItems}
                value={form.grpcCheckCondition}
                disabled={readOnly}
                onValueChange={(value) => {
                  if (
                    value === "STATUS_CODE_DEFAULT" ||
                    value === "STATUS_CODE_CUSTOM" ||
                    value === "STATUS_CODE_DESCRIPTION_CONTAIN"
                  ) {
                    updateField("grpcCheckCondition", value);
                  }
                }}
              >
                <SelectTrigger variant="outlined" className="w-full" aria-label="gRPC 响应检查方式">
                  <SelectValue placeholder="选择检查方式" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="STATUS_CODE_DEFAULT">
                    <SelectItemText>默认状态码（OK）</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                  <SelectItem value="STATUS_CODE_CUSTOM">
                    <SelectItemText>自定义状态码</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                  <SelectItem value="STATUS_CODE_DESCRIPTION_CONTAIN">
                    <SelectItemText>状态描述包含（暂不支持）</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                </SelectContent>
              </Select>
            </GrpcField>

            {form.grpcCheckCondition === "STATUS_CODE_CUSTOM" ? (
              <GrpcField label="期望状态码" required>
                <Select<string>
                  size="small"
                  items={Object.fromEntries(GRPC_STATUS_CODES.map((code) => [code, code]))}
                  value={form.condition}
                  disabled={readOnly}
                  onValueChange={(value) => updateField("condition", value)}
                >
                  <SelectTrigger variant="outlined" className="w-full" aria-label="期望 gRPC 状态码">
                    <SelectValue placeholder="选择 gRPC 状态码" />
                  </SelectTrigger>
                  <SelectContent>
                    {GRPC_STATUS_CODES.map((code) => (
                      <SelectItem key={code} value={code}>
                        <SelectItemText>{code}</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </GrpcField>
            ) : null}
          </div>
        </CollapseSection>
      </div>
    </div>
  );
}

export function GrpcTaskEditor({
  workflowCode,
  task,
  taskName,
  isDraft,
  readOnly,
  canRun,
  onApplyTask,
  onDirtyChange,
  onBackToWorkflow,
}: GrpcTaskEditorProps) {
  const queryClient = useQueryClient();
  const { projectCode, taskGroups, taskGroupsQuery } = useTaskGroups();

  const initialForm = useMemo(() => parseGrpcTaskForm(task.taskParams), [task.taskParams]);
  const initialCommonSettings = useMemo(() => parseTaskCommonSettings(task), [task]);
  const [form, setForm] = useState<GrpcTaskForm>(initialForm);
  const [baselineForm, setBaselineForm] = useState<GrpcTaskForm>(initialForm);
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

  const updateField: GrpcTaskUpdateField = (field, value) => {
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
        taskType: "GRPC",
        taskParams: buildGrpcTaskParams(form, currentTask.taskParams),
      },
    }, null, 2);
  }, [commonSettings, currentTask, form, workflowCode]);

  const validateBeforeApply = (): boolean => {
    const validationError = validateGrpcTaskForm(form);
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
      toast.warning(error instanceof Error ? error.message : "请检查 gRPC 节点运行配置");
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
        taskType: "GRPC",
        taskParams: buildGrpcTaskParams(form, currentTask.taskParams),
      };
      if (!onApplyTask(nextTask)) return false;

      setCurrentTask(nextTask);
      setBaselineForm(form);
      setBaselineCommonSettings(commonSettings);
      toast.success("gRPC 节点配置已应用，请保存工作流");
      return true;
    } catch {
      toast.error("保存 gRPC 节点配置失败，请稍后重试");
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
      toast.success("gRPC 节点单节点运行已提交", {
        description: "工作流实例 ID：" + result.workflowInstanceId,
      });
    } catch (error) {
      toast.error("gRPC 节点运行失败", {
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
      toast.success("gRPC 节点停止请求已提交");
      setLastWorkflowInstanceId(null);
    } catch (error) {
      toast.error("停止 gRPC 节点失败", {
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
      const dag = await getWorkflowDefinition(workflowCode);
      const latestTask = dag.taskDefinitionList.find((item) => item.code === currentTask.code);
      if (!latestTask) throw new Error("节点不存在或已被删除");
      if (!onApplyTask(latestTask)) return;

      const nextForm = parseGrpcTaskForm(latestTask.taskParams);
      const nextCommonSettings = parseTaskCommonSettings(latestTask);
      setCurrentTask(latestTask);
      setForm(nextForm);
      setBaselineForm(nextForm);
      setCommonSettings(nextCommonSettings);
      setBaselineCommonSettings(nextCommonSettings);
      await queryClient.invalidateQueries({ queryKey: ["data-development", "workflow-definition"] });
      toast.success("gRPC 节点配置已刷新");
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
      taskType="GRPC"
      workflowCode={workflowCode}
      activeView={activeView}
      onActiveViewChange={setActiveView}
      isDirty={isDirty}
      saving={saving}
      running={running}
      stopping={stopping}
      refreshing={refreshing}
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
          idPrefix={"grpc-" + currentTask.code}
          localParams={form.localParams}
          onLocalParamsChange={(localParams) => updateField("localParams", localParams)}
          allowOutputParams={false}
          disabled={readOnly}
        />
      }
      runConfig={
        <TaskCommonSettingsSection
          id="grpc-run-config"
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
        <GrpcTaskWorkspace
          form={form}
          readOnly={readOnly}
          updateField={updateField}
        />
      )}
    </NodeEditorFrame>
  );
}
