import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { AlertCircle, Workflow } from "lucide-react";
import { CollapseSection } from "@yak-ops/yak-ui";

import {
  listWorkflowDefinitions,
  type WorkflowDefinitionRecord,
  type WorkflowTaskRecord,
} from "@/service/workflow/definition";

import { LogicTaskEditor, type LogicTaskFormProps } from "../shared/logic-task-editor";
import { useGenericLogicTaskRunConfig } from "../shared/use-generic-logic-run-config";
import { LogicSelect } from "../shared/logic-form-controls";
import { normalizeSubWorkflowTaskParams } from "./adapter";
import { hasSubWorkflowCycle } from "./service";

function SubWorkflowField({
  label,
  required = false,
  children,
}: {
  label: string;
  required?: boolean;
  children: ReactNode;
}) {
  return (
    <div className="grid grid-cols-[148px_minmax(0,1fr)] items-center gap-3 max-md:grid-cols-1">
      <span className="text-xs text-[var(--yak-components-field-label)]">
        {label}{required ? <span className="ml-1 text-[var(--yak-color-danger)]">*</span> : null}
      </span>
      <div className="min-w-0 max-w-[760px]">{children}</div>
    </div>
  );
}

function SubWorkflowForm({
  params,
  onChange,
  disabled,
  workflows,
  isLoading,
  isError,
}: LogicTaskFormProps & {
  workflows: WorkflowDefinitionRecord[];
  isLoading: boolean;
  isError: boolean;
}) {
  const normalized = normalizeSubWorkflowTaskParams(params);
  const selectedWorkflow = workflows.find(
    (workflow) => workflow.code === normalized.workflowDefinitionCode,
  );

  return (
    <div className="space-y-3">
      <CollapseSection
        id="sub-workflow-reference"
        title="工作流引用"
        triggerClassName="!h-8 rounded-sm px-3"
        contentClassName="space-y-3 pt-3"
      >
        <SubWorkflowField label="目标工作流" required>
          <LogicSelect
            id="sub-workflow-definition"
            value={normalized.workflowDefinitionCode > 0 ? String(normalized.workflowDefinitionCode) : ""}
            options={workflows.map((workflow) => ({
              value: String(workflow.code),
              label: workflow.name + "（" + workflow.code + "）",
            }))}
            placeholder={
              isLoading
                ? "正在加载工作流..."
                : isError
                  ? "工作流列表加载失败"
                  : "请选择子工作流"
            }
            disabled={disabled || isLoading || isError}
            onChange={(value) => onChange({
              ...params,
              workflowDefinitionCode: Number(value),
            })}
          />
        </SubWorkflowField>

        {selectedWorkflow ? (
          <div className="rounded-sm bg-[var(--yak-components-panel-bg)] p-3">
            <div className="flex items-center gap-2">
              <Workflow size={15} className="text-[var(--yak-components-muted-text)]" />
              <span className="text-xs font-semibold text-[var(--yak-components-panel-text)]">{selectedWorkflow.name}</span>
              <span className="ml-auto text-[11px] text-[var(--yak-components-muted-text)]">
                {selectedWorkflow.releaseState === "ONLINE" ? "已发布" : "未发布"}
              </span>
            </div>
            <div className="mt-2 grid grid-cols-2 gap-2 text-[11px] text-[var(--yak-components-muted-text)]">
              <span>工作流编码：{selectedWorkflow.code}</span>
              <span>版本：{selectedWorkflow.version}</span>
            </div>
          </div>
        ) : null}

        {selectedWorkflow?.releaseState !== "ONLINE" && selectedWorkflow ? (
          <div className="flex items-start gap-2 rounded-sm bg-[var(--yak-components-panel-bg)] px-3 py-2 text-[11px] leading-4 text-[var(--yak-components-muted-text)]">
            <AlertCircle size={14} className="mt-0.5 shrink-0" />
            当前子工作流尚未发布，请先发布可执行版本。
          </div>
        ) : null}
      </CollapseSection>
    </div>
  );
}

export function SubWorkflowEditor({
  workflowCode,
  task,
  taskName,
  readOnly,
  onApplyTask,
  onDirtyChange,
  onBackToWorkflow,
}: {
  workflowCode: number;
  task: WorkflowTaskRecord;
  taskName: string;
  readOnly: boolean;
  onApplyTask: (task: WorkflowTaskRecord) => boolean;
  onDirtyChange: (dirty: boolean) => void;
  onBackToWorkflow: () => void;
}) {
  const runConfig = useGenericLogicTaskRunConfig(task, readOnly);
  const workflowsQuery = useQuery({
    queryKey: ["workflow-logic-sub-workflows", task.projectCode],
    queryFn: () => listWorkflowDefinitions({ pageNo: 1, pageSize: 200 }),
    staleTime: 60_000,
  });
  const workflows = (workflowsQuery.data?.totalList ?? []).filter(
    (workflow) => workflow.code !== workflowCode,
  );

  return (
    <LogicTaskEditor
      workflowCode={workflowCode}
      task={task}
      taskName={taskName}
      taskType="SUB_WORKFLOW"
      readOnly={readOnly}
      runConfig={runConfig}
      onApplyTask={onApplyTask}
      onDirtyChange={onDirtyChange}
      onBackToWorkflow={onBackToWorkflow}
      validateParams={async (value) => {
        const selectedCode = normalizeSubWorkflowTaskParams(value).workflowDefinitionCode;
        if (selectedCode <= 0) return "请选择一个子工作流";
        if (selectedCode === workflowCode) return "不能将当前工作流设置为自己的子工作流";
        const cycle = await hasSubWorkflowCycle(workflowCode, selectedCode);
        return cycle ? "检测到子工作流存在循环引用，请调整工作流依赖关系" : null;
      }}
    >
      {(formProps) => (
        <SubWorkflowForm
          {...formProps}
          workflows={workflows}
          isLoading={workflowsQuery.isPending}
          isError={workflowsQuery.isError}
        />
      )}
    </LogicTaskEditor>
  );
}
