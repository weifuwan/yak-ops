import { useQuery } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Input,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Table,
  Tabs,
  TabsList,
  TabsPanel,
  TabsTab,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { useCallback, useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import {
  listQualityExecutions,
  listQualityRuleExecutions,
  listQualityRuleTemplates,
  listQualityTags,
  type DataQualityCheckResult,
  type DataQualityExecution,
  type DataQualityExecutionStatus,
  type DataQualityHandleStatus,
  type DataQualityIssueDisposition,
  type DataQualityQualityDimension,
  type DataQualityRunRecord,
  type DataQualitySeverity,
  type DataQualityTriggerType,
} from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { TagBadges } from "../../components/quality-tags";
import {
  CHECK_RESULT_LABELS,
  DISPOSITION_LABELS,
  dispositionTone,
  executionStatusLabel,
  executionStatusTone,
  EXECUTION_STATUS_LABELS,
  formatDate,
  formatDateTime,
  HANDLE_STATUS_LABELS,
  HANDLE_STATUS_OPTIONS,
  handleStatusTone,
  QUALITY_DIMENSION_LABELS,
  QUALITY_DIMENSION_OPTIONS,
  resultLabel,
  resultTone,
  RULE_SCOPE_LABELS,
  SEVERITY_OPTIONS,
  TRIGGER_TYPE_FILTER_OPTIONS,
  TRIGGER_TYPE_LABELS_APP,
} from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";

const PAGE_SIZE = 20;

const CHECK_RESULT_OPTIONS = Object.entries(CHECK_RESULT_LABELS).filter(
  ([value]) => value !== "RUNNING",
);

const DISPOSITION_OPTIONS: Array<[DataQualityIssueDisposition, string]> = [
  ["NONE", "不处置"],
  ["ALERT", "告警"],
  ["BLOCK", "阻塞"],
  ["BLOCK_AND_ALERT", "阻塞+告警"],
];

function parsePage(search: URLSearchParams) {
  const raw = Number(search.get("page"));
  return Number.isSafeInteger(raw) && raw > 0 ? raw : 1;
}

function toApiTime(value: string) {
  const trimmed = value.trim();
  if (!trimmed) return undefined;
  return trimmed.length === 16 ? `${trimmed}:00` : trimmed;
}

function RuleView() {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const [ruleKeywordInput, setRuleKeywordInput] = useState(search.get("ruleKeyword") ?? "");
  const [tableKeywordInput, setTableKeywordInput] = useState(search.get("tableKeyword") ?? "");
  const pageNo = parsePage(search);
  const ruleKeyword = search.get("ruleKeyword")?.trim() ?? "";
  const tableKeyword = search.get("tableKeyword")?.trim() ?? "";
  const dimension = (search.get("dimension") as DataQualityQualityDimension | null) ?? "";
  const checkResult = (search.get("checkResult") as DataQualityCheckResult | null) ?? "";
  const disposition = (search.get("disposition") as DataQualityIssueDisposition | null) ?? "";
  const handleStatus = (search.get("handleStatus") as DataQualityHandleStatus | null) ?? "";
  const problemOnly = search.get("problemOnly") === "true";
  const severity = (search.get("severity") as DataQualitySeverity | null) ?? "";
  const templateCode = search.get("template") ?? "";
  const ruleIdParam = Number(search.get("ruleId"));
  const ruleId =
    search.get("ruleId") && Number.isSafeInteger(ruleIdParam) && ruleIdParam > 0
      ? ruleIdParam
      : undefined;
  const monitorIdParam = Number(search.get("monitorId"));
  const monitorId =
    search.get("monitorId") && Number.isSafeInteger(monitorIdParam) && monitorIdParam > 0
      ? monitorIdParam
      : undefined;
  const startTime = search.get("startTime") ?? "";
  const endTime = search.get("endTime") ?? "";
  const tagParam = search.get("tag") ?? "";
  const tagIdFilter = Number(tagParam);
  const tagId =
    tagParam && Number.isSafeInteger(tagIdFilter) && tagIdFilter > 0 ? tagIdFilter : undefined;

  useEffect(() => {
    setRuleKeywordInput(ruleKeyword);
    setTableKeywordInput(tableKeyword);
  }, [ruleKeyword, tableKeyword]);

  const updateSearch = useCallback(
    (patch: Record<string, string | number | undefined | null>) => {
      setSearch(
        (current) => {
          const next = new URLSearchParams(current);
          for (const [key, value] of Object.entries(patch)) {
            if (value === undefined || value === null || value === "" || value === "ALL")
              next.delete(key);
            else next.set(key, String(value));
          }
          if (!("page" in patch)) next.delete("page");
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );

  const templatesQuery = useQuery({
    queryKey: qualityKeys.ruleTemplates(scope),
    queryFn: ({ signal }) => listQualityRuleTemplates(signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });
  const tagsQuery = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    enabled: Boolean(scope),
    staleTime: 30_000,
  });
  const tags = tagsQuery.data ?? [];
  const query = useQuery({
    queryKey: [
      ...qualityKeys.ruleExecutions(scope),
      pageNo,
      ruleKeyword,
      tableKeyword,
      dimension,
      checkResult,
      disposition,
      handleStatus,
      problemOnly ? "problem" : "",
      severity,
      templateCode,
      ruleId ?? "",
      monitorId ?? "",
      tagParam,
      startTime,
      endTime,
    ],
    queryFn: ({ signal }) =>
      listQualityRuleExecutions(
        {
          pageNo,
          pageSize: PAGE_SIZE,
          ruleKeyword: ruleKeyword || undefined,
          tableKeyword: tableKeyword || undefined,
          qualityDimension: dimension || undefined,
          checkResult: checkResult || undefined,
          issueDisposition: disposition || undefined,
          handleStatus: handleStatus || undefined,
          problemOnly: problemOnly || undefined,
          severity: severity || undefined,
          templateCode: templateCode || undefined,
          ruleId,
          monitorId,
          tagId,
          startTime: toApiTime(startTime),
          endTime: toApiTime(endTime),
        },
        signal,
      ),
    enabled: Boolean(scope),
    placeholderData: (previous, previousQuery) =>
      previousQuery?.queryKey[1] === scope ? previous : undefined,
    refetchInterval: (current) =>
      current.state.data?.totalList.some((row) => row.checkResult === "RUNNING") ? 4000 : false,
  });

  const columns: TableColumns<DataQualityRunRecord> = [
    {
      key: "ruleName",
      title: "ID / 规则名称",
      minWidth: 210,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="text-xs text-[var(--yak-components-muted-text)]">{record.ruleId}</div>
          <Link
            to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}?ruleId=${record.ruleId ?? ""}`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.ruleName}
          </Link>
        </div>
      ),
    },
    {
      key: "dimension",
      title: "维度",
      width: 84,
      render: (_value, record) =>
        record.qualityDimensionLabel ??
        (record.qualityDimension ? QUALITY_DIMENSION_LABELS[record.qualityDimension] : ""),
    },
    {
      key: "checkResult",
      title: "校验状态",
      width: 104,
      render: (_value, record) => (
        <Badge tone={resultTone(record.checkResult)}>{resultLabel(record.checkResult)}</Badge>
      ),
    },
    {
      key: "disposition",
      title: "问题处置",
      width: 104,
      render: (_value, record) => (
        <Badge tone={dispositionTone(record.issueDisposition)}>
          {DISPOSITION_LABELS[record.issueDisposition ?? "NONE"]}
        </Badge>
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
      key: "table",
      title: "表名",
      minWidth: 200,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-xs">{record.tableName || "—"}</div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {[record.datasourceName, record.databaseName].filter(Boolean).join(" / ") || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "scope",
      title: "关联范围",
      width: 88,
      render: (_value, record) => (record.ruleScope ? RULE_SCOPE_LABELS[record.ruleScope] : "—"),
    },
    { key: "template", title: "规则模板", dataIndex: "templateName", width: 140, ellipsis: true },
    {
      key: "tags",
      title: "标签",
      minWidth: 150,
      render: (_value, record) => <TagBadges tags={record.tags} />,
    },
    {
      key: "finishedAt",
      title: "结束时间",
      width: 170,
      render: (_value, record) => formatDateTime(record.finishedAt ?? record.startedAt),
    },
    {
      key: "actions",
      title: "操作",
      width: 130,
      render: (_value, record) => (
        <div className="flex items-center gap-0.5">
          <Link
            to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}?ruleId=${record.ruleId ?? ""}`}
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
          >
            详情
          </Link>
          {record.ruleId ? (
            <Link
              to={`/data-quality/tables/${encodeURIComponent(record.dimensionTableId ?? "")}?tab=rules`}
              className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
            >
              规则
            </Link>
          ) : null}
        </div>
      ),
    },
  ];

  return (
    <>
      <div className="flex shrink-0 flex-wrap items-center gap-2">
        <div className="w-[160px]">
          <Input
            size="small"
            variant="outlined"
            value={ruleKeywordInput}
            placeholder="规则名称或 ID"
            onChange={(event) => setRuleKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter")
                updateSearch({ ruleKeyword: ruleKeywordInput.trim() || undefined });
            }}
            onBlur={() => {
              if (ruleKeywordInput.trim() !== ruleKeyword) {
                updateSearch({ ruleKeyword: ruleKeywordInput.trim() || undefined });
              }
            }}
          />
        </div>
        <div className="w-[160px]">
          <Input
            size="small"
            variant="outlined"
            value={tableKeywordInput}
            placeholder="模型名"
            onChange={(event) => setTableKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                updateSearch({ tableKeyword: tableKeywordInput.trim() || undefined });
              }
            }}
            onBlur={() => {
              if (tableKeywordInput.trim() !== tableKeyword) {
                updateSearch({ tableKeyword: tableKeywordInput.trim() || undefined });
              }
            }}
          />
        </div>
        <div className="flex items-center gap-1 text-xs text-[var(--yak-components-muted-text)]">
          <span>运行时间</span>
          <Input
            size="small"
            variant="outlined"
            type="datetime-local"
            className="w-[170px]"
            value={startTime}
            onChange={(event) => updateSearch({ startTime: event.target.value || undefined })}
          />
          <span>~</span>
          <Input
            size="small"
            variant="outlined"
            type="datetime-local"
            className="w-[170px]"
            value={endTime}
            onChange={(event) => updateSearch({ endTime: event.target.value || undefined })}
          />
        </div>
        <div className="w-[120px]">
          <Select<string>
            size="small"
            items={{ ALL: "维度", ...Object.fromEntries(QUALITY_DIMENSION_OPTIONS) }}
            value={dimension || "ALL"}
            onValueChange={(value) =>
              updateSearch({ dimension: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>维度</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {QUALITY_DIMENSION_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[130px]">
          <Select<string>
            size="small"
            items={{ ALL: "校验状态", ...Object.fromEntries(CHECK_RESULT_OPTIONS) }}
            value={checkResult || "ALL"}
            onValueChange={(value) =>
              updateSearch({ checkResult: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>校验状态</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {CHECK_RESULT_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[130px]">
          <Select<string>
            size="small"
            items={{ ALL: "问题处置", ...Object.fromEntries(DISPOSITION_OPTIONS) }}
            value={disposition || "ALL"}
            onValueChange={(value) =>
              updateSearch({ disposition: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>问题处置</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {DISPOSITION_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[120px]">
          <Select<string>
            size="small"
            items={{ ALL: "处理状态", ...Object.fromEntries(HANDLE_STATUS_OPTIONS) }}
            value={handleStatus || "ALL"}
            onValueChange={(value) =>
              updateSearch({ handleStatus: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>处理状态</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {HANDLE_STATUS_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[120px]">
          <Select<string>
            size="small"
            items={{ ALL: "重要程度", ...Object.fromEntries(SEVERITY_OPTIONS) }}
            value={severity || "ALL"}
            onValueChange={(value) =>
              updateSearch({ severity: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>重要程度</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {SEVERITY_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[170px]">
          <Select<string>
            size="small"
            items={{
              ALL: "规则模板",
              ...Object.fromEntries(
                (templatesQuery.data ?? []).map((item) => [item.code, item.name]),
              ),
            }}
            value={templateCode || "ALL"}
            onValueChange={(value) =>
              updateSearch({ template: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>规则模板</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {(templatesQuery.data ?? []).map((item) => (
                <SelectItem key={item.code} value={item.code}>
                  <SelectItemText>{item.name}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[150px]">
          <Select<string>
            size="small"
            items={{
              ALL: "全部标签",
              ...Object.fromEntries(tags.map((tag) => [String(tag.id), tag.tagName])),
            }}
            value={tagParam || "ALL"}
            onValueChange={(value) => updateSearch({ tag: value === "ALL" ? undefined : value })}
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>全部标签</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {tags.map((tag) => (
                <SelectItem key={tag.id} value={String(tag.id)}>
                  <SelectItemText>{tag.tagName}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {ruleId ? (
          <Button size="sm" variant="ghost" onClick={() => updateSearch({ ruleId: undefined })}>
            清除规则筛选
          </Button>
        ) : null}
        {monitorId ? (
          <Button size="sm" variant="ghost" onClick={() => updateSearch({ monitorId: undefined })}>
            清除监控筛选
          </Button>
        ) : null}
        <Button
          size="sm"
          variant={problemOnly ? "primary" : "secondary"}
          onClick={() => updateSearch({ problemOnly: problemOnly ? undefined : "true" })}
        >
          仅问题规则
        </Button>
        <Button
          size="sm"
          variant="ghost"
          onClick={() => {
            setSearch({ view: "rule" }, { replace: true });
            setRuleKeywordInput("");
            setTableKeywordInput("");
          }}
        >
          重置
        </Button>
      </div>
      <div className="mt-3 min-h-0 flex-1 overflow-auto">
        {query.isError ? (
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "运行记录加载失败"}
            onRetry={() => void query.refetch()}
          />
        ) : (
          <Table<DataQualityRunRecord>
            columns={columns}
            dataSource={query.data?.totalList ?? []}
            rowKey="id"
            size="small"
            loading={query.isPending || query.isFetching}
            pagination={false}
            emptyText="暂无运行记录"
          />
        )}
      </div>
      <Pagination
        pageNo={pageNo}
        total={query.data?.total ?? 0}
        onChange={(page) => updateSearch({ page: page > 1 ? page : undefined })}
      />
    </>
  );
}

function MonitorView() {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const [keywordInput, setKeywordInput] = useState(search.get("keyword") ?? "");
  const pageNo = parsePage(search);
  const keyword = search.get("keyword")?.trim() ?? "";
  const checkResult = (search.get("checkResult") as DataQualityCheckResult | null) ?? "";
  const status = (search.get("status") as DataQualityExecutionStatus | null) ?? "";
  const triggerType = (search.get("triggerType") as DataQualityTriggerType | null) ?? "";
  const hasUnhandledIssue = search.get("hasUnhandledIssue") === "true";
  const monitorIdParam = Number(search.get("monitorId"));
  const monitorId =
    search.get("monitorId") && Number.isSafeInteger(monitorIdParam) && monitorIdParam > 0
      ? monitorIdParam
      : undefined;
  const startTime = search.get("startTime") ?? "";
  const endTime = search.get("endTime") ?? "";
  const tagParam = search.get("tag") ?? "";
  const tagIdFilter = Number(tagParam);
  const tagId =
    tagParam && Number.isSafeInteger(tagIdFilter) && tagIdFilter > 0 ? tagIdFilter : undefined;

  useEffect(() => {
    setKeywordInput(keyword);
  }, [keyword]);

  const updateSearch = useCallback(
    (patch: Record<string, string | number | undefined | null>) => {
      setSearch(
        (current) => {
          const next = new URLSearchParams(current);
          for (const [key, value] of Object.entries(patch)) {
            if (value === undefined || value === null || value === "" || value === "ALL")
              next.delete(key);
            else next.set(key, String(value));
          }
          if (!("page" in patch)) next.delete("page");
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );

  const tagsQuery = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    enabled: Boolean(scope),
    staleTime: 30_000,
  });
  const tags = tagsQuery.data ?? [];
  const query = useQuery({
    queryKey: [
      ...qualityKeys.executions(scope),
      pageNo,
      keyword,
      checkResult,
      status,
      triggerType,
      hasUnhandledIssue ? "unhandled" : "",
      monitorId ?? "",
      tagParam,
      startTime,
      endTime,
    ],
    queryFn: ({ signal }) =>
      listQualityExecutions(
        {
          pageNo,
          pageSize: PAGE_SIZE,
          keyword: keyword || undefined,
          checkResult: checkResult || undefined,
          executionStatus: status || undefined,
          triggerType: triggerType || undefined,
          hasUnhandledIssue: hasUnhandledIssue || undefined,
          monitorId,
          tagId,
          startTime: toApiTime(startTime),
          endTime: toApiTime(endTime),
        },
        signal,
      ),
    enabled: Boolean(scope),
    placeholderData: (previous, previousQuery) =>
      previousQuery?.queryKey[1] === scope ? previous : undefined,
    refetchInterval: (current) =>
      current.state.data?.totalList.some(
        (row) => row.executionStatus === "WAITING" || row.executionStatus === "RUNNING",
      )
        ? 3000
        : false,
  });

  const columns: TableColumns<DataQualityExecution> = [
    {
      key: "monitor",
      title: "ID / 质量监控",
      minWidth: 200,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="text-xs text-[var(--yak-components-muted-text)]">
            {record.executionNo}
          </div>
          <Link
            to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.monitorName}
          </Link>
        </div>
      ),
    },
    {
      key: "table",
      title: "表名",
      minWidth: 190,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="truncate text-xs">{record.tableName}</div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {record.datasourceName || "—"}
          </div>
        </div>
      ),
    },
    {
      key: "triggerType",
      title: "触发方式",
      width: 110,
      render: (_value, record) => TRIGGER_TYPE_LABELS_APP[record.triggerType],
    },
    {
      key: "tags",
      title: "标签",
      minWidth: 150,
      render: (_value, record) => <TagBadges tags={record.tags} />,
    },
    {
      key: "checkResult",
      title: "校验结果",
      width: 100,
      render: (_value, record) => (
        <Badge tone={resultTone(record.checkResult)}>{resultLabel(record.checkResult)}</Badge>
      ),
    },
    {
      key: "executionStatus",
      title: "执行状态",
      width: 96,
      render: (_value, record) => (
        <Badge tone={executionStatusTone(record.executionStatus)}>
          {executionStatusLabel(record.executionStatus)}
        </Badge>
      ),
    },
    {
      key: "rules",
      title: "通过 / 总规则",
      width: 110,
      render: (_value, record) => `${record.passedRules} / ${record.totalRules}`,
    },
    {
      key: "handleStatus",
      title: "问题处理",
      width: 120,
      render: (_value, record) => {
        const problemRules =
          (record.redRules ?? 0) + (record.orangeRules ?? 0) + (record.checkFailedRules ?? 0);
        if (problemRules === 0) return "—";
        if ((record.unhandledRules ?? 0) > 0) {
          return <Badge tone="danger">未处理 {record.unhandledRules}</Badge>;
        }
        return <Badge tone="success">已处理</Badge>;
      },
    },
    {
      key: "businessDate",
      title: "业务日期",
      width: 100,
      render: (_value, record) => formatDate(record.businessDate),
    },
    {
      key: "startedAt",
      title: "开始时间",
      width: 170,
      render: (_value, record) => formatDateTime(record.startedAt ?? record.queuedAt),
    },
    {
      key: "actions",
      title: "操作",
      width: 80,
      render: (_value, record) => (
        <Link
          to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}`}
          className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
        >
          详情
        </Link>
      ),
    },
  ];

  return (
    <>
      <div className="flex shrink-0 flex-wrap items-center gap-2">
        <div className="w-[180px]">
          <Input
            size="small"
            variant="outlined"
            value={keywordInput}
            placeholder="监控名称 / 表名 / 执行编号"
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter")
                updateSearch({ keyword: keywordInput.trim() || undefined });
            }}
            onBlur={() => {
              if (keywordInput.trim() !== keyword) {
                updateSearch({ keyword: keywordInput.trim() || undefined });
              }
            }}
          />
        </div>
        <div className="flex items-center gap-1 text-xs text-[var(--yak-components-muted-text)]">
          <Input
            size="small"
            variant="outlined"
            type="datetime-local"
            className="w-[170px]"
            value={startTime}
            onChange={(event) => updateSearch({ startTime: event.target.value || undefined })}
          />
          <span>~</span>
          <Input
            size="small"
            variant="outlined"
            type="datetime-local"
            className="w-[170px]"
            value={endTime}
            onChange={(event) => updateSearch({ endTime: event.target.value || undefined })}
          />
        </div>
        <div className="w-[130px]">
          <Select<string>
            size="small"
            items={{ ALL: "校验结果", ...Object.fromEntries(CHECK_RESULT_OPTIONS) }}
            value={checkResult || "ALL"}
            onValueChange={(value) =>
              updateSearch({ checkResult: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>校验结果</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {CHECK_RESULT_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[130px]">
          <Select<string>
            size="small"
            items={{ ALL: "执行状态", ...EXECUTION_STATUS_LABELS }}
            value={status || "ALL"}
            onValueChange={(value) => updateSearch({ status: value === "ALL" ? undefined : value })}
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>执行状态</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {Object.entries(EXECUTION_STATUS_LABELS).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[140px]">
          <Select<string>
            size="small"
            items={{ ALL: "触发方式", ...Object.fromEntries(TRIGGER_TYPE_FILTER_OPTIONS) }}
            value={triggerType || "ALL"}
            onValueChange={(value) =>
              updateSearch({ triggerType: value === "ALL" ? undefined : value })
            }
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>触发方式</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {TRIGGER_TYPE_FILTER_OPTIONS.map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {monitorId ? (
          <Button size="sm" variant="ghost" onClick={() => updateSearch({ monitorId: undefined })}>
            清除监控筛选
          </Button>
        ) : null}
        <div className="w-[150px]">
          <Select<string>
            size="small"
            items={{
              ALL: "全部标签",
              ...Object.fromEntries(tags.map((tag) => [String(tag.id), tag.tagName])),
            }}
            value={tagParam || "ALL"}
            onValueChange={(value) => updateSearch({ tag: value === "ALL" ? undefined : value })}
          >
            <SelectTrigger variant="outlined">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">
                <SelectItemText>全部标签</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
              {tags.map((tag) => (
                <SelectItem key={tag.id} value={String(tag.id)}>
                  <SelectItemText>{tag.tagName}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <Button
          size="sm"
          variant={hasUnhandledIssue ? "primary" : "secondary"}
          onClick={() =>
            updateSearch({ hasUnhandledIssue: hasUnhandledIssue ? undefined : "true" })
          }
        >
          仅未处理问题
        </Button>
        <Button
          size="sm"
          variant="ghost"
          onClick={() => {
            setSearch({ view: "monitor" }, { replace: true });
            setKeywordInput("");
          }}
        >
          重置
        </Button>
      </div>
      <div className="mt-3 min-h-0 flex-1 overflow-auto">
        {query.isError ? (
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "运行记录加载失败"}
            onRetry={() => void query.refetch()}
          />
        ) : (
          <Table<DataQualityExecution>
            columns={columns}
            dataSource={query.data?.totalList ?? []}
            rowKey="id"
            size="small"
            loading={query.isPending || query.isFetching}
            pagination={false}
            emptyText="暂无运行记录"
          />
        )}
      </div>
      <Pagination
        pageNo={pageNo}
        total={query.data?.total ?? 0}
        onChange={(page) => updateSearch({ page: page > 1 ? page : undefined })}
      />
    </>
  );
}

function Pagination({
  pageNo,
  total,
  onChange,
}: {
  pageNo: number;
  total: number;
  onChange: (page: number) => void;
}) {
  const pages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  return (
    <div className="flex shrink-0 items-center justify-between pt-3 text-xs text-[var(--yak-components-muted-text)]">
      <span>共 {total} 条记录</span>
      <div className="flex items-center gap-2">
        <Button
          size="sm"
          variant="secondary"
          isDisabled={pageNo <= 1}
          onClick={() => onChange(pageNo - 1)}
        >
          上一页
        </Button>
        <span>
          {pageNo} / {pages}
        </span>
        <Button
          size="sm"
          variant="secondary"
          isDisabled={pageNo >= pages}
          onClick={() => onChange(pageNo + 1)}
        >
          下一页
        </Button>
      </div>
    </div>
  );
}

export function DataQualityExecutionListPage() {
  const [search, setSearch] = useSearchParams();
  const view = search.get("view") === "monitor" ? "monitor" : "rule";
  const switchView = (next: string) => {
    const nextSearch = new URLSearchParams();
    nextSearch.set("view", next);
    if (search.get("monitorId") && next === "monitor") {
      nextSearch.set("monitorId", search.get("monitorId") as string);
    }
    if (search.get("ruleId") && next === "rule") {
      nextSearch.set("ruleId", search.get("ruleId") as string);
    }
    setSearch(nextSearch, { replace: true });
  };
  return (
    <QualityPageShell
      title="运行记录"
      description="以质量监控粒度和规则粒度，查询和展示质量规则的运行结果。"
    >
      <Tabs value={view} onValueChange={switchView} className="flex min-h-0 flex-1 flex-col">
        <TabsList className="shrink-0">
          <TabsTab value="rule">规则视角</TabsTab>
          <TabsTab value="monitor">质量监控视角</TabsTab>
        </TabsList>
        <TabsPanel value="rule" className="min-h-0 flex-1 pt-3">
          {view === "rule" ? <RuleView /> : null}
        </TabsPanel>
        <TabsPanel value="monitor" className="min-h-0 flex-1 pt-3">
          {view === "monitor" ? <MonitorView /> : null}
        </TabsPanel>
      </Tabs>
    </QualityPageShell>
  );
}
