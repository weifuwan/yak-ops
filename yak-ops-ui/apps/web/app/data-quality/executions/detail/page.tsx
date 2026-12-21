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

import { getQualityExecution, type DataQualityRuleExecution } from "@/service/data-quality";
import { getTaskInstanceLog } from "@/service/workflow/log";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import {
  executionStatusLabel,
  executionStatusTone,
  formatDateTime,
  formatDuration,
  resultLabel,
  resultTone,
  RULE_TYPE_LABELS,
  TRIGGER_TYPE_LABELS,
} from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";

function SummaryItem({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="rounded-md border border-[var(--yak-components-panel-border)] px-3 py-2.5">
      <div className="text-xs text-[var(--yak-components-muted-text)]">{label}</div>
      <div className="mt-1 break-words text-sm font-medium text-[var(--yak-components-panel-text)]">
        {children}
      </div>
    </div>
  );
}

function TaskLogPanel({ taskInstanceId }: { taskInstanceId: number }) {
  const scope = useQualityScope();
  const [requested, setRequested] = useState(false);
  const query = useQuery({
    queryKey: ["data-quality", "task-log", scope, taskInstanceId],
    queryFn: ({ signal }) => getTaskInstanceLog(taskInstanceId, 0, 1000, signal),
    enabled: requested && Boolean(scope),
    retry: false,
  });
  const loading = query.isFetching;
  const log = query.data ? query.data.message || "暂无任务日志" : undefined;
  const error =
    query.error instanceof Error
      ? query.error.message
      : query.isError
        ? "任务日志加载失败"
        : undefined;
  return (
    <div className="space-y-2">
      <div className="flex items-center gap-2">
        <Button
          size="sm"
          variant="secondary"
          isPending={loading}
          onClick={() => {
            if (requested) void query.refetch();
            else setRequested(true);
          }}
        >
          {loading ? "加载中..." : requested ? "刷新任务日志" : "加载任务日志"}
        </Button>
        <span className="text-xs text-[var(--yak-components-muted-text)]">
          Task Instance #{taskInstanceId}
        </span>
      </div>
      {error ? <Alert>{error}</Alert> : null}
      {log !== undefined ? (
        <pre className="max-h-[360px] overflow-auto rounded-md bg-[var(--yak-color-surface-muted)] p-3 font-mono text-xs leading-5 whitespace-pre-wrap text-[var(--yak-components-panel-text)]">
          {log}
        </pre>
      ) : null}
    </div>
  );
}

