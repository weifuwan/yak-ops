import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { AlertCircle, Workflow } from "lucide-react";
import { CollapseSection } from "@yak-ops/yak-ui";
import { DataSyncSearchableSelect } from "@/app/data-sync/components/searchable-select";

import {
  listWorkflowDefinitions,
  type WorkflowDefinitionRecord,
  type WorkflowTaskRecord,
} from "@/service/workflow/definition";

import { LogicTaskEditor, type LogicTaskFormProps } from "../shared/logic-task-editor";
import { useGenericLogicTaskRunConfig } from "../shared/use-generic-logic-run-config";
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
          <DataSyncSearchableSelect
            value={normalized.workflowDefinitionCode > 0 ? String(normalized.workflowDefinitionCode) : null}
            options={workflows.map((workflow) => ({
              value: String(workflow.code),
              label: workflow.name + "（" + workflow.code + "）",
              status: workflow.releaseState === "ONLINE" ? "已发布" : "未发布",
              statusTone: workflow.releaseState === "ONLINE" ? "success" : "warning",
              searchText: workflow.name + " " + workflow.code,
              icon: <Workflow size={14} className="text-[var(--yak-components-muted-text)]" />,
            }))}
            placeholder={
              isLoading
                ? "正在加载工作流..."
                : isError
                  ? "工作流列表加载失败"
                  : "请选择子工作流"
            }
            searchPlaceholder="搜索工作流名称或编码"
            emptyText="没有找到匹配的工作流"
            disabled={disabled || isLoading || isError}
            onValueChange={(value) => onChange({
              ...params,
              workflowDefinitionCode: Number(value),
            })}
          />
        </SubWorkflowField>

        {selectedWorkflow ? (
          <div className="grid grid-cols-[148px_minmax(0,1fr)] gap-3 max-md:grid-cols-1">
            <div />
            <div className="min-w-0 max-w-[760px]">
              <div className="rounded-sm border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] px-3 py-2.5">
                <div className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1">
                  <Workflow size={15} className="shrink-0 text-[var(--yak-components-muted-text)]" />
                  <span className="min-w-0 flex-1 truncate text-xs font-semibold text-[var(--yak-components-panel-text)]">
                    {selectedWorkflow.name}
                  </span>
                  <span
                    className={
                      selectedWorkflow.releaseState === "ONLINE"
                        ? "shrink-0 rounded-sm bg-emerald-50 px-2 py-0.5 text-[10px] text-emerald-700"
                        : "shrink-0 rounded-sm bg-amber-50 px-2 py-0.5 text-[10px] text-amber-700"
                    }
                  >
                    {selectedWorkflow.releaseState === "ONLINE" ? "已发布" : "未发布"}
                  </span>
                </div>
                <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 border-t border-[var(--yak-components-panel-border)] pt-2 text-[11px] text-[var(--yak-components-muted-text)]">
                  <span>工作流编码 <span className="ml-1 font-medium text-[var(--yak-components-panel-text)]">{selectedWorkflow.code}</span></span>
                  <span>版本 <span className="ml-1 font-medium text-[var(--yak-components-panel-text)]">{selectedWorkflow.version}</span></span>
                </div>
                {selectedWorkflow.releaseState !== "ONLINE" ? (
                  <div className="mt-2 flex items-center gap-1.5 text-[11px] leading-4 text-[var(--yak-components-muted-text)]">
                    <AlertCircle size={13} className="shrink-0" />
                    <span>可以先保存此引用；发布父工作流前，需要先发布该子工作流。</span>
                  </div>
                ) : null}
              </div>
            </div>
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
