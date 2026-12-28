import { useQuery } from "@tanstack/react-query";
import { parseDateTime as parseWallTime } from "@internationalized/date";
import {
  Button,
  Calendar,
  type CalendarDateTime,
  DateField,
  DateI18nProvider,
  DatePicker,
  Table,
} from "@yak-ops/yak-ui";
import { useSearchParams } from "react-router-dom";

import {
  listQualityExecutions,
  listQualityRuleExecutions,
  listQualityRuleTemplates,
  listQualityTags,
  type DataQualityCheckResult,
  type DataQualityExecutionStatus,
  type DataQualityHandleStatus,
  type DataQualityIssueDisposition,
  type DataQualityQualityDimension,
  type DataQualitySeverity,
  type DataQualityTriggerType,
} from "@/service/data-quality";
import { QualityListLayout, QualityListToolbar } from "../../components/quality-list-layout";
import {
  PAGE_SIZE,
  QualityFilter,
  QualitySearch,
  QualitySelect,
  QualityToggle,
  ResetFilters,
  useQualityListSearch,
  useQualityPagination,
} from "../../components/quality-list-search";
import { QualityLoadError } from "../../components/quality-page-state";
import {
  CHECK_RESULT_LABELS,
  DISPOSITION_LABELS,
  EXECUTION_STATUS_LABELS,
  HANDLE_STATUS_OPTIONS,
  QUALITY_DIMENSION_OPTIONS,
  SEVERITY_OPTIONS,
  TRIGGER_TYPE_FILTER_OPTIONS,
} from "../../presentation";
import { useQualitySourceFilter } from "../../published-sources";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { monitorColumns, ruleColumns } from "./columns";

const results = Object.entries(CHECK_RESULT_LABELS).filter(([value]) => value !== "RUNNING");

function toApiTime(value: string | null) {
  if (!value) return undefined;
  return value.length === 16 ? `${value}:00` : value;
}

function parsePickerTime(value: string): CalendarDateTime | null {
  if (!value) return null;
  try {
    return parseWallTime(value);
  } catch {
    return null;
  }
}

function positiveId(value: string | null) {
  const id = Number(value);
  return Number.isSafeInteger(id) && id > 0 ? id : undefined;
}

function useExecutionParams() {
  const { search, pageNo } = useQualityListSearch();
  return {
    pageNo,
    pageSize: PAGE_SIZE,
    monitorId: positiveId(search.get("monitorId")),
    tagId: positiveId(search.get("tag")),
    checkResult: (search.get("checkResult") || undefined) as DataQualityCheckResult | undefined,
    startTime: toApiTime(search.get("startTime")),
    endTime: toApiTime(search.get("endTime")),
  };
}

function ExecutionToolbar({ busy, onRefresh }: { busy: boolean; onRefresh: () => void }) {
  const { search, setSearch } = useQualityListSearch();
  const switchView = (view: string) => {
    const next = new URLSearchParams({ view });
    for (const key of ["datasourceId", "startTime", "endTime", "checkResult", "tag", "monitorId"]) {
      const value = search.get(key);
      if (value) next.set(key, value);
    }
    setSearch(next, { replace: true });
  };
  return (
    <QualityListToolbar busy={busy} onRefresh={onRefresh}>
      <QualitySelect
        label="运行视角"
        options={[
          ["rule", "规则视角"],
          ["monitor", "质量监控视角"],
        ]}
        value={search.get("view") === "monitor" ? "monitor" : "rule"}
        onChange={switchView}
        className="w-44"
      />
    </QualityListToolbar>
  );
}

