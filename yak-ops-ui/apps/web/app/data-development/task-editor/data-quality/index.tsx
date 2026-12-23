import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { Alert, Badge, Button, CollapseSection, Table, type TableColumns } from "@yak-ops/yak-ui";
import { Link } from "react-router-dom";

import { DataSyncSearchableSelect } from "@/app/data-sync/components/searchable-select";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  getQualityMonitor,
  listAllQualityMonitors,
  type DataQualityMonitor,
  type DataQualityRule,
} from "@/service/data-quality";
import {
  describeThresholds,
  POLICY_COMBO_LABELS,
  RULE_SCOPE_LABELS,
  SEVERITY_LABELS,
  resultLabel,
  resultTone,
} from "@/service/data-quality/presentation";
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

function MonitorInfoItem({
  label,
  children,
  className,
}: {
  label: string;
  children: ReactNode;
  className?: string;
}) {
  return (
    <div className={className}>
      <div className="text-[11px] leading-4 text-[var(--yak-components-muted-text)]">{label}</div>
      <div className="mt-0.5 break-words text-[12px] leading-5 text-[var(--yak-components-panel-text)]">
        {children}
      </div>
    </div>
  );
}

function formatPolicy(policy: string[] | null | undefined) {
  if (!policy || policy.length === 0) return "未配置";
  return policy.map((item) => POLICY_COMBO_LABELS[item] ?? item).join("、");
}

function monitorSearchText(monitor: DataQualityMonitor) {
  return [
    monitor.monitorName,
    monitor.dimensionTableName,
    monitor.tableCnName,
    monitor.dimensionTableId,
    monitor.tableName,
    monitor.datasourceName,
    monitor.ownerName,
    monitor.description,
  ]
    .filter(Boolean)
    .join(" ");
}

const ruleColumns: TableColumns<DataQualityRule> = [
  {
    key: "ruleName",
    title: "规则名称",
    minWidth: 190,
    render: (_value, record) => (
      <div className="min-w-0">
        <div className="truncate text-xs font-medium">{record.ruleName}</div>
        <div className="truncate text-[11px] text-[var(--yak-components-muted-text)]">
          {RULE_SCOPE_LABELS[record.ruleScope] ?? record.ruleScope}
          {record.fieldName ? ` · ${record.fieldName}` : ""}
        </div>
      </div>
    ),
  },
  {
    key: "threshold",
    title: "规则模板 / 阈值",
    minWidth: 230,
    render: (_value, record) => {
      const thresholdText =
        record.thresholdSummary || describeThresholds(record.templateName, record.thresholds);
      return (
        <div className="min-w-0 text-xs">
          <div className="truncate">{record.templateName}</div>
          <div
            className="truncate text-[11px] text-[var(--yak-components-muted-text)]"
            title={thresholdText}
          >
            {thresholdText}
          </div>
        </div>
      );
    },
  },
  {
    key: "severity",
    title: "重要程度",
    width: 88,
    render: (_value, record) => (
      <Badge tone={record.severity === "STRONG" ? "danger" : "neutral"}>
        {SEVERITY_LABELS[record.severity] ?? record.severity}
      </Badge>
    ),
  },
  {
    key: "enabled",
    title: "状态",
    width: 72,
    render: (_value, record) => (
      <Badge tone={record.enabled ? "success" : "neutral"}>
        {record.enabled ? "启用" : "停用"}
      </Badge>
    ),
  },
];

