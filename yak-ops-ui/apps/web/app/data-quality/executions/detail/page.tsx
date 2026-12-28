import { useQuery, useQueryClient } from "@tanstack/react-query";
import { parseDateTime as parseWallTime } from "@internationalized/date";
import {
  Alert,
  Badge,
  Button,
  Calendar,
  type CalendarDateTime,
  DateField,
  DateI18nProvider,
  DatePicker,
  Input,
  SectionCard,
  Skeleton,
  Table,
  Tabs,
  TabsList,
  TabsPanel,
  TabsTab,
  Textarea,
  type TableColumns,
  toast,
} from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";

import {
  getQualityExecution,
  handleQualityIssue,
  listQualityRuleHistory,
  type DataQualityIssueHandling,
  type DataQualityRuleExecution,
  type DataQualityRunRecord,
} from "@/service/data-quality";
import { getTaskInstanceLog } from "@/service/workflow/log";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { ThresholdSummary } from "../../components/threshold-summary";
import {
  DISPOSITION_LABELS,
  dispositionTone,
  formatDate,
  formatDateTime,
  formatDuration,
  HANDLE_STATUS_LABELS,
  handleStatusTone,
  QUALITY_DIMENSION_LABELS,
  resultLabel,
  resultTone,
  RULE_SCOPE_LABELS,
  SEVERITY_LABELS,
  severityTone,
  TRIGGER_TYPE_LABELS_APP,
} from "../../presentation";

const HANDLING_TYPE_LABELS: Record<string, string> = {
  COMMENT: "填写处理意见",
};

function isProblemResult(result?: string | null) {
  return result === "RED" || result === "ORANGE" || result === "CHECK_FAILED";
}
import { qualityKeys, useQualityScope } from "../../query-keys";

function parsePickerTime(value: string): CalendarDateTime | null {
  if (!value) return null;
  try {
    return parseWallTime(value);
  } catch {
    return null;
  }
}

function InfoRow({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="grid grid-cols-[110px_minmax(0,1fr)] gap-2 text-xs leading-5">
      <div className="text-[var(--yak-components-muted-text)]">{label}</div>
      <div className="min-w-0 break-words text-[var(--yak-components-panel-text)]">{children}</div>
    </div>
  );
}

function TaskLogPanel({ taskInstanceId }: { taskInstanceId: number }) {
  const scope = useQualityScope();
  const query = useQuery({
    queryKey: ["data-quality", "task-log", scope, taskInstanceId],
    queryFn: ({ signal }) => getTaskInstanceLog(taskInstanceId, 0, 1000, signal),
    enabled: Boolean(scope && taskInstanceId),
    retry: false,
  });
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
          isPending={query.isFetching}
          onClick={() => void query.refetch()}
        >
          {query.isFetching ? "加载中..." : "刷新任务日志"}
        </Button>
        <span className="text-xs text-[var(--yak-components-muted-text)]">
          Task Instance #{taskInstanceId}
        </span>
      </div>
      {error ? <Alert>{error}</Alert> : null}
      {query.isPending ? <Skeleton className="h-32 rounded-md" /> : null}
      {log !== undefined ? (
        <pre className="max-h-[420px] overflow-auto rounded-md bg-[var(--yak-color-surface-muted)] p-3 font-mono text-xs leading-5 whitespace-pre-wrap text-[var(--yak-components-panel-text)]">
          {log}
        </pre>
      ) : null}
    </div>
  );
}