function ExecutionFilters({ rule }: { rule: boolean }) {
  const scope = useQualityScope();
  const { search, updateSearch } = useQualityListSearch();
  const startTime = search.get("startTime") ?? "";
  const endTime = search.get("endTime") ?? "";
  const tags = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    enabled: Boolean(scope),
    staleTime: 30_000,
  });
  const templates = useQuery({
    queryKey: qualityKeys.ruleTemplates(scope),
    queryFn: ({ signal }) => listQualityRuleTemplates(signal),
    enabled: Boolean(scope) && rule,
    staleTime: 60_000,
  });
  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center gap-2">
        {rule ? (
          <>
            <QualitySearch name="ruleKeyword" placeholder="规则名称或 ID" />
            <QualitySearch name="tableKeyword" placeholder="搜索模型名" className="w-64" />
          </>
        ) : (
          <QualitySearch name="keyword" placeholder="监控名称 / 表名 / 执行编号" className="w-64" />
        )}
        <DateI18nProvider locale="zh-CN">
          <div className="flex flex-wrap items-center gap-1.5 text-xs text-[var(--yak-components-muted-text)]">
            <span>运行时间</span>
            <DatePicker<CalendarDateTime>
              aria-label="开始时间"
              granularity="minute"
              value={parsePickerTime(startTime)}
              maxValue={parsePickerTime(endTime) ?? undefined}
              onChange={(next) =>
                updateSearch({ startTime: next ? next.toString().slice(0, 16) : undefined })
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
                    <Calendar.GridBody>{(date) => <Calendar.Cell date={date} />}</Calendar.GridBody>
                  </Calendar.Grid>
                </Calendar>
              </DatePicker.Popover>
            </DatePicker>
            <span>~</span>
            <DatePicker<CalendarDateTime>
              aria-label="结束时间"
              granularity="minute"
              value={parsePickerTime(endTime)}
              minValue={parsePickerTime(startTime) ?? undefined}
              onChange={(next) =>
                updateSearch({ endTime: next ? next.toString().slice(0, 16) : undefined })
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
                    <Calendar.GridBody>{(date) => <Calendar.Cell date={date} />}</Calendar.GridBody>
                  </Calendar.Grid>
                </Calendar>
              </DatePicker.Popover>
            </DatePicker>
          </div>
        </DateI18nProvider>
        {rule && (
          <QualityFilter
            name="dimension"
            label="维度"
            options={QUALITY_DIMENSION_OPTIONS}
            className="w-32"
          />
        )}
        <QualityFilter name="checkResult" label="校验状态" options={results} className="w-32" />
        <div className="ml-auto">
          <ResetFilters />
        </div>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        {rule ? (
          <>
            <QualityFilter
              name="disposition"
              label="问题处置"
              options={Object.entries({ ...DISPOSITION_LABELS, NONE: "不处置" })}
            />
            <QualityFilter name="handleStatus" label="处理状态" options={HANDLE_STATUS_OPTIONS} />
            <QualityFilter name="severity" label="重要程度" options={SEVERITY_OPTIONS} />
            <QualityFilter
              name="template"
              label="规则模板"
              options={(templates.data ?? []).map((item) => [item.code, item.name])}
              className="w-44"
            />
          </>
        ) : (
          <>
            <QualityFilter
              name="status"
              label="执行状态"
              options={Object.entries(EXECUTION_STATUS_LABELS)}
            />
            <QualityFilter
              name="triggerType"
              label="触发方式"
              options={TRIGGER_TYPE_FILTER_OPTIONS}
            />
          </>
        )}
        <QualityFilter
          name="tag"
          label="全部标签"
          options={(tags.data ?? []).map((tag) => [String(tag.id), tag.tagName])}
        />
        {rule ? (
          <QualityToggle name="problemOnly" label="仅问题规则" />
        ) : (
          <QualityToggle name="hasUnhandledIssue" label="仅未处理问题" />
        )}
        {rule && search.has("ruleId") && (
          <Button size="sm" variant="ghost" onClick={() => updateSearch({ ruleId: undefined })}>
            清除规则筛选
          </Button>
        )}
        {search.has("monitorId") && (
          <Button size="sm" variant="ghost" onClick={() => updateSearch({ monitorId: undefined })}>
            清除监控筛选
          </Button>
        )}
      </div>
    </div>
  );
}