function DataQualityTaskForm(
  props: LogicTaskFormProps & {
    projectCode: string;
  },
) {
  const { params, onChange, disabled, projectCode } = props;
  const rawMonitorId = Number(params.monitorId);
  const monitorId =
    Number.isSafeInteger(rawMonitorId) && rawMonitorId > 0 ? rawMonitorId : undefined;
  const monitorsQuery = useQuery({
    queryKey: ["data-quality", "task-node-monitors", projectCode],
    queryFn: ({ signal }) => listAllQualityMonitors({}, signal),
    enabled: Boolean(projectCode),
    staleTime: 30_000,
  });
  const monitorDetailQuery = useQuery({
    queryKey: ["data-quality", "task-node-monitor-detail", projectCode, monitorId],
    queryFn: ({ signal }) => getQualityMonitor(monitorId as number, signal),
    enabled: Boolean(projectCode && monitorId),
    staleTime: 30_000,
  });
  const monitors = monitorsQuery.data ?? [];
  const selectedMonitor = monitors.find((monitor) => monitor.id === monitorId);
  const monitor = monitorDetailQuery.data ?? selectedMonitor;
  const rules = monitorDetailQuery.data?.rules ?? monitor?.rules ?? [];
  const detailLoading = Boolean(monitorId) && monitorDetailQuery.isPending;
  const monitorMissing =
    Boolean(monitorId) &&
    !monitorsQuery.isPending &&
    !monitorsQuery.isError &&
    !monitorDetailQuery.isPending &&
    !monitorDetailQuery.isError &&
    !monitor;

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
            value={monitorId ? String(monitorId) : null}
            options={monitors.map((item) => ({
              value: String(item.id),
              label: `${item.monitorName}（${
                item.tableCnName ||
                item.dimensionTableName ||
                item.tableName ||
                item.dimensionTableId
              }）`,
              searchText: monitorSearchText(item),
              status:
                item.ruleCount > 0 ? `${item.enabledRuleCount}/${item.ruleCount} 规则` : "无规则",
              statusTone:
                item.enabledRuleCount > 0 ? "success" : item.ruleCount > 0 ? "warning" : "muted",
            }))}
            placeholder={
              monitorsQuery.isPending
                ? "正在加载质量监控..."
                : monitorsQuery.isError
                  ? "质量监控列表加载失败"
                  : "请选择质量监控"
            }
            searchPlaceholder="搜索监控名称、模型、数据源或责任人"
            emptyText="暂无质量监控"
            disabled={disabled || monitorsQuery.isPending || monitorsQuery.isError}
            refreshing={monitorsQuery.isFetching}
            onRefresh={() => {
              void monitorsQuery.refetch();
              if (monitorId) void monitorDetailQuery.refetch();
            }}
            onValueChange={(value) =>
              onChange({
                ...params,
                monitorId: value ? Number(value) : undefined,
              })
            }
          />
        </DataQualityField>
        {monitorsQuery.isError ? (
          <Alert className="flex items-center justify-between gap-3">
            <span>质量监控列表加载失败，请刷新后重试。</span>
            <Button size="sm" variant="secondary" onClick={() => void monitorsQuery.refetch()}>
              重试
            </Button>
          </Alert>
        ) : null}
        {monitorMissing ? (
          <Alert>当前节点引用的质量监控不存在或已被删除，请重新选择。</Alert>
        ) : null}
        {monitor ? (
          <>
            <DataQualityField label="监控信息">
              <div className="overflow-hidden rounded-md border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)]">
                <div className="flex flex-wrap items-start justify-between gap-3 border-b border-[var(--yak-components-panel-border)] px-3 py-2.5">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-[13px] font-medium">{monitor.monitorName}</span>
                      <Badge tone={monitor.blockEnforcementEnabled ? "danger" : "neutral"}>
                        {monitor.blockEnforcementEnabled ? "真实阻塞已启用" : "仅记录结果"}
                      </Badge>
                      <Badge tone={resultTone(monitor.lastCheckResult)}>
                        最近结果：{resultLabel(monitor.lastCheckResult)}
                      </Badge>
                    </div>
                    {monitor.description ? (
                      <div className="mt-1 text-xs text-[var(--yak-components-muted-text)]">
                        {monitor.description}
                      </div>
                    ) : null}
                  </div>
                  <Link
                    to={`/data-quality/monitors/${monitor.id}/edit`}
                    target="_blank"
                    rel="noreferrer"
                    className="shrink-0 text-xs text-[var(--yak-color-primary)] hover:underline"
                  >
                    查看监控
                  </Link>
                </div>
                <div className="grid gap-x-6 gap-y-3 px-3 py-3 text-xs sm:grid-cols-2">
                  <MonitorInfoItem label="目标模型">
                    <span className="font-medium">
                      {monitor.tableCnName ||
                        monitor.dimensionTableName ||
                        monitor.dimensionTableId}
                    </span>
                    {monitor.dimensionTableName ? (
                      <span className="ml-2 text-[var(--yak-components-muted-text)]">
                        {monitor.dimensionTableName}
                      </span>
                    ) : null}
                    {monitor.dimensionTableId ? (
                      <span className="ml-2 font-mono text-[11px] text-[var(--yak-components-muted-text)]">
                        {monitor.dimensionTableId}
                      </span>
                    ) : null}
                  </MonitorInfoItem>
                  <MonitorInfoItem label="数据源 / 物理表">
                    {monitor.datasourceName ||
                      (monitor.datasourceId ? `数据源 #${monitor.datasourceId}` : "—")}
                    <span className="mx-1 text-[var(--yak-components-muted-text)]">/</span>
                    <span className="font-mono">
                      {[monitor.databaseName, monitor.tableName].filter(Boolean).join(".") || "—"}
                    </span>
                  </MonitorInfoItem>
                  <MonitorInfoItem label="责任人">
                    {monitor.ownerName || "—"}
                    {monitor.tableOwner && monitor.tableOwner !== monitor.ownerName ? (
                      <span className="ml-2 text-[var(--yak-components-muted-text)]">
                        表责任人：{monitor.tableOwner}
                      </span>
                    ) : null}
                  </MonitorInfoItem>
                  <MonitorInfoItem label="规则">
                    {monitor.enabledRuleCount} / {monitor.ruleCount} 条启用
                  </MonitorInfoItem>
                  <MonitorInfoItem label="阻塞策略">
                    {monitor.blockEnforcementEnabled
                      ? formatPolicy(monitor.blockPolicy)
                      : "不阻断下游任务"}
                  </MonitorInfoItem>
                  <MonitorInfoItem label="告警策略">
                    {formatPolicy(monitor.alertPolicy)}
                  </MonitorInfoItem>
                  <MonitorInfoItem label="数据范围" className="sm:col-span-2">
                    <span className="font-mono">{monitor.whereClause || "全表"}</span>
                  </MonitorInfoItem>
                  <MonitorInfoItem label="对比数据集" className="sm:col-span-2">
                    {monitor.compareDatasets && monitor.compareDatasets.length > 0
                      ? monitor.compareDatasets
                          .map((dataset) => `${dataset.compareName}（${dataset.dimensionTableId}）`)
                          .join("、")
                      : "未配置"}
                  </MonitorInfoItem>
                  {monitor.tags && monitor.tags.length > 0 ? (
                    <MonitorInfoItem label="标签" className="sm:col-span-2">
                      <span className="flex flex-wrap gap-1.5">
                        {monitor.tags.map((tag) => (
                          <Badge key={tag.id} tone="neutral">
                            {tag.tagName}
                          </Badge>
                        ))}
                      </span>
                    </MonitorInfoItem>
                  ) : null}
                </div>
              </div>
            </DataQualityField>
            <DataQualityField label="规则明细">
              <CollapseSection
                id="data-quality-monitor-rules"
                title={`检查规则（${rules.length}）`}
                triggerClassName="!h-8 rounded-sm px-3"
                contentClassName="pt-3"
              >
                {detailLoading ? (
                  <div className="py-6 text-center text-xs text-[var(--yak-components-muted-text)]">
                    正在加载检查规则...
                  </div>
                ) : monitorDetailQuery.isError ? (
                  <Alert className="flex items-center justify-between gap-3">
                    <span>质量监控详情加载失败，请重试。</span>
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={() => void monitorDetailQuery.refetch()}
                    >
                      重试
                    </Button>
                  </Alert>
                ) : (
                  <Table<DataQualityRule>
                    columns={ruleColumns}
                    dataSource={rules}
                    rowKey="id"
                    size="small"
                    bordered
                    pagination={false}
                    scroll={{ y: 280 }}
                    emptyText="该质量监控暂无检查规则"
                  />
                )}
              </CollapseSection>
            </DataQualityField>
          </>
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
