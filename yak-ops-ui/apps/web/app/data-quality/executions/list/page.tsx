import { useQuery } from "@tanstack/react-query";
import {
  Button,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useCallback, useEffect, useMemo } from "react";
import { useSearchParams } from "react-router-dom";

import {
  listQualityExecutions,
  type DataQualityCheckResult,
  type DataQualityExecutionStatus,
  type DataQualityTriggerType,
} from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { DataQualityExecutionTable } from "../execution-table";

const PAGE_SIZE = 20;

const STATUS_ITEMS = {
  ALL: "全部执行状态",
  WAITING: "排队中",
  RUNNING: "运行中",
  SUCCESS: "已完成",
  FAILED: "失败",
  CANCELED: "已取消",
} as const;

const RESULT_ITEMS = {
  ALL: "全部检查结果",
  PASSED: "通过",
  NOT_PASSED: "未通过",
  ERROR: "异常",
  RUNNING: "运行中",
  NOT_RUN: "未运行",
} as const;

const TRIGGER_ITEMS = {
  ALL: "全部触发方式",
  MANUAL: "手动执行",
  SCHEDULE: "周期调度",
  WORKFLOW: "工作流节点",
} as const;

interface ExecutionListFilters {
  pageNo: number;
  monitorId?: number;
  statusValue: string;
  resultValue: string;
  triggerValue: string;
}

function parsePage(search: URLSearchParams) {
  const raw = Number(search.get("page"));
  return Number.isSafeInteger(raw) && raw > 0 ? raw : 1;
}

function parseFilterValue(search: URLSearchParams, key: string, allowed: Record<string, string>) {
  const raw = search.get(key);
  return raw && raw !== "ALL" && Object.prototype.hasOwnProperty.call(allowed, raw) ? raw : "ALL";
}

function parseFilters(search: URLSearchParams): ExecutionListFilters {
  const rawMonitorId = search.get("monitorId");
  const parsedMonitorId = Number(rawMonitorId);
  return {
    pageNo: parsePage(search),
    monitorId:
      rawMonitorId && Number.isSafeInteger(parsedMonitorId) && parsedMonitorId > 0
        ? parsedMonitorId
        : undefined,
    statusValue: parseFilterValue(search, "status", STATUS_ITEMS),
    resultValue: parseFilterValue(search, "result", RESULT_ITEMS),
    triggerValue: parseFilterValue(search, "triggerType", TRIGGER_ITEMS),
  };
}

function buildFilterSearch(filters: ExecutionListFilters): URLSearchParams {
  const next = new URLSearchParams();
  if (filters.pageNo > 1) next.set("page", String(filters.pageNo));
  if (filters.monitorId) next.set("monitorId", String(filters.monitorId));
  if (filters.statusValue !== "ALL") next.set("status", filters.statusValue);
  if (filters.resultValue !== "ALL") next.set("result", filters.resultValue);
  if (filters.triggerValue !== "ALL") next.set("triggerType", filters.triggerValue);
  return next;
}

export function DataQualityExecutionListPage() {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const filters = parseFilters(search);
  const { pageNo, monitorId } = filters;
  const status =
    filters.statusValue === "ALL" ? undefined : (filters.statusValue as DataQualityExecutionStatus);
  const result =
    filters.resultValue === "ALL" ? undefined : (filters.resultValue as DataQualityCheckResult);
  const triggerType =
    filters.triggerValue === "ALL" ? undefined : (filters.triggerValue as DataQualityTriggerType);

  const updateSearch = useCallback(
    (patch: Partial<ExecutionListFilters>) => {
      setSearch((current) => buildFilterSearch({ ...parseFilters(current), ...patch }), {
        replace: true,
      });
    },
    [setSearch],
  );

  const query = useQuery({
    queryKey: [
      ...qualityKeys.executions(scope),
      filters.pageNo,
      filters.monitorId ?? "",
      filters.statusValue,
      filters.resultValue,
      filters.triggerValue,
    ],
    queryFn: ({ signal }) =>
      listQualityExecutions(
        {
          pageNo: filters.pageNo,
          pageSize: PAGE_SIZE,
          monitorId: filters.monitorId,
          status,
          result,
          triggerType,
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
        ? 4000
        : false,
  });
  const records = useMemo(() => query.data?.totalList ?? [], [query.data]);
  const total = query.data?.total ?? 0;

  useEffect(() => {
    if (query.isSuccess && records.length === 0 && total > 0 && pageNo > 1) {
      const lastPage = Math.max(1, Math.ceil(total / PAGE_SIZE));
      if (lastPage !== pageNo) updateSearch({ pageNo: lastPage });
    }
  }, [pageNo, query.isSuccess, records.length, total, updateSearch]);

  return (
    <QualityPageShell
      title="执行记录"
      extra={
        <Button
          size="sm"
          variant="secondary"
          isDisabled={query.isFetching}
          onClick={() => void query.refetch()}
        >
          <RefreshCw size={14} className={query.isFetching ? "animate-spin" : undefined} />
          刷新
        </Button>
      }
    >
      <div className="flex shrink-0 flex-wrap items-center gap-2">
        <div className="w-[150px]">
          <Select<string>
            size="small"
            items={STATUS_ITEMS}
            value={filters.statusValue}
            onValueChange={(value) =>
              updateSearch({ statusValue: String(value ?? "ALL"), pageNo: 1 })
            }
          >
            <SelectTrigger variant="outlined" aria-label="按执行状态筛选">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(STATUS_ITEMS).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[160px]">
          <Select<string>
            size="small"
            items={RESULT_ITEMS}
            value={filters.resultValue}
            onValueChange={(value) =>
              updateSearch({ resultValue: String(value ?? "ALL"), pageNo: 1 })
            }
          >
            <SelectTrigger variant="outlined" aria-label="按检查结果筛选">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(RESULT_ITEMS).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="w-[150px]">
          <Select<string>
            size="small"
            items={TRIGGER_ITEMS}
            value={filters.triggerValue}
            onValueChange={(value) =>
              updateSearch({ triggerValue: String(value ?? "ALL"), pageNo: 1 })
            }
          >
            <SelectTrigger variant="outlined" aria-label="按触发方式筛选">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(TRIGGER_ITEMS).map(([value, label]) => (
                <SelectItem key={value} value={value}>
                  <SelectItemText>{label}</SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {monitorId ? (
          <Button
            size="sm"
            variant="secondary"
            onClick={() => updateSearch({ monitorId: undefined, pageNo: 1 })}
          >
            清除监控筛选 #{monitorId}
          </Button>
        ) : null}
      </div>
      {query.isError ? (
        <div className="mt-3">
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "执行记录加载失败"}
            onRetry={() => void query.refetch()}
          />
        </div>
      ) : null}
      <div className="mt-4 min-h-0 flex-1">
        <DataQualityExecutionTable
          records={records}
          loading={query.isPending}
          pageNo={pageNo}
          pageSize={PAGE_SIZE}
          total={total}
          onPageChange={(page) => updateSearch({ pageNo: page })}
        />
      </div>
    </QualityPageShell>
  );
}