function RuleView() {
  const scope = useQualityScope();
  const [search] = useSearchParams();
  const sharedParams = useExecutionParams();
  const { datasourceId, ready, sources } = useQualitySourceFilter();
  const params = {
    ...sharedParams,
    datasourceId,
    ruleId: positiveId(search.get("ruleId")),
    ruleKeyword: search.get("ruleKeyword")?.trim() || undefined,
    tableKeyword: search.get("tableKeyword")?.trim() || undefined,
    qualityDimension: (search.get("dimension") || undefined) as
      | DataQualityQualityDimension
      | undefined,
    issueDisposition: (search.get("disposition") || undefined) as
      | DataQualityIssueDisposition
      | undefined,
    handleStatus: (search.get("handleStatus") || undefined) as DataQualityHandleStatus | undefined,
    problemOnly: search.get("problemOnly") === "true" || undefined,
    severity: (search.get("severity") || undefined) as DataQualitySeverity | undefined,
    templateCode: search.get("template") || undefined,
  };
  const query = useQuery({
    queryKey: [...qualityKeys.ruleExecutions(scope), params],
    queryFn: ({ signal }) => listQualityRuleExecutions(params, signal),
    enabled: Boolean(scope) && ready,
    refetchInterval: (current) =>
      current.state.data?.totalList.some((row) => row.checkResult === "RUNNING") ? 4000 : false,
  });
  const pagination = useQualityPagination(ready ? query.data?.total : undefined);
  return (
    <>
      <ExecutionToolbar busy={!ready || query.isFetching} onRefresh={() => void query.refetch()} />
      {!ready && sources.isError ? (
        <QualityLoadError
          message="无法确认已发布的 Doris 数据源"
          onRetry={() => void sources.refetch()}
        />
      ) : query.isError ? (
        <QualityLoadError
          message={query.error instanceof Error ? query.error.message : "运行记录加载失败"}
          onRetry={() => void query.refetch()}
        />
      ) : (
        <Table
          columns={ruleColumns}
          dataSource={ready ? (query.data?.totalList ?? []) : []}
          rowKey="id"
          size="small"
          loading={!ready || query.isFetching || query.isPending}
          scroll={{ x: true }}
          pagination={pagination}
          emptyText="暂无运行记录"
        />
      )}
    </>
  );
}

function MonitorView() {
  const scope = useQualityScope();
  const [search] = useSearchParams();
  const sharedParams = useExecutionParams();
  const { datasourceId, ready, sources } = useQualitySourceFilter();
  const params = {
    ...sharedParams,
    datasourceId,
    keyword: search.get("keyword")?.trim() || undefined,
    executionStatus: (search.get("status") || undefined) as DataQualityExecutionStatus | undefined,
    triggerType: (search.get("triggerType") || undefined) as DataQualityTriggerType | undefined,
    hasUnhandledIssue: search.get("hasUnhandledIssue") === "true" || undefined,
  };
  const query = useQuery({
    queryKey: [...qualityKeys.executions(scope), params],
    queryFn: ({ signal }) => listQualityExecutions(params, signal),
    enabled: Boolean(scope) && ready,
    refetchInterval: (current) =>
      current.state.data?.totalList.some(
        (row) => row.executionStatus === "WAITING" || row.executionStatus === "RUNNING",
      )
        ? 3000
        : false,
  });
  const pagination = useQualityPagination(ready ? query.data?.total : undefined);
  return (
    <>
      <ExecutionToolbar busy={!ready || query.isFetching} onRefresh={() => void query.refetch()} />
      {!ready && sources.isError ? (
        <QualityLoadError
          message="无法确认已发布的 Doris 数据源"
          onRetry={() => void sources.refetch()}
        />
      ) : query.isError ? (
        <QualityLoadError
          message={query.error instanceof Error ? query.error.message : "运行记录加载失败"}
          onRetry={() => void query.refetch()}
        />
      ) : (
        <Table
          columns={monitorColumns}
          dataSource={ready ? (query.data?.totalList ?? []) : []}
          rowKey="id"
          size="small"
          loading={!ready || query.isFetching || query.isPending}
          scroll={{ x: true }}
          pagination={pagination}
          emptyText="暂无运行记录"
        />
      )}
    </>
  );
}

export function DataQualityExecutionListPage() {
  const [search] = useSearchParams();
  const rule = search.get("view") !== "monitor";
  return (
    <QualityListLayout
      title="运行记录"
      group="质量运维"
      description="按质量监控或规则查看运行结果。"
    >
      <ExecutionFilters rule={rule} />
      {rule ? <RuleView /> : <MonitorView />}
    </QualityListLayout>
  );
}
