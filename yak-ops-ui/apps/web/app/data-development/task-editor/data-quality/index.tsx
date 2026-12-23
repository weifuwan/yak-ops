import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { Alert, CollapseSection } from "@yak-ops/yak-ui";

import { DataSyncSearchableSelect } from "@/app/data-sync/components/searchable-select";
import { useWorkspace } from "@/hooks/use-workspace";
import { listAllQualityMonitors } from "@/service/data-quality";
import type { WorkflowTaskRecord } from "@/service/workflow/definition";

import { LogicTaskEditor, type LogicTaskFormProps } from "../logic/shared/logic-task-editor";
import { useGenericLogicTaskRunConfig } from "../logic/shared/use-generic-logic-run-config";

function DataQualityField({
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
        {label}
        {required ? <span className="ml-1 text-[var(--yak-color-danger)]">*</span> : null}
      </span>
      <div className="min-w-0 max-w-[760px]">{children}</div>
    </div>
  );
}

function DataQualityTaskForm(
  props: LogicTaskFormProps & {
    projectCode: string;
  },
) {
  const { params, onChange, disabled, projectCode } = props;
  const monitorsQuery = useQuery({
    queryKey: ["data-quality", "task-node-monitors", projectCode],
    queryFn: ({ signal }) => listAllQualityMonitors({}, signal),
    enabled: Boolean(projectCode),
    staleTime: 30_000,
  });
  const monitors = monitorsQuery.data ?? [];
  const monitorId = Number(params.monitorId);
  const selectedMonitor = monitors.find((monitor) => monitor.id === monitorId);

  return (
    <div className="space-y-3">
      <CollapseSection
        id="data-quality-monitor"
        title="质量监控"
        triggerClassName="!h-8 rounded-sm px-3"
        contentClassName="space-y-3 pt-3"
      >
        <DataQualityField label="质量监控" required>
          <DataSyncSearchableSelect
            value={monitorId > 0 ? String(monitorId) : null}
            options={monitors.map((monitor) => ({
              value: String(monitor.id),
              label: `${monitor.monitorName}（${monitor.tableName || monitor.dimensionTableId}）`,
              searchText: `${monitor.monitorName} ${monitor.tableName ?? ""} ${monitor.dimensionTableId}`,
            }))}
            placeholder={
              monitorsQuery.isPending
                ? "正在加载质量监控..."
                : monitorsQuery.isError
                  ? "质量监控列表加载失败"
                  : "请选择质量监控"
            }
            searchPlaceholder="搜索质量监控名称或模型"
            emptyText="暂无质量监控"
            disabled={disabled || monitorsQuery.isPending || monitorsQuery.isError}
            refreshing={monitorsQuery.isFetching}
            onRefresh={() => void monitorsQuery.refetch()}
            onValueChange={(value) =>
              onChange({
                ...params,
                monitorId: value ? Number(value) : undefined,
              })
            }
          />
        </DataQualityField>
        {monitorsQuery.isError ? <Alert>质量监控列表加载失败，请刷新后重试。</Alert> : null}
        {selectedMonitor ? (
          <DataQualityField label="监控信息">
            <div className="rounded-sm border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] px-3 py-2.5 text-xs">
              <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
                <span>
                  模型：
                  <span className="ml-1 font-medium">
                    {selectedMonitor.tableName || selectedMonitor.dimensionTableId}
                  </span>
                </span>
                <span>
                  规则：{selectedMonitor.enabledRuleCount} / {selectedMonitor.ruleCount}
                </span>
                <span>
                  真实阻塞：{selectedMonitor.blockEnforcementEnabled ? "已启用" : "未启用"}
                </span>
              </div>
              <div className="mt-1 text-[11px] text-[var(--yak-components-muted-text)]">
                {selectedMonitor.blockEnforcementEnabled
                  ? "节点命中阻塞策略时将失败并阻断下游任务。"
                  : "仅记录质量结果，不阻断下游任务。"}
              </div>
            </div>
          </DataQualityField>
        ) : null}
      </CollapseSection>
    </div>
  );
}

export function DataQualityTaskEditor({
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
  const { currentWorkspace } = useWorkspace();
  const projectCode = currentWorkspace?.id ?? "";
  const runConfig = useGenericLogicTaskRunConfig(task, readOnly);

  return (
    <LogicTaskEditor
      workflowCode={workflowCode}
      task={task}
      taskName={taskName}
      taskType="DATA_QUALITY"
      readOnly={readOnly}
      runConfig={runConfig}
      onApplyTask={onApplyTask}
      onDirtyChange={onDirtyChange}
      onBackToWorkflow={onBackToWorkflow}
      validateParams={(params) => {
        const monitorId = Number(params.monitorId);
        return Number.isSafeInteger(monitorId) && monitorId > 0 ? null : "请选择一个质量监控";
      }}
    >
      {(formProps) => <DataQualityTaskForm {...formProps} projectCode={projectCode} />}
    </LogicTaskEditor>
  );
}