export function DataQualityExecutionDetailPage() {
  const { executionNo } = useParams();
  const navigate = useNavigate();
  const scope = useQualityScope();
  const query = useQuery({
    queryKey: qualityKeys.execution(scope, executionNo ?? ""),
    queryFn: ({ signal }) => getQualityExecution(executionNo as string, signal),
    enabled: Boolean(scope && executionNo),
    refetchInterval: (current) => {
      const status = current.state.data?.executionStatus;
      return status === "WAITING" || status === "RUNNING" ? 3000 : false;
    },
  });

  if (!executionNo) {
    return (
      <QualityPageShell title="执行详情">
        <QualityLoadError
          message="执行编号无效"
          actionLabel="返回列表"
          onRetry={() => navigate("/data-quality/executions")}
        />
      </QualityPageShell>
    );
  }
  if (query.isError) {
    return (
      <QualityPageShell title="执行详情">
        <QualityLoadError
          message={query.error instanceof Error ? query.error.message : "执行详情加载失败"}
          onRetry={() => void query.refetch()}
        />
      </QualityPageShell>
    );
  }
  if (query.isPending || !query.data) {
    return (
      <QualityPageShell title="执行详情">
        <div className="space-y-3">
          <Skeleton className="h-24 rounded-md" />
          <Skeleton className="h-56 rounded-md" />
        </div>
      </QualityPageShell>
    );
  }
  const execution = query.data;
  const rules = execution.rules ?? [];
  const ruleColumns: TableColumns<DataQualityRuleExecution> = [
    { key: "ruleName", title: "规则", dataIndex: "ruleName", minWidth: 170, ellipsis: true },
    {
      key: "ruleType",
      title: "类型",
      dataIndex: "ruleType",
      width: 110,
      render: (value) =>
        value ? (RULE_TYPE_LABELS[value as keyof typeof RULE_TYPE_LABELS] ?? String(value)) : "—",
    },
    {
      key: "columnName",
      title: "字段",
      dataIndex: "columnName",
      width: 140,
      render: (value) => (value ? String(value) : "—"),
    },
    {
      key: "checkResult",
      title: "结果",
      dataIndex: "checkResult",
      width: 96,
      render: (value) => (
        <Badge tone={resultTone(value as string)}>{resultLabel(value as string)}</Badge>
      ),
    },
    {
      key: "metricValue",
      title: "指标值",
      dataIndex: "metricValue",
      width: 120,
      render: (value) => (value ? String(value) : "—"),
    },
    {
      key: "expectedValue",
      title: "期望",
      dataIndex: "expectedValue",
      width: 140,
      ellipsis: true,
      render: (value) => (value ? String(value) : "—"),
    },
    {
      key: "durationMs",
      title: "耗时",
      dataIndex: "durationMs",
      width: 88,
      render: (value) => formatDuration(value as number | null),
    },
    {
      key: "sql",
      title: "执行 SQL / 错误",
      minWidth: 260,
      render: (_value, record) => (
        <div className="min-w-0">
          {record.executedSql ? (
            <div className="truncate font-mono text-xs" title={record.executedSql}>
              {record.executedSql}
            </div>
          ) : null}
          {record.errorMessage ? (
            <div
              className="truncate text-xs text-[var(--yak-components-danger-text)]"
              title={record.errorMessage}
            >
              {record.errorMessage}
            </div>
          ) : null}
          {!record.executedSql && !record.errorMessage ? "—" : null}
        </div>
      ),
    },
  ];

  return (
    <QualityPageShell
      title={
        <div className="flex flex-wrap items-center gap-2">
          <span className="font-mono text-base">{execution.executionNo}</span>
          <Badge tone={executionStatusTone(execution.executionStatus)}>
            {executionStatusLabel(execution.executionStatus)}
          </Badge>
          <Badge tone={resultTone(execution.checkResult)}>
            {resultLabel(execution.checkResult)}
          </Badge>
        </div>
      }
      extra={
        <div className="flex items-center gap-2">
          <Link
            to="/data-quality/executions"
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-components-muted-text)] hover:bg-[var(--yak-color-hover)]"
          >
            返回执行记录
          </Link>
          <Link
            to={`/data-quality/monitors/${execution.monitorId}`}
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
          >
            查看监控
          </Link>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={query.isFetching}
            onClick={() => void query.refetch()}
          >
            刷新
          </Button>
        </div>
      }
    >
      <div className="min-h-0 flex-1 space-y-4 overflow-y-auto">
        {execution.errorMessage ? <Alert>{execution.errorMessage}</Alert> : null}

        <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
          <SummaryItem label="监控名称">{execution.monitorName}</SummaryItem>
          <SummaryItem label="目标表">
            {[execution.databaseName, execution.tableName].filter(Boolean).join(".")}
          </SummaryItem>
          <SummaryItem label="触发方式">
            {TRIGGER_TYPE_LABELS[execution.triggerType] ?? execution.triggerType}
          </SummaryItem>
          <SummaryItem label="操作人">{execution.operatorName}</SummaryItem>
          <SummaryItem label="规则结果">
            {execution.totalRules > 0
              ? `通过 ${execution.passedRules} · 未通过 ${execution.failedRules} · 异常 ${execution.errorRules} · 未运行 ${execution.notRunRules}`
              : "—"}
          </SummaryItem>
          <SummaryItem label="排队时间">{formatDateTime(execution.queuedAt)}</SummaryItem>
          <SummaryItem label="开始时间">{formatDateTime(execution.startedAt)}</SummaryItem>
          <SummaryItem label="结束时间 / 耗时">
            {formatDateTime(execution.finishedAt)} · {formatDuration(execution.durationMs)}
          </SummaryItem>
        </div>

        <SectionCard title="关联运行记录">
          <div className="flex flex-wrap items-center gap-4 text-sm">
            <span>数据源：{execution.datasourceName ?? `#${execution.datasourceId}`}</span>
            <span>
              发布快照：<span className="font-mono text-xs">{execution.publishId || "—"}</span>
            </span>
            <span>
              工作流实例：{execution.workflowInstanceId ? `#${execution.workflowInstanceId}` : "—"}
            </span>
            <span>任务实例：{execution.taskInstanceId ? `#${execution.taskInstanceId}` : "—"}</span>
            {execution.workflowInstanceId ? (
              <Link
                to="/operations/workflows/instances"
                className="text-[var(--yak-color-primary)] hover:underline"
              >
                前往工作流运维
              </Link>
            ) : null}
          </div>
          {execution.taskInstanceId ? (
            <div className="mt-3">
              <TaskLogPanel
                key={execution.taskInstanceId}
                taskInstanceId={execution.taskInstanceId}
              />
            </div>
          ) : null}
        </SectionCard>

        <SectionCard title={`规则执行明细（${rules.length}）`}>
          <Table<DataQualityRuleExecution>
            columns={ruleColumns}
            dataSource={rules}
            rowKey={(record) => record.id}
            size="small"
            bordered
            pagination={false}
            emptyText={
              execution.executionStatus === "WAITING"
                ? "任务正在排队，尚未产生规则结果"
                : "暂无规则执行明细"
            }
          />
        </SectionCard>
      </div>
    </QualityPageShell>
  );
}