export function DataQualityExecutionDetailPage() {
  const { executionNo } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const [detailTab, setDetailTab] = useState("current");
  const [ruleFilter, setRuleFilter] = useState("");
  const [historyStart, setHistoryStart] = useState("");
  const [historyEnd, setHistoryEnd] = useState("");
  const [handlingContent, setHandlingContent] = useState("");
  const [handlingError, setHandlingError] = useState<string>();
  const [submittingHandling, setSubmittingHandling] = useState(false);

  const executionQuery = useQuery({
    queryKey: qualityKeys.execution(scope, executionNo ?? ""),
    queryFn: ({ signal }) => getQualityExecution(executionNo as string, signal),
    enabled: Boolean(scope && executionNo),
    refetchInterval: (current) =>
      current.state.data?.executionStatus === "WAITING" ||
      current.state.data?.executionStatus === "RUNNING"
        ? 3000
        : false,
  });
  const execution = executionQuery.data;
  const rules = useMemo(() => execution?.rules ?? [], [execution]);
  const selectedRuleIdParam = Number(search.get("ruleId"));
  const selectedRuleId =
    search.get("ruleId") && Number.isSafeInteger(selectedRuleIdParam)
      ? selectedRuleIdParam
      : undefined;
  const selectedRule =
    rules.find((rule) => rule.ruleId === selectedRuleId) ??
    rules.find((rule) => rule.id === selectedRuleId) ??
    rules[0];
  const filteredRules = useMemo(() => {
    const keyword = ruleFilter.trim().toLowerCase();
    if (!keyword) return rules;
    return rules.filter(
      (rule) =>
        rule.ruleName.toLowerCase().includes(keyword) ||
        String(rule.ruleId ?? "").includes(keyword),
    );
  }, [ruleFilter, rules]);

  const historyQuery = useQuery({
    queryKey: [
      ...(selectedRule?.ruleId
        ? qualityKeys.ruleHistory(scope, selectedRule.ruleId)
        : ["data-quality", scope, "rule-history", "none"]),
      historyStart,
      historyEnd,
    ],
    queryFn: ({ signal }) =>
      listQualityRuleHistory(
        selectedRule?.ruleId as number,
        {
          pageNo: 1,
          pageSize: 20,
          startTime: historyStart ? `${historyStart}:00` : undefined,
          endTime: historyEnd ? `${historyEnd}:00` : undefined,
        },
        signal,
      ),
    enabled: Boolean(scope && detailTab === "history" && selectedRule?.ruleId),
  });

  useEffect(() => {
    setHandlingContent("");
    setHandlingError(undefined);
  }, [selectedRule?.id]);

  const submitHandling = async () => {
    if (!selectedRule) return;
    const content = handlingContent.trim();
    if (!content) {
      setHandlingError("请填写处理意见");
      return;
    }
    setSubmittingHandling(true);
    setHandlingError(undefined);
    try {
      await handleQualityIssue(selectedRule.id, { content, handlingType: "COMMENT" });
      setHandlingContent("");
      toast.success("处理意见已提交");
      await queryClient.invalidateQueries({
        queryKey: qualityKeys.execution(scope, executionNo ?? ""),
      });
      await queryClient.invalidateQueries({ queryKey: qualityKeys.ruleExecutions(scope) });
    } catch (error) {
      setHandlingError(error instanceof Error ? error.message : "提交处理意见失败");
    } finally {
      setSubmittingHandling(false);
    }
  };

  if (!executionNo) {
    return (
      <QualityPageShell title="运行详情">
        <QualityLoadError
          message="执行编号无效"
          actionLabel="返回列表"
          onRetry={() => navigate("/data-quality/executions")}
        />
      </QualityPageShell>
    );
  }
  if (executionQuery.isError) {
    return (
      <QualityPageShell title="运行详情">
        <QualityLoadError
          message={
            executionQuery.error instanceof Error
              ? executionQuery.error.message
              : "运行详情加载失败"
          }
          onRetry={() => void executionQuery.refetch()}
        />
      </QualityPageShell>
    );
  }
  if (executionQuery.isPending || !execution) {
    return (
      <QualityPageShell title="运行详情">
        <div className="space-y-3">
          <Skeleton className="h-24 rounded-md" />
          <Skeleton className="h-56 rounded-md" />
        </div>
      </QualityPageShell>
    );
  }

  const historyColumns: TableColumns<DataQualityRunRecord> = [
    {
      key: "checkResult",
      title: "校验状态",
      width: 110,
      render: (_value, record) => (
        <Badge tone={resultTone(record.checkResult)}>{resultLabel(record.checkResult)}</Badge>
      ),
    },
    {
      key: "handleStatus",
      title: "处理状态",
      width: 100,
      render: (_value, record) =>
        record.handleStatus && record.handleStatus !== "NONE" ? (
          <Badge tone={handleStatusTone(record.handleStatus)}>
            {HANDLE_STATUS_LABELS[record.handleStatus] ?? record.handleStatus}
          </Badge>
        ) : (
          "—"
        ),
    },
    {
      key: "startedAt",
      title: "运行时间",
      width: 170,
      render: (_value, record) => formatDateTime(record.startedAt ?? record.finishedAt),
    },
    {
      key: "businessDate",
      title: "业务日期",
      width: 100,
      render: (_value, record) => formatDate(record.businessDate),
    },
    {
      key: "threshold",
      title: "监控阈值",
      minWidth: 180,
      render: (_value, record) => (
        <ThresholdSummary
          templateName={record.templateName}
          summary={record.thresholdSummary}
          thresholds={record.thresholds}
        />
      ),
    },
    {
      key: "result",
      title: "质量结果",
      minWidth: 240,
      render: (_value, record) => (
        <div className="min-w-0 text-xs">
          <div>{record.resultMessage || record.errorMessage || "—"}</div>
          {record.metricValue ? (
            <div className="text-[var(--yak-components-muted-text)]">
              指标值：{record.metricValue}
            </div>
          ) : null}
        </div>
      ),
    },
    {
      key: "actions",
      title: "操作",
      width: 90,
      render: (_value, record) => (
        <Link
          to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}?ruleId=${record.ruleId ?? ""}`}
          className="text-xs text-[var(--yak-color-primary)] hover:underline"
        >
          查看
        </Link>
      ),
    },
  ];

  const handlingColumns: TableColumns<DataQualityIssueHandling> = [
    { key: "handlerName", title: "处理人", dataIndex: "handlerName", width: 120, ellipsis: true },
    {
      key: "handleTime",
      title: "处理时间",
      width: 170,
      render: (_value, record) => formatDateTime(record.handleTime),
    },
    {
      key: "handlingType",
      title: "处理类型",
      width: 120,
      render: (_value, record) => HANDLING_TYPE_LABELS[record.handlingType] ?? record.handlingType,
    },
    {
      key: "feedbackType",
      title: "反馈类型",
      width: 100,
      render: (_value, record) => record.feedbackType || "—",
    },
    {
      key: "content",
      title: "处理内容",
      minWidth: 240,
      render: (_value, record) => (
        <span className="whitespace-pre-wrap break-words text-xs">{record.content}</span>
      ),
    },
  ];

  const selectRule = (rule: DataQualityRuleExecution) => {
    const next = new URLSearchParams(search);
    if (rule.ruleId) next.set("ruleId", String(rule.ruleId));
    else next.delete("ruleId");
    setSearch(next, { replace: true });
  };

  return (
    <QualityPageShell
      title={
        <div className="flex flex-wrap items-center gap-2">
          <span>{execution.monitorName}</span>
          <Badge tone={resultTone(execution.checkResult)}>
            {resultLabel(execution.checkResult)}
          </Badge>
          <span className="text-xs font-normal text-[var(--yak-components-muted-text)]">
            {execution.executionNo}
          </span>
        </div>
      }
      extra={
        <div className="flex items-center gap-2">
          <Link
            to="/data-quality/executions"
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-components-muted-text)] hover:bg-[var(--yak-color-hover)]"
          >
            返回运行记录
          </Link>
          <Link
            to={`/data-quality/monitors/${execution.monitorId}/edit`}
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
          >
            查看监控
          </Link>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={executionQuery.isFetching}
            onClick={() => void executionQuery.refetch()}
          >
            <RefreshCw
              size={14}
              className={executionQuery.isFetching ? "animate-spin" : undefined}
            />
            刷新
          </Button>
        </div>
      }
    >
      <div className="grid shrink-0 gap-x-6 gap-y-1.5 rounded-md border border-[var(--yak-components-panel-border)] p-3 text-xs md:grid-cols-2 xl:grid-cols-3">
        <div>
          <span className="text-[var(--yak-components-muted-text)]">运行时间：</span>
          {formatDateTime(execution.startedAt ?? execution.queuedAt)}
        </div>
        <div>
          <span className="text-[var(--yak-components-muted-text)]">触发方式：</span>
          {TRIGGER_TYPE_LABELS_APP[execution.triggerType]}
        </div>
        <div>
          <span className="text-[var(--yak-components-muted-text)]">业务日期：</span>
          {formatDate(execution.businessDate)}
        </div>
        <div>
          <span className="text-[var(--yak-components-muted-text)]">关联表：</span>
          {execution.tableName}
        </div>
        <div>
          <span className="text-[var(--yak-components-muted-text)]">路径：</span>
          {execution.datasourceName ?? `数据源 #${execution.datasourceId}`} /{" "}
          {execution.databaseName}.{execution.tableName}
        </div>
        <div>
          <span className="text-[var(--yak-components-muted-text)]">数据范围：</span>
          {execution.whereClause || "全表"}
        </div>
        <div>
          <span className="text-[var(--yak-components-muted-text)]">表责任人：</span>
          {execution.tableOwner || "—"}
        </div>
        <div>
          <span className="text-[var(--yak-components-muted-text)]">监控责任人：</span>
          {execution.monitorOwner || execution.operatorName || "—"}
        </div>
        <div>
          <span className="text-[var(--yak-components-muted-text)]">问题处置：</span>
          <Badge tone={dispositionTone(execution.issueDisposition)}>
            {DISPOSITION_LABELS[execution.issueDisposition]}
          </Badge>
        </div>
        <div>
          <span className="text-[var(--yak-components-muted-text)]">问题处理：</span>
          {(execution.unhandledRules ?? 0) > 0 ? (
            <Badge tone="danger">未处理 {execution.unhandledRules}</Badge>
          ) : (
            "—"
          )}
        </div>
      </div>
      <div className="mt-3 grid min-h-0 flex-1 grid-cols-[260px_minmax(0,1fr)] gap-4 overflow-hidden">
        <div className="flex min-h-0 flex-col border-r border-[var(--yak-components-panel-border)] pr-3">
          <div className="mb-2 shrink-0">
            <Input
              size="small"
              variant="outlined"
              value={ruleFilter}
              placeholder="搜索规则名称 / ID"
              onChange={(event) => setRuleFilter(event.target.value)}
            />
          </div>
          <div className="min-h-0 flex-1 space-y-1.5 overflow-y-auto">
            {filteredRules.length === 0 ? (
              <div className="rounded-md border border-dashed border-[var(--yak-components-panel-border)] p-4 text-center text-xs text-[var(--yak-components-muted-text)]">
                {rules.length === 0 ? "暂无规则结果" : "无匹配规则"}
              </div>
            ) : (
              filteredRules.map((rule) => {
                const active = selectedRule?.id === rule.id;
                return (
                  <button
                    key={rule.id}
                    type="button"
                    className={`w-full rounded-md border px-3 py-2 text-left text-xs ${
                      active
                        ? "border-[var(--yak-color-primary)] bg-[var(--yak-color-hover)]"
                        : "border-[var(--yak-components-panel-border)] hover:bg-[var(--yak-color-hover)]"
                    }`}
                    onClick={() => selectRule(rule)}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="truncate text-[11px] text-[var(--yak-components-muted-text)]">
                        {rule.ruleId}
                      </span>
                      <Badge tone={resultTone(rule.checkResult)}>
                        {resultLabel(rule.checkResult)}
                      </Badge>
                    </div>
                    <div className="mt-1 truncate font-medium">{rule.ruleName}</div>
                    <div className="mt-0.5 truncate text-[11px] text-[var(--yak-components-muted-text)]">
                      {rule.severity ? SEVERITY_LABELS[rule.severity] : "—"} ·{" "}
                      {rule.ruleScope ? RULE_SCOPE_LABELS[rule.ruleScope] : "—"}
                      {rule.fieldName ? ` · ${rule.fieldName}` : ""}
                    </div>
                    <div className="truncate text-[11px] text-[var(--yak-components-muted-text)]">
                      {rule.templateName || "—"}
                    </div>
                  </button>
                );
              })
            )}
          </div>
        </div>
        <div className="flex min-h-0 min-w-0 flex-col">
          {selectedRule ? (
            <Tabs
              value={detailTab}
              onValueChange={setDetailTab}
              className="flex min-h-0 flex-1 flex-col"
            >
              <TabsList className="shrink-0">
                <TabsTab value="current">本次运行记录</TabsTab>
                <TabsTab value="history">历史运行记录</TabsTab>
                <TabsTab value="handling">问题处理</TabsTab>
                <TabsTab value="log">原始日志</TabsTab>
              </TabsList>
              <TabsPanel value="current" className="min-h-0 flex-1 overflow-y-auto pt-3">
                <div className="space-y-4">
                  {execution.errorMessage ? <Alert>{execution.errorMessage}</Alert> : null}
                  <SectionCard title="规则信息">
                    <div className="grid gap-x-6 gap-y-1.5 md:grid-cols-2">
                      <InfoRow label="规则名称">{selectedRule.ruleName}</InfoRow>
                      <InfoRow label="规则 ID">{selectedRule.ruleId ?? "—"}</InfoRow>
                      <InfoRow label="规则范围">
                        {selectedRule.ruleScope ? RULE_SCOPE_LABELS[selectedRule.ruleScope] : "—"}
                        {selectedRule.fieldName ? `（${selectedRule.fieldName}）` : ""}
                      </InfoRow>
                      <InfoRow label="规则模板">{selectedRule.templateName || "—"}</InfoRow>
                      <InfoRow label="重要程度">
                        {selectedRule.severity ? (
                          <Badge tone={severityTone(selectedRule.severity)}>
                            {SEVERITY_LABELS[selectedRule.severity]}
                          </Badge>
                        ) : (
                          "—"
                        )}
                      </InfoRow>
                      <InfoRow label="质量维度">
                        {selectedRule.qualityDimensionLabel ??
                          (selectedRule.qualityDimension
                            ? QUALITY_DIMENSION_LABELS[selectedRule.qualityDimension]
                            : "—")}
                      </InfoRow>
                      <InfoRow label="阈值">
                        <ThresholdSummary
                          templateName={selectedRule.templateName}
                          summary={selectedRule.thresholdSummary}
                          thresholds={selectedRule.thresholds}
                        />
                      </InfoRow>
                      <InfoRow label="问题处置">
                        <Badge tone={dispositionTone(selectedRule.issueDisposition)}>
                          {DISPOSITION_LABELS[selectedRule.issueDisposition ?? "NONE"]}
                        </Badge>
                      </InfoRow>
                      <InfoRow label="处理状态">
                        {selectedRule.handleStatus && selectedRule.handleStatus !== "NONE" ? (
                          <Badge tone={handleStatusTone(selectedRule.handleStatus)}>
                            {HANDLE_STATUS_LABELS[selectedRule.handleStatus] ??
                              selectedRule.handleStatus}
                          </Badge>
                        ) : (
                          "—"
                        )}
                      </InfoRow>
                    </div>
                  </SectionCard>
                  <SectionCard title="检测任务执行信息">
                    <div className="grid gap-x-6 gap-y-1.5 md:grid-cols-2">
                      <InfoRow label="检测触发方式">
                        {TRIGGER_TYPE_LABELS_APP[execution.triggerType]}
                      </InfoRow>
                      <InfoRow label="规则触发时间">
                        {formatDateTime(selectedRule.startedAt ?? execution.startedAt)}
                      </InfoRow>
                      <InfoRow label="业务日期">{formatDate(execution.businessDate)}</InfoRow>
                      <InfoRow label="实际开始时间">{formatDateTime(execution.startedAt)}</InfoRow>
                      <InfoRow label="实际结束时间">
                        {formatDateTime(selectedRule.finishedAt ?? execution.finishedAt)}
                      </InfoRow>
                      <InfoRow label="耗时">
                        {formatDuration(selectedRule.durationMs ?? execution.durationMs)}
                      </InfoRow>
                      {execution.taskInstanceId ? (
                        <InfoRow label="任务实例">#{execution.taskInstanceId}</InfoRow>
                      ) : null}
                      {execution.workflowInstanceId ? (
                        <InfoRow label="工作流实例">#{execution.workflowInstanceId}</InfoRow>
                      ) : null}
                    </div>
                  </SectionCard>
                  <SectionCard title="质量采集及比较状态结果">
                    <div className="space-y-2">
                      <div className="overflow-x-auto rounded-md border border-[var(--yak-components-panel-border)]">
                        <table className="w-full min-w-[620px] text-left text-xs">
                          <thead className="bg-[var(--yak-color-surface-muted)] text-[var(--yak-components-muted-text)]">
                            <tr>
                              <th className="px-3 py-2 font-medium">检测项</th>
                              <th className="px-3 py-2 font-medium">实测结果</th>
                              <th className="px-3 py-2 font-medium">阈值参照</th>
                              <th className="px-3 py-2 font-medium">结果说明</th>
                              <th className="px-3 py-2 font-medium">状态</th>
                            </tr>
                          </thead>
                          <tbody>
                            <tr className="border-t border-[var(--yak-components-panel-border)] align-top">
                              <td className="px-3 py-2">
                                {selectedRule.templateName || "—"}
                                {selectedRule.fieldName ? ` · ${selectedRule.fieldName}` : ""}
                              </td>
                              <td className="px-3 py-2 font-mono">
                                {selectedRule.metricValue || "—"}
                              </td>
                              <td className="px-3 py-2">
                                <ThresholdSummary
                                  templateName={selectedRule.templateName}
                                  summary={selectedRule.thresholdSummary}
                                  thresholds={selectedRule.thresholds}
                                />
                              </td>
                              <td className="px-3 py-2">
                                {selectedRule.resultMessage || selectedRule.errorMessage || "—"}
                              </td>
                              <td className="px-3 py-2">
                                <Badge tone={resultTone(selectedRule.checkResult)}>
                                  {resultLabel(selectedRule.checkResult)}
                                </Badge>
                              </td>
                            </tr>
                          </tbody>
                        </table>
                      </div>
                      {selectedRule.rawMetricValue ||
                      selectedRule.compareMetricValue ||
                      selectedRule.baselineValue ||
                      selectedRule.baselineDate ||
                      selectedRule.baselineMissing ? (
                        <div className="grid gap-x-6 gap-y-1.5 rounded-md border border-[var(--yak-components-panel-border)] p-3 md:grid-cols-2">
                          {selectedRule.rawMetricValue ? (
                            <InfoRow label="原始指标值">
                              <span className="font-mono">{selectedRule.rawMetricValue}</span>
                            </InfoRow>
                          ) : null}
                          {selectedRule.compareMetricValue ? (
                            <InfoRow label="对比指标值">
                              <span className="font-mono">{selectedRule.compareMetricValue}</span>
                            </InfoRow>
                          ) : null}
                          {selectedRule.baselineDate || selectedRule.baselineMissing ? (
                            <>
                              <InfoRow label="基准日期">
                                {formatDate(selectedRule.baselineDate)}
                              </InfoRow>
                              <InfoRow label="基准值">
                                {selectedRule.baselineMissing
                                  ? "缺失"
                                  : (selectedRule.baselineValue ?? "—")}
                              </InfoRow>
                            </>
                          ) : null}
                        </div>
                      ) : null}
                      {selectedRule.errorMessage ? (
                        <InfoRow label="错误信息">
                          <span className="text-[var(--yak-components-danger-text)]">
                            {selectedRule.errorMessage}
                          </span>
                        </InfoRow>
                      ) : null}
                      {selectedRule.executedSql ? (
                        <div>
                          <div className="mb-1 text-xs text-[var(--yak-components-muted-text)]">
                            执行 SQL
                          </div>
                          <pre className="max-h-[220px] overflow-auto rounded-md bg-[var(--yak-color-surface-muted)] p-2 font-mono text-xs whitespace-pre-wrap">
                            {selectedRule.executedSql}
                          </pre>
                        </div>
                      ) : null}
                      {selectedRule.compareSql ? (
                        <div>
                          <div className="mb-1 text-xs text-[var(--yak-components-muted-text)]">
                            对比数据集 SQL
                          </div>
                          <pre className="max-h-[220px] overflow-auto rounded-md bg-[var(--yak-color-surface-muted)] p-2 font-mono text-xs whitespace-pre-wrap">
                            {selectedRule.compareSql}
                          </pre>
                        </div>
                      ) : null}
                    </div>
                  </SectionCard>
                </div>
              </TabsPanel>
              <TabsPanel value="history" className="min-h-0 flex-1 overflow-y-auto pt-3">
                {selectedRule.ruleId ? (
                  <div className="space-y-3">
                    <div className="flex flex-wrap items-center gap-2 text-xs text-[var(--yak-components-muted-text)]">
                      <span>运行时间</span>
                      <DateI18nProvider locale="zh-CN">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <DatePicker<CalendarDateTime>
                            aria-label="开始时间"
                            granularity="minute"
                            value={parsePickerTime(historyStart)}
                            maxValue={parsePickerTime(historyEnd) ?? undefined}
                            onChange={(next) =>
                              setHistoryStart(next ? next.toString().slice(0, 16) : "")
                            }
                            className="w-[220px]"
                          >
                            <DateField.Group fullWidth variant="outlined">
                              <DateField.Input className="min-w-0 px-2">
                                {(segment) => <DateField.Segment segment={segment} />}
                              </DateField.Input>
                              <DateField.Suffix>
                                <DatePicker.Trigger aria-label="选择开始时间">
                                  <DatePicker.TriggerIndicator />
                                </DatePicker.Trigger>
                              </DateField.Suffix>
                            </DateField.Group>
                            <DatePicker.Popover className="w-auto">
                              <Calendar aria-label="开始时间" firstDayOfWeek="mon">
                                <Calendar.Header>
                                  <Calendar.NavButton slot="previous" aria-label="上个月" />
                                  <Calendar.Heading />
                                  <Calendar.NavButton slot="next" aria-label="下个月" />
                                </Calendar.Header>
                                <Calendar.Grid>
                                  <Calendar.GridHeader>
                                    {(day) => <Calendar.HeaderCell>{day}</Calendar.HeaderCell>}
                                  </Calendar.GridHeader>
                                  <Calendar.GridBody>
                                    {(date) => <Calendar.Cell date={date} />}
                                  </Calendar.GridBody>
                                </Calendar.Grid>
                              </Calendar>
                            </DatePicker.Popover>
                          </DatePicker>
                          <span>~</span>
                          <DatePicker<CalendarDateTime>
                            aria-label="结束时间"
                            granularity="minute"
                            value={parsePickerTime(historyEnd)}
                            minValue={parsePickerTime(historyStart) ?? undefined}
                            onChange={(next) =>
                              setHistoryEnd(next ? next.toString().slice(0, 16) : "")
                            }
                            className="w-[220px]"
                          >
                            <DateField.Group fullWidth variant="outlined">
                              <DateField.Input className="min-w-0 px-2">
                                {(segment) => <DateField.Segment segment={segment} />}
                              </DateField.Input>
                              <DateField.Suffix>
                                <DatePicker.Trigger aria-label="选择结束时间">
                                  <DatePicker.TriggerIndicator />
                                </DatePicker.Trigger>
                              </DateField.Suffix>
                            </DateField.Group>
                            <DatePicker.Popover className="w-auto">
                              <Calendar aria-label="结束时间" firstDayOfWeek="mon">
                                <Calendar.Header>
                                  <Calendar.NavButton slot="previous" aria-label="上个月" />
                                  <Calendar.Heading />
                                  <Calendar.NavButton slot="next" aria-label="下个月" />
                                </Calendar.Header>
                                <Calendar.Grid>
                                  <Calendar.GridHeader>
                                    {(day) => <Calendar.HeaderCell>{day}</Calendar.HeaderCell>}
                                  </Calendar.GridHeader>
                                  <Calendar.GridBody>
                                    {(date) => <Calendar.Cell date={date} />}
                                  </Calendar.GridBody>
                                </Calendar.Grid>
                              </Calendar>
                            </DatePicker.Popover>
                          </DatePicker>
                        </div>
                      </DateI18nProvider>
                      <Button
                        size="sm"
                        variant="secondary"
                        isPending={historyQuery.isFetching}
                        onClick={() => void historyQuery.refetch()}
                      >
                        查询
                      </Button>
                    </div>
                    {historyQuery.isError ? (
                      <QualityLoadError
                        message={
                          historyQuery.error instanceof Error
                            ? historyQuery.error.message
                            : "历史运行记录加载失败"
                        }
                        onRetry={() => void historyQuery.refetch()}
                      />
                    ) : (
                      <Table<DataQualityRunRecord>
                        columns={historyColumns}
                        dataSource={historyQuery.data?.totalList ?? []}
                        rowKey="id"
                        size="small"
                        loading={historyQuery.isPending}
                        pagination={false}
                        emptyText="暂无历史运行记录"
                      />
                    )}
                  </div>
                ) : (
                  <Alert>该规则缺少规则 ID，无法查询历史运行记录。</Alert>
                )}
              </TabsPanel>
              <TabsPanel value="handling" className="min-h-0 flex-1 overflow-y-auto pt-3">
                {!isProblemResult(selectedRule.checkResult) ? (
                  <Alert>当前规则结果无质量问题，无需处理。</Alert>
                ) : (
                  <div className="space-y-3">
                    <SectionCard title="问题处理状态">
                      <div className="flex flex-wrap items-center gap-3 text-xs">
                        <span className="text-[var(--yak-components-muted-text)]">当前状态</span>
                        <Badge tone={handleStatusTone(selectedRule.handleStatus)}>
                          {selectedRule.handleStatus
                            ? HANDLE_STATUS_LABELS[selectedRule.handleStatus]
                            : "未处理"}
                        </Badge>
                        <span className="text-[var(--yak-components-muted-text)]">
                          校验状态：{resultLabel(selectedRule.checkResult)}
                        </span>
                        <span className="text-[var(--yak-components-muted-text)]">
                          问题处置：{DISPOSITION_LABELS[selectedRule.issueDisposition ?? "NONE"]}
                        </span>
                      </div>
                    </SectionCard>
                    <SectionCard title="填写处理意见">
                      <div className="space-y-2">
                        <Textarea
                          size="small"
                          variant="outlined"
                          rows={4}
                          value={handlingContent}
                          placeholder="请输入问题处理说明或处理结果"
                          onValueChange={(value) => {
                            setHandlingContent(String(value));
                            if (handlingError) setHandlingError(undefined);
                          }}
                        />
                        {handlingError ? (
                          <div className="text-xs text-[var(--yak-components-danger-text)]">
                            {handlingError}
                          </div>
                        ) : null}
                        <div className="flex justify-end">
                          <Button
                            size="sm"
                            variant="primary"
                            isPending={submittingHandling}
                            isDisabled={submittingHandling || !handlingContent.trim()}
                            onClick={() => void submitHandling()}
                          >
                            提交处理意见
                          </Button>
                        </div>
                      </div>
                    </SectionCard>
                    <SectionCard title="处理记录">
                      <Table<DataQualityIssueHandling>
                        columns={handlingColumns}
                        dataSource={selectedRule.handlingRecords ?? []}
                        rowKey="id"
                        size="small"
                        pagination={false}
                        emptyText="暂无处理记录"
                      />
                    </SectionCard>
                  </div>
                )}
              </TabsPanel>
              <TabsPanel value="log" className="min-h-0 flex-1 overflow-y-auto pt-3">
                {execution.taskInstanceId ? (
                  <TaskLogPanel taskInstanceId={execution.taskInstanceId} />
                ) : (
                  <Alert>当前执行尚未关联任务实例，暂无原始日志。</Alert>
                )}
              </TabsPanel>
            </Tabs>
          ) : (
            <Alert>该执行没有规则级结果。</Alert>
          )}
        </div>
      </div>
    </QualityPageShell>
  );
}
