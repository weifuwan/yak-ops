import { useQuery } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  SectionCard,
  Skeleton,
  Table,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";

import {
  getQualityMonitor,
  listQualityExecutions,
  type DataQualityMonitor,
  type DataQualityMonitorRule,
} from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { DataQualityExecutionTable } from "../../executions/execution-table";
import { WORKFLOW_WARNING_LABELS } from "@/app/components/alert-settings";
import { describeQualityRule } from "@/service/data-quality/presentation";
import {
  FAILURE_ACTION_LABELS,
  formatDateTime,
  resultLabel,
  resultTone,
  RULE_TYPE_LABELS,
  RUN_MODE_LABELS,
} from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { MonitorConfirmDialog } from "../monitor-confirm-dialog";
import { useMonitorActions, type MonitorActionKind } from "../use-monitor-actions";

function InfoRow({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="grid grid-cols-[104px_minmax(0,1fr)] gap-3 text-sm leading-6">
      <div className="text-[var(--yak-components-field-label)]">{label}</div>
      <div className="min-w-0 break-words text-[var(--yak-components-panel-text)]">{children}</div>
    </div>
  );
}

export function DataQualityMonitorDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const scope = useQualityScope();
  const monitorId = id ? Number(id) : undefined;
  const validId = Boolean(monitorId && Number.isSafeInteger(monitorId) && monitorId > 0);
  const [pendingConfirm, setPendingConfirm] = useState<{
    kind: Exclude<MonitorActionKind, "enable">;
    monitor: DataQualityMonitor;
  }>();
  const actions = useMonitorActions(scope);

  const query = useQuery({
    queryKey: qualityKeys.monitor(scope, monitorId ?? "invalid"),
    queryFn: ({ signal }) => getQualityMonitor(monitorId as number, signal),
    enabled: Boolean(scope && validId),
    refetchInterval: (current) =>
      current.state.data?.activeExecution || current.state.data?.lastResult === "RUNNING"
        ? 3000
        : false,
  });
  const executionQuery = useQuery({
    queryKey: [...qualityKeys.monitor(scope, monitorId ?? "invalid"), "executions"],
    queryFn: ({ signal }) => listQualityExecutions({ pageNo: 1, pageSize: 5, monitorId }, signal),
    enabled: Boolean(scope && validId),
    refetchInterval: (current) =>
      current.state.data?.totalList.some(
        (execution) =>
          execution.executionStatus === "WAITING" || execution.executionStatus === "RUNNING",
      )
        ? 3000
        : false,
  });

  if (!validId) {
    return (
      <QualityPageShell title="质量监控详情">
        <QualityLoadError
          message="监控编号无效"
          actionLabel="返回列表"
          onRetry={() => navigate("/data-quality/monitors")}
        />
      </QualityPageShell>
    );
  }
  if (query.isError) {
    return (
      <QualityPageShell title="质量监控详情">
        <QualityLoadError
          message={query.error instanceof Error ? query.error.message : "监控详情加载失败"}
          onRetry={() => void query.refetch()}
        />
      </QualityPageShell>
    );
  }
  if (query.isPending || !query.data) {
    return (
      <QualityPageShell title="质量监控详情">
        <div className="space-y-3">
          <Skeleton className="h-24 rounded-md" />
          <Skeleton className="h-56 rounded-md" />
        </div>
      </QualityPageShell>
    );
  }
  const monitor = query.data;
  const busy = actions.pending;

  const rules: DataQualityMonitorRule[] = monitor.rules ?? [];
  const ruleColumns: TableColumns<DataQualityMonitorRule> = [
    { key: "ruleName", title: "规则名称", dataIndex: "ruleName", minWidth: 180, ellipsis: true },
    {
      key: "ruleType",
      title: "类型",
      dataIndex: "ruleType",
      width: 120,
      render: (value) => RULE_TYPE_LABELS[value as keyof typeof RULE_TYPE_LABELS] ?? String(value),
    },
    {
      key: "columnName",
      title: "字段",
      dataIndex: "columnName",
      width: 150,
      render: (value) => (value ? String(value) : "—"),
    },
    {
      key: "condition",
      title: "条件",
      minWidth: 220,
      render: (_value, record) => (
        <span className="block truncate font-mono text-xs" title={describeQualityRule(record)}>
          {describeQualityRule(record)}
        </span>
      ),
    },
    {
      key: "enabled",
      title: "状态",
      dataIndex: "enabled",
      width: 84,
      render: (value) => (
        <Badge tone={value === false ? "neutral" : "success"}>
          {value === false ? "已停用" : "已启用"}
        </Badge>
      ),
    },
  ];

  const settings = monitor.settings;

  return (
    <QualityPageShell
      title={
        <div className="flex flex-wrap items-center gap-2">
          <span>{monitor.monitorName}</span>
          <Badge tone={monitor.enabled ? "success" : "neutral"}>
            {monitor.enabled ? "已启用" : "已停用"}
          </Badge>
          <Badge tone={resultTone(monitor.lastResult)}>{resultLabel(monitor.lastResult)}</Badge>
          {monitor.stale ? <Badge tone="warning">快照过期</Badge> : null}
        </div>
      }
      extra={
        <div className="flex flex-wrap items-center gap-2">
          <Link
            to="/data-quality/monitors"
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-components-muted-text)] hover:bg-[var(--yak-color-hover)]"
          >
            返回列表
          </Link>
          {monitor.enabled ? (
            <>
              <Button
                size="sm"
                variant="primary"
                isPending={actions.pendingKey === `${monitor.id}:run`}
                isDisabled={busy || monitor.activeExecution || monitor.lastResult === "RUNNING"}
                onClick={() => setPendingConfirm({ kind: "run", monitor })}
              >
                手动执行
              </Button>
              <Button
                size="sm"
                variant="secondary"
                isPending={actions.pendingKey === `${monitor.id}:disable`}
                isDisabled={busy}
                onClick={() => setPendingConfirm({ kind: "disable", monitor })}
              >
                停用
              </Button>
            </>
          ) : (
            <>
              <Link
                to={`/data-quality/monitors/${monitor.id}/edit`}
                className="inline-flex h-7 items-center rounded border border-[var(--yak-components-control-border)] px-3 text-xs text-[var(--yak-components-panel-text)] hover:bg-[var(--yak-color-hover)]"
              >
                编辑
              </Link>
              <Button
                size="sm"
                variant="primary"
                isPending={actions.pendingKey === `${monitor.id}:enable`}
                isDisabled={busy}
                onClick={() => actions.execute({ kind: "enable", monitor })}
              >
                启用
              </Button>
              <Button
                size="sm"
                variant="danger-soft"
                isPending={actions.pendingKey === `${monitor.id}:delete`}
                isDisabled={busy}
                onClick={() => setPendingConfirm({ kind: "delete", monitor })}
              >
                删除
              </Button>
            </>
          )}
          <Button
            size="sm"
            variant="ghost"
            onClick={() => {
              void query.refetch();
              void executionQuery.refetch();
            }}
          >
            刷新
          </Button>
        </div>
      }
    >
      <div className="min-h-0 flex-1 space-y-4 overflow-y-auto">
        {monitor.stale ? (
          <Alert>
            模型已更新发布，当前监控使用创建或上次保存时的发布快照运行。停用后可编辑并刷新目标快照。
          </Alert>
        ) : null}
        <div className="grid gap-4 xl:grid-cols-2">
          <SectionCard title="监控信息">
            <div className="space-y-1">
              <InfoRow label="监控名称">{monitor.monitorName}</InfoRow>
              <InfoRow label="说明">{monitor.description || "—"}</InfoRow>
              <InfoRow label="责任人">{monitor.owner}</InfoRow>
              <InfoRow label="目标模型">
                {monitor.dimensionTableName || monitor.tableCnName || monitor.dimensionTableId}
                <span className="ml-1 text-xs text-[var(--yak-components-muted-text)]">
                  ({monitor.dimensionTableId})
                </span>
              </InfoRow>
              <InfoRow label="物理目标">
                {monitor.datasourceName ?? `数据源 #${monitor.datasourceId}`}
                {" · "}
                {[monitor.databaseName, monitor.tableName].filter(Boolean).join(".")}
              </InfoRow>
              <InfoRow label="发布快照">
                {monitor.publishId}
                {monitor.latestPublishId && monitor.publishId !== monitor.latestPublishId
                  ? ` · 最新 ${monitor.latestPublishId}`
                  : ""}
              </InfoRow>
              <InfoRow label="数据范围">
                <span className="font-mono text-xs">{monitor.whereClause || "—"}</span>
              </InfoRow>
              <InfoRow label="最近运行">
                {monitor.lastExecutionNo ? (
                  <Link
                    to={`/data-quality/executions/${encodeURIComponent(monitor.lastExecutionNo)}`}
                    className="text-[var(--yak-color-primary)] hover:underline"
                  >
                    {formatDateTime(monitor.lastRunTime)}
                  </Link>
                ) : (
                  "尚未执行"
                )}
              </InfoRow>
              <InfoRow label="更新时间">{formatDateTime(monitor.updateTime)}</InfoRow>
            </div>
          </SectionCard>

          <SectionCard title="执行与调度">
            <div className="space-y-1">
              <InfoRow label="运行方式">
                {settings ? RUN_MODE_LABELS[settings.runMode] : "仅手动执行"}
              </InfoRow>
              <InfoRow label="Cron 表达式">
                <span className="font-mono text-xs">{settings?.cronExpression || "—"}</span>
              </InfoRow>
              <InfoRow label="时区">{settings?.scheduleTimezone || "—"}</InfoRow>
              <InfoRow label="失败策略">
                {settings ? FAILURE_ACTION_LABELS[settings.ruleFailureAction] : "—"}
              </InfoRow>
              <InfoRow label="通知策略">
                {settings?.warningType && settings.warningType !== "NONE"
                  ? `${WORKFLOW_WARNING_LABELS[settings.warningType] ?? settings.warningType} · 通知组 #${settings.warningGroupId ?? "—"}`
                  : "不通知"}
              </InfoRow>
              <InfoRow label="Worker 分组">{settings?.workerGroup || "default"}</InfoRow>
              <InfoRow label="租户">{settings?.tenantCode || "default"}</InfoRow>
              <InfoRow label="版本">
                V{monitor.revision} · 任务 {monitor.taskCode} · 工作流{" "}
                {monitor.workflowDefinitionCode}
              </InfoRow>
            </div>
          </SectionCard>
        </div>

        <SectionCard title={`检查规则（${rules.length}）`}>
          <Table<DataQualityMonitorRule>
            columns={ruleColumns}
            dataSource={rules}
            rowKey={(record) => record.id ?? record.ruleName}
            size="small"
            bordered
            pagination={false}
            emptyText="暂无检查规则"
          />
        </SectionCard>

        <section className="space-y-2">
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-medium text-[var(--yak-components-panel-text)]">
              最近执行
            </h2>
            <Link
              to={`/data-quality/executions?monitorId=${monitor.id}`}
              className="text-xs text-[var(--yak-color-primary)] hover:underline"
            >
              查看该监控全部执行
            </Link>
          </div>
          {executionQuery.isError ? (
            <QualityLoadError
              message={
                executionQuery.error instanceof Error
                  ? executionQuery.error.message
                  : "执行记录加载失败"
              }
              onRetry={() => void executionQuery.refetch()}
            />
          ) : (
            <DataQualityExecutionTable
              records={executionQuery.data?.totalList ?? []}
              loading={executionQuery.isPending}
              emptyText="该监控暂无执行记录"
            />
          )}
        </section>
      </div>

      {pendingConfirm ? (
        <MonitorConfirmDialog
          action={{ kind: pendingConfirm.kind, monitorName: pendingConfirm.monitor.monitorName }}
          pending={actions.pending}
          onClose={() => {
            if (!actions.pending) setPendingConfirm(undefined);
          }}
          onConfirm={() => {
            actions.execute(
              { kind: pendingConfirm.kind, monitor: pendingConfirm.monitor },
              {
                onSuccess: () => {
                  setPendingConfirm(undefined);
                  if (pendingConfirm.kind === "delete") {
                    navigate("/data-quality/monitors", { replace: true });
                  }
                },
              },
            );
          }}
        />
      ) : null}
    </QualityPageShell>
  );
}
