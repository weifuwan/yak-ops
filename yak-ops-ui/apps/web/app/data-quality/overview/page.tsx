import { useQuery } from "@tanstack/react-query";
import {
  Button,
  Card,
  Input,
  PageHeader,
  Segmented,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Skeleton,
  Tabs,
  TabsList,
  TabsTab,
} from "@yak-ops/yak-ui";
import { Eye, EyeOff, RefreshCw } from "lucide-react";
import { useCallback, useMemo } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { listDataSources } from "@/service/datasource";
import { getQualityOverview } from "@/service/data-quality";
import { QualityLoadError } from "../components/quality-page-state";
import { qualityKeys, useQualityScope } from "../query-keys";
import { OverviewHighlights, ExecutionAnalysis } from "./overview-charts";
import { OverviewTables } from "./overview-tables";

type RangePreset = "today" | "yesterday" | "beforeYesterday" | "7d" | "custom";

const RANGE_OPTIONS: Array<[RangePreset, string]> = [
  ["today", "今日"],
  ["yesterday", "昨日"],
  ["beforeYesterday", "前日"],
  ["7d", "近 7 天"],
  ["custom", "自定义"],
];

function localDateString(date: Date) {
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${date.getFullYear()}-${month}-${day}`;
}

function presetRange(preset: RangePreset) {
  const today = new Date();
  const end = localDateString(today);
  if (preset === "today") return { startDate: end, endDate: end };
  if (preset === "yesterday" || preset === "beforeYesterday") {
    const previous = new Date(today);
    previous.setDate(previous.getDate() - (preset === "yesterday" ? 1 : 2));
    const value = localDateString(previous);
    return { startDate: value, endDate: value };
  }
  const start = new Date(today);
  start.setDate(start.getDate() - 6);
  return { startDate: localDateString(start), endDate: end };
}

export function DataQualityOverviewPage() {
  const scope = useQualityScope();
  const [search, setSearch] = useSearchParams();
  const rangeParam = (search.get("range") as RangePreset | null) ?? "7d";
  const range: RangePreset = RANGE_OPTIONS.some(([value]) => value === rangeParam)
    ? rangeParam
    : "7d";
  const datasourceIdText = search.get("datasourceId") ?? "";
  const datasourceId = Number(datasourceIdText);
  const selectedDatasourceId =
    datasourceIdText && Number.isSafeInteger(datasourceId) && datasourceId > 0
      ? datasourceId
      : undefined;
  const defaultRange = presetRange(range);
  const startDate =
    range === "custom" ? search.get("startDate") || defaultRange.startDate : defaultRange.startDate;
  const endDate =
    range === "custom" ? search.get("endDate") || defaultRange.endDate : defaultRange.endDate;

  const updateSearch = useCallback(
    (patch: Record<string, string | number | boolean | undefined | null>) => {
      setSearch(
        (current) => {
          const next = new URLSearchParams(current);
          for (const [key, value] of Object.entries(patch)) {
            if (value === undefined || value === null || value === "" || value === "ALL") {
              next.delete(key);
            } else {
              next.set(key, String(value));
            }
          }
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );

  const dataSourcesQuery = useQuery({
    queryKey: ["data-quality", scope, "overview-datasources"],
    queryFn: ({ signal }) => listDataSources({ pageNo: 1, pageSize: 200 }, signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });
  const dataSources = useMemo(
    () =>
      (dataSourcesQuery.data?.totalList ?? [])
        .map((item) => ({
          id: Number(item.id),
          name: item.name || `数据源 #${item.id ?? ""}`,
        }))
        .filter((item) => Number.isSafeInteger(item.id) && item.id > 0),
    [dataSourcesQuery.data],
  );

  const query = useQuery({
    queryKey: [...qualityKeys.overview(scope), selectedDatasourceId ?? "", startDate, endDate],
    queryFn: ({ signal }) =>
      getQualityOverview(
        {
          datasourceId: selectedDatasourceId,
          startDate,
          endDate,
        },
        signal,
      ),
    enabled: Boolean(scope),
  });
  const data = query.data;

  const hideGuide = search.get("guide") === "hidden";
  const sourceValue = selectedDatasourceId ? String(selectedDatasourceId) : "ALL";
  const tablePath = (query = "") => {
    const params = new URLSearchParams(query);
    if (selectedDatasourceId) params.set("datasourceId", String(selectedDatasourceId));
    return "/data-quality/tables" + (params.size ? "?" + params.toString() : "");
  };
  const steps = [
    { title: "选择数据表", text: "选择已发布的模型表", action: "选择表", to: tablePath() },
    {
      title: "添加质量规则",
      text: "选择模板，设置校验阈值",
      action: "配置规则",
      to: tablePath("intent=create-rule"),
    },
    {
      title: "新建质量监控",
      text: "关联规则，设置监控触发方式",
      action: "配置监控",
      to: tablePath("monitorMissingOnly=true"),
    },
    {
      title: "设置告警订阅",
      text: "在监控中选择告警策略和接收组",
      action: "管理监控",
      to: "/data-quality/monitors",
    },
  ];
  return (
    <div className="@container min-h-full bg-[var(--yak-color-surface)] text-[var(--yak-components-panel-text)]">
      <div className="border-b border-[var(--yak-color-border)] bg-[var(--yak-components-panel-bg)] px-4">
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 pt-3 pb-1">
          <div>
            <PageHeader title="质量大盘" className="py-0" />
          </div>
          <div className="flex min-w-0 flex-wrap items-center gap-2">
            <Segmented<RangePreset>
              aria-label="业务日期"
              className="max-w-full overflow-x-auto whitespace-nowrap bg-[var(--yak-color-surface-muted)]"
              value={range}
              options={RANGE_OPTIONS.map(([value, label]) => ({ value, label }))}
              onValueChange={(value) =>
                updateSearch({
                  range: value === "7d" ? undefined : value,
                  startDate: value === "custom" ? startDate : undefined,
                  endDate: value === "custom" ? endDate : undefined,
                })
              }
            />
            {range === "custom" ? (
              <div className="flex flex-wrap items-center gap-1 text-xs">
                <Input
                  size="small"
                  variant="outlined"
                  type="date"
                  className="w-36"
                  aria-label="开始业务日期"
                  value={startDate}
                  onChange={(event) => {
                    if (event.target.value)
                      updateSearch({
                        startDate: event.target.value,
                        endDate: event.target.value > endDate ? event.target.value : endDate,
                      });
                  }}
                />
                至
                <Input
                  size="small"
                  variant="outlined"
                  type="date"
                  className="w-36"
                  aria-label="结束业务日期"
                  value={endDate}
                  onChange={(event) => {
                    if (event.target.value)
                      updateSearch({
                        endDate: event.target.value,
                        startDate: event.target.value < startDate ? event.target.value : startDate,
                      });
                  }}
                />
              </div>
            ) : (
              <span className="text-xs text-[var(--yak-color-text-secondary)]">
                {startDate === endDate ? startDate : `${startDate} 至 ${endDate}`}
              </span>
            )}
          </div>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 pb-1">
          <div className="min-w-0">
            {dataSources.length <= 5 ? (
              <Tabs
                value={sourceValue}
                onValueChange={(id) => updateSearch({ datasourceId: String(id) })}
              >
                <TabsList aria-label="数据源" className="flex-wrap gap-x-5 gap-y-1 border-none">
                  <TabsTab value="ALL" className="pb-1">
                    全部
                  </TabsTab>
                  {dataSources.map((item) => (
                    <TabsTab
                      key={item.id}
                      title={item.name}
                      value={String(item.id)}
                      className="max-w-40 truncate pb-1"
                    >
                      {item.name}
                    </TabsTab>
                  ))}
                </TabsList>
              </Tabs>
            ) : (
              <div className="w-52">
                <Select<string>
                  size="small"
                  items={{
                    ALL: "全部数据源",
                    ...Object.fromEntries(dataSources.map((item) => [String(item.id), item.name])),
                  }}
                  value={sourceValue}
                  onValueChange={(id) => updateSearch({ datasourceId: id })}
                >
                  <SelectTrigger variant="outlined" aria-label="数据源">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="ALL">
                      <SelectItemText>全部数据源</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                    {dataSources.map((item) => (
                      <SelectItem key={item.id} value={String(item.id)}>
                        <SelectItemText>{item.name}</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
            )}
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Button
              variant="ghost"
              size="sm"
              onClick={() => updateSearch({ guide: hideGuide ? undefined : "hidden" })}
            >
              {hideGuide ? <Eye size={14} /> : <EyeOff size={14} />}
              {hideGuide ? "显示引导" : "隐藏引导"}
            </Button>
            <Button
              size="sm"
              variant="secondary"
              isDisabled={query.isFetching || !scope}
              onClick={() => {
                void query.refetch();
                void dataSourcesQuery.refetch();
              }}
            >
              <RefreshCw
                size={14}
                className={query.isFetching ? "motion-safe:animate-spin" : undefined}
              />
              刷新
            </Button>
          </div>
        </div>
      </div>
      <div className="space-y-4 p-4">
        {dataSourcesQuery.isError && (
          <QualityLoadError
            message="数据源列表加载失败"
            onRetry={() => void dataSourcesQuery.refetch()}
          />
        )}
        {!hideGuide && (
          <Card className="rounded-sm p-4">
            <h2 className="mb-3 text-sm font-semibold">新建质量监控</h2>
            <ol className="grid gap-4 @min-[540px]:grid-cols-2 @min-[980px]:grid-cols-4">
              {steps.map((step, index) => (
                <li className="flex gap-3" key={step.title}>
                  <span className="grid size-6 shrink-0 place-items-center rounded-full bg-[var(--yak-color-primary)]/10 text-xs font-medium text-[var(--yak-color-primary)]">
                    {index + 1}
                  </span>
                  <div className="min-w-0 flex-1 text-xs">
                    <div className="flex items-center gap-4 font-semibold leading-6">
                      {step.title}
                      {index < 3 && (
                        <span
                          aria-hidden="true"
                          className="hidden h-px flex-1 bg-[var(--yak-color-border)] @min-[980px]:block"
                        />
                      )}
                    </div>
                    <p className="mt-1 mb-2 text-[var(--yak-color-text-secondary)]">{step.text}</p>
                    <Link className="text-[var(--yak-color-primary)] hover:underline" to={step.to}>
                      {step.action}
                    </Link>
                  </div>
                </li>
              ))}
            </ol>
          </Card>
        )}
        {query.isError ? (
          <QualityLoadError
            message={query.error instanceof Error ? query.error.message : "质量大盘加载失败"}
            onRetry={() => void query.refetch()}
          />
        ) : query.isPending || !data ? (
          <div className="grid gap-4 @min-[1040px]:grid-cols-2">
            {Array.from({ length: 4 }, (_, index) => (
              <Skeleton key={index} className="h-72 rounded-sm" />
            ))}
          </div>
        ) : (
          <>
            <div className="grid gap-4 @min-[1040px]:grid-cols-2">
              <OverviewHighlights
                tablesUrl={tablePath()}
                data={data}
                tables={search.get("focus") !== "rule"}
                onChange={(value) => updateSearch({ focus: value === "rule" ? value : undefined })}
              />
              <ExecutionAnalysis
                data={data}
                rules={search.get("trend") === "rules"}
                onChange={(value) => updateSearch({ trend: value === "rules" ? value : undefined })}
              />
            </div>
            <OverviewTables data={data} tablePath={tablePath} />
          </>
        )}
      </div>
    </div>
  );
}
