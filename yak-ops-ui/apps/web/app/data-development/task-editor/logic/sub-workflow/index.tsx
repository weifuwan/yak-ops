import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { Alert, CollapseSection } from "@yak-ops/yak-ui";
import { DataSyncSearchableSelect } from "@/app/data-sync/components/searchable-select";
import { listDataSyncTaskNames } from "@/service/data-sync";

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
  dataSyncTaskNames,
}: LogicTaskFormProps & {
  workflows: WorkflowDefinitionRecord[];
  isLoading: boolean;
  isError: boolean;
  dataSyncTaskNames: Array<{ taskCode: string; name: string }>;
}) {
  const normalized = normalizeSubWorkflowTaskParams(params);
  const selectedWorkflow = workflows.find(
    (workflow) => workflow.code === normalized.workflowDefinitionCode,
  );
  const dataSyncTaskNamesByCode = new Map(
    (dataSyncTaskNames ?? []).map((item) => [item.taskCode, item.name]),
  );
  const getDataSyncTaskCode = (workflow: WorkflowDefinitionRecord) =>
    /^data_sync_(\d+)(?:-\d+)?$/i.exec(workflow.name.trim())?.[1] ?? null;
  const isOrphanedDataSyncWorkflow = (workflow: WorkflowDefinitionRecord) => {
    const taskCode = getDataSyncTaskCode(workflow);
    return taskCode !== null && !dataSyncTaskNamesByCode.has(taskCode);
  };
  const getWorkflowDisplayName = (workflow: WorkflowDefinitionRecord) => {
    const taskCode = getDataSyncTaskCode(workflow);
    if (taskCode) {
      return dataSyncTaskNamesByCode.get(taskCode)?.trim() || "数据同步任务（原任务不存在）";
    }
    return workflow.name;
  };
  const selectableWorkflows = workflows.filter(
    (workflow) => !isOrphanedDataSyncWorkflow(workflow),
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
            options={selectableWorkflows.map((workflow) => ({
              value: String(workflow.code),
              label: getWorkflowDisplayName(workflow) + "（" + workflow.code + "）",
              status: workflow.releaseState === "ONLINE" ? "已发布" : "未发布",
              statusTone: workflow.releaseState === "ONLINE" ? "success" : "warning",
              searchText: getWorkflowDisplayName(workflow) + " " + workflow.name + " " + workflow.code,
            }))}
            showStatusInValue={false}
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
                  <span className="min-w-0 flex-1 truncate text-xs font-semibold text-[var(--yak-components-panel-text)]">
                    {getWorkflowDisplayName(selectedWorkflow)}
                  </span>
                  <span
                    className={[
                      "shrink-0 text-[11px]",
                      selectedWorkflow.releaseState === "ONLINE"
                        ? "text-emerald-600"
                        : "text-amber-600",
                    ].join(" ")}
                  >
                    {selectedWorkflow.releaseState === "ONLINE" ? "已发布" : "未发布"}
                  </span>
                </div>
                <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 border-t border-[var(--yak-components-panel-border)] pt-2 text-[11px] text-[var(--yak-components-muted-text)]">
                  <span>工作流编码 <span className="ml-1 font-medium text-[var(--yak-components-panel-text)]">{selectedWorkflow.code}</span></span>
                  <span>版本 <span className="ml-1 font-medium text-[var(--yak-components-panel-text)]">{selectedWorkflow.version}</span></span>
                </div>
              </div>
              {isOrphanedDataSyncWorkflow(selectedWorkflow) ? (
                <Alert className="mt-2">
                  该数据同步任务已不存在，当前工作流引用已失效，请重新选择子工作流。
                </Alert>
              ) : selectedWorkflow.releaseState !== "ONLINE" ? (
                <Alert className="mt-2">
                  可以先保存此引用；发布父工作流前，需要先发布该子工作流。
                </Alert>
              ) : null}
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
  const dataSyncTaskNamesQuery = useQuery({
    queryKey: ["workflow-logic-sub-workflow-data-sync-task-names", task.projectCode],
    queryFn: ({ signal }) => listDataSyncTaskNames(signal),
    enabled: task.projectCode > 0,
    staleTime: 30_000,
  });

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
          isLoading={workflowsQuery.isPending || dataSyncTaskNamesQuery.isPending}
          isError={workflowsQuery.isError || dataSyncTaskNamesQuery.isError}
          dataSyncTaskNames={dataSyncTaskNamesQuery.data ?? []}
        />
      )}
    </LogicTaskEditor>
  );
}
