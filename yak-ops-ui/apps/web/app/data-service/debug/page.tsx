import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  Empty,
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
  Spinner,
  Table,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import {
  Braces,
  Download,
  FileCode2,
  History,
  Play,
  Plus,
  RotateCcw,
  Terminal,
} from "lucide-react";
import { memo, useEffect, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";

import { DataSyncSearchableSelect } from "@/app/data-sync/components/searchable-select";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  getDataService,
  getDataServiceDocumentation,
  listDataServices,
  testDataService,
  type DataServiceApi,
  type DataServiceParameterDoc,
  type DataServiceQueryResult,
} from "@/service/data-service";

import { CopyButton } from "../components/copy-button";
import {
  authModeLabel,
  buildCurlCommand,
  buildRuntimeUrl,
  formatCount,
  parameterOperatorLabel,
} from "../shared";

const REQUEST_VIEWS = [
  { value: "json", label: "JSON" },
  { value: "curl", label: "cURL" },
] as const;
const RESULT_VIEWS = [
  { value: "table", label: "表格" },
  { value: "json", label: "JSON" },
] as const;
const PAGE_DEFAULTS = { pageNum: "1", pageSize: "20", returnTotalNum: "true" };
const panelHeader =
  "flex min-h-12 shrink-0 flex-wrap items-center justify-between gap-2 border-b border-black/[0.07] px-5 py-2";
const codeStyle =
  "min-h-0 flex-1 overflow-auto bg-[#f8f9fb] px-5 py-4 font-mono text-xs leading-6 text-slate-700";

export function DataServiceDebugPage() {
  const [search, setSearch] = useSearchParams();
  const navigate = useNavigate();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const apisQuery = useQuery({
    queryKey: ["data-service", scope, "apis", "debug"],
    queryFn: ({ signal }) => listDataServices({ pageNo: 1, pageSize: 200 }, signal),
    enabled: Boolean(scope),
  });
  const listedApis = apisQuery.data?.totalList ?? [];
  const apiId = search.get("apiId");
  const id = Number(apiId);
  const listedApi = listedApis.find((api) => String(api.id) === apiId);
  const needsLookup = apisQuery.isSuccess && !listedApi && Number.isSafeInteger(id) && id > 0;
  const linkedApi = useQuery({
    queryKey: ["data-service", scope, "api", id],
    queryFn: ({ signal }) => getDataService(id, signal),
    enabled: needsLookup,
  });
  const apis = needsLookup && linkedApi.data ? [linkedApi.data, ...listedApis] : listedApis;
  const selected = needsLookup
    ? linkedApi.data
    : (listedApi ?? listedApis.find((api) => api.enabled) ?? listedApis[0]);
  const selectedId = selected && String(selected.id);

  useEffect(() => {
    if (selectedId && selectedId !== apiId) {
      const next = new URLSearchParams(search);
      next.set("apiId", selectedId);
      setSearch(next, { replace: true });
    }
  }, [apiId, selectedId, search, setSearch]);

  return (
    <div className="flex h-full min-w-0 flex-col bg-white">
      <PageHeader
        title="API 调试"
        bordered
        className="shrink-0 items-center px-5 py-3"
        extra={
          selected && (
            <Button
              size="sm"
              variant="ghost"
              onClick={() => navigate(`/data-service/logs?apiId=${selected.id}`)}
            >
              <History size={14} />
              调用记录
            </Button>
          )
        }
      />
      {apisQuery.isPending || (needsLookup && linkedApi.isPending) ? (
        <div className="grid flex-1 place-items-center">
          <Spinner size="xlarge" label="加载 API 列表" />
        </div>
      ) : apisQuery.isError ? (
        <Empty
          className="flex-1"
          title="API 列表加载失败"
          description={apisQuery.error.message}
          action={
            <Button size="sm" onClick={() => void apisQuery.refetch()}>
              重新加载
            </Button>
          }
        />
      ) : needsLookup && linkedApi.isError ? (
        <Empty
          className="flex-1"
          title="无法加载指定的 API"
          description={linkedApi.error.message}
          action={
            <Button size="sm" onClick={() => navigate("/data-service")}>
              返回 API 管理
            </Button>
          }
        />
      ) : (
        <DebugWorkspace
          key={`${scope}:${selectedId}`}
          scope={scope}
          apis={apis}
          selected={selected}
          onSelect={(id) => {
            const next = new URLSearchParams(search);
            next.set("apiId", id);
            setSearch(next);
          }}
          onRefresh={() => void apisQuery.refetch()}
          refreshing={apisQuery.isFetching}
        />
      )}
    </div>
  );
}

function DebugWorkspace({
  scope,
  apis,
  selected,
  onSelect,
  onRefresh,
  refreshing,
}: {
  scope: string;
  apis: DataServiceApi[];
  selected?: DataServiceApi;
  onSelect: (id: string) => void;
  onRefresh: () => void;
  refreshing: boolean;
}) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [values, setValues] = useState<Record<string, string>>({});
  const [requestView, setRequestView] = useState<"json" | "curl">("json");
  const docKey = ["data-service", scope, "documentation", selected?.id];
  const docs = useQuery({
    queryKey: docKey,
    queryFn: ({ signal }) => getDataServiceDocumentation(selected!.id, signal),
    enabled: Boolean(selected),
  });
  const test = useMutation({
    mutationFn: (payload: Record<string, string>) => testDataService(selected!.id, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: docKey });
    },
  });

  const meta = new Map(docs.data?.parameters.map((item) => [item.name, item]));
  const pageDefaults: Record<string, string> = selected?.paginationEnabled ? PAGE_DEFAULTS : {};
  const names = [...new Set([...(selected?.parameterNames ?? []), ...Object.keys(pageDefaults)])];
  const parameters = Object.fromEntries(
    names.map((name) => [
      name,
      values[name] ?? pageDefaults[name] ?? meta.get(name)?.defaultValue ?? "",
    ]),
  );
  const payload = Object.fromEntries(
    Object.entries(parameters).filter(([, value]) => value !== ""),
  );
  const query = new URLSearchParams(payload).toString();
  const endpoint = selected ? buildRuntimeUrl(selected.runtimePath) : "";
  const requestUrl = query ? `${endpoint}?${query}` : endpoint;
  const preview =
    selected &&
    (requestView === "curl"
      ? buildCurlCommand(requestUrl, [], selected.authMode)
      : JSON.stringify(
          { method: "GET", endpoint, auth: authModeLabel(selected.authMode), parameters: payload },
          null,
          2,
        ));
  const errorParam = names.find((name) => test.error?.message.includes(name));

  return (
    <div className="grid min-w-0 flex-1 grid-cols-1 lg:min-h-[520px] lg:grid-cols-[minmax(320px,2fr)_minmax(0,3fr)] lg:grid-rows-[minmax(0,1fr)]">
      <section className="flex min-h-0 min-w-0 flex-col border-black/10 max-lg:border-b lg:border-r">
        <div className={panelHeader}>
          <h2 className="text-sm font-semibold">请求配置</h2>
          {selected && (
            <Badge
              tone={
                selected.enabled ? "success" : selected.publishedVersionNo ? "warning" : "neutral"
              }
            >
              {selected.enabled ? "运行中" : selected.publishedVersionNo ? "已下线" : "草稿未发布"}
            </Badge>
          )}
        </div>
        {selected ? (
          <>
            <div className="min-h-0 flex-1 space-y-5 p-5 lg:overflow-y-auto">
              <div className="space-y-2.5">
                <DataSyncSearchableSelect
                  value={String(selected.id)}
                  options={apis.map((api) => ({
                    value: String(api.id),
                    label: api.name,
                    searchText: api.runtimePath,
                    status: api.path,
                  }))}
                  showStatusInValue={false}
                  ariaLabel="选择 API"
                  placeholder="请选择 API"
                  searchPlaceholder="搜索 API 名称或路径"
                  emptyText="未找到匹配的 API"
                  triggerClassName="h-9"
                  onRefresh={onRefresh}
                  refreshing={refreshing}
                  onValueChange={onSelect}
                />
                <div className="flex items-center gap-2 font-mono text-xs">
                  <span className="rounded bg-emerald-50 px-1.5 py-0.5 font-semibold text-emerald-700">
                    GET
                  </span>
                  <span className="min-w-0 flex-1 break-all text-slate-600">
                    {selected.runtimePath}
                  </span>
                  <CopyButton
                    text={requestUrl}
                    label="复制地址"
                    successMessage="调用地址已复制"
                    variant="ghost"
                    isIconOnly
                  />
                </div>
                {selected.authMode === "API_KEY" && (
                  <p className="text-xs leading-5 text-slate-500">
                    控制台调试会跳过 API Key 和 IP 访问限制。
                  </p>
                )}
              </div>
              <div className="space-y-4 border-t border-black/[0.07] pt-4">
                <h3 className="text-[13px] font-semibold">请求参数</h3>
                {docs.isError && (
                  <Alert>
                    参数文档加载失败，仍可手动填写参数。
                    <Button size="sm" variant="ghost" onClick={() => void docs.refetch()}>
                      重试
                    </Button>
                  </Alert>
                )}
                {docs.isPending ? (
                  <Spinner label="加载请求参数" />
                ) : names.length ? (
                  names.map((name) => (
                    <ParameterField
                      key={name}
                      name={name}
                      meta={meta.get(name)}
                      value={parameters[name]}
                      pageDefault={pageDefaults[name]}
                      invalid={name === errorParam}
                      onChange={(value) => setValues((current) => ({ ...current, [name]: value }))}
                    />
                  ))
                ) : (
                  <p className="text-xs text-slate-500">当前 API 无需填写参数，可直接开始测试。</p>
                )}
              </div>
            </div>
            <div className="flex shrink-0 items-center gap-2 border-t border-black/[0.07] px-5 py-4">
              <Button
                isPending={test.isPending}
                isDisabled={docs.isPending}
                onClick={() => test.mutate(payload, { onSuccess: () => toast.success("测试成功") })}
              >
                <Play size={14} />
                开始测试
              </Button>
              <Button
                variant="ghost"
                isDisabled={test.isPending}
                onClick={() => {
                  setValues({});
                  test.reset();
                }}
              >
                <RotateCcw size={14} />
                重置
              </Button>
            </div>
          </>
        ) : (
          <Empty
            className="flex-1"
            icon={<FileCode2 size={36} strokeWidth={1.4} />}
            title="暂无可调试的 API"
            description="新建 API 后，即可在这里配置参数并测试查询。"
            action={
              <Button onClick={() => navigate("/data-service/new")}>
                <Plus size={15} />
                新建 API
              </Button>
            }
          />
        )}
      </section>
      <div className="grid min-h-0 min-w-0 grid-cols-1 max-lg:grid-rows-[minmax(220px,auto)_minmax(280px,auto)] lg:grid-rows-[minmax(0,42fr)_minmax(0,58fr)]">
        <section className="flex min-h-0 min-w-0 flex-col border-b border-black/10">
          <div className={panelHeader}>
            <h2 className="text-sm font-semibold">请求详情</h2>
            {preview && (
              <div className="flex items-center gap-2">
                <Segmented
                  aria-label="请求格式"
                  options={REQUEST_VIEWS}
                  value={requestView}
                  onValueChange={setRequestView}
                />
                <CopyButton
                  text={preview}
                  label={requestView === "curl" ? "复制 cURL" : "复制请求 JSON"}
                  isIconOnly
                  variant="ghost"
                />
              </div>
            )}
          </div>
          {preview ? (
            <pre className={`${codeStyle} max-lg:max-h-80 whitespace-pre-wrap break-all`}>
              {preview}
            </pre>
          ) : (
            <Empty
              className="flex-1 bg-[#f8f9fb]"
              icon={<Braces size={26} />}
              description="选择 API 后可预览请求详情"
            />
          )}
        </section>
        <ResponsePanel
          result={test.data}
          running={test.isPending}
          error={test.error?.message}
          errorParam={errorParam}
        />
      </div>
    </div>
  );
}

function ParameterField({
  name,
  value,
  meta,
  pageDefault,
  invalid,
  onChange,
}: {
  name: string;
  value: string;
  meta?: DataServiceParameterDoc;
  pageDefault?: string;
  invalid: boolean;
  onChange: (value: string) => void;
}) {
  const defaultValue = pageDefault ?? meta?.defaultValue;
  const ariaProps = {
    "aria-label": name,
    "aria-invalid": invalid || undefined,
    "aria-describedby": invalid ? "ds-debug-error-message" : undefined,
  };
  const options = {
    __EMPTY__: defaultValue ? `不传（默认 ${defaultValue}）` : "不传（使用默认）",
    true: "true",
    false: "false",
  };
  return (
    <div className="space-y-1.5 text-xs">
      <div className="flex flex-wrap items-center gap-2">
        <span
          className={
            invalid ? "break-all font-mono text-red-600" : "break-all font-mono font-medium"
          }
        >
          {name}
        </span>
        {meta?.required && <span className="text-red-500">必填</span>}
        {meta?.type && <span className="text-slate-500">{meta.type}</span>}
        {meta?.operator && meta.operator !== "EQ" && (
          <span className="text-slate-500">{parameterOperatorLabel(meta.operator)}</span>
        )}
        {meta?.location === "BODY" && <span className="text-slate-500">Body</span>}
      </div>
      {meta?.type === "BOOLEAN" || (pageDefault && name === "returnTotalNum") ? (
        <Select
          size="small"
          items={options}
          value={value || "__EMPTY__"}
          onValueChange={(next) => onChange(next === "__EMPTY__" ? "" : String(next))}
        >
          <SelectTrigger
            variant="outlined"
            {...ariaProps}
            className={invalid ? "border-[var(--yak-components-input-border-danger)]" : undefined}
          >
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {Object.entries(options).map(([key, label]) => (
              <SelectItem key={key} value={key}>
                <SelectItemText>{label}</SelectItemText>
                <SelectItemIndicator />
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      ) : (
        <Input
          size="small"
          variant="outlined"
          {...ariaProps}
          value={value}
          placeholder={
            defaultValue
              ? `默认 ${defaultValue}`
              : meta?.example
                ? `示例 ${meta.example}`
                : `请输入 ${name}`
          }
          onChange={(event) => onChange(event.target.value)}
        />
      )}
      {meta?.description && (
        <p className="break-words leading-5 text-slate-500">{meta.description}</p>
      )}
    </div>
  );
}

function ResponsePanel({
  result,
  running,
  error,
  errorParam,
}: {
  result?: DataServiceQueryResult;
  running: boolean;
  error?: string;
  errorParam?: string;
}) {
  return (
    <section className="flex min-h-0 min-w-0 flex-col" aria-busy={running}>
      {result ? (
        <ResponseResult result={result} />
      ) : (
        <>
          <div className={panelHeader}>
            <h2 className="text-sm font-semibold">返回内容</h2>
          </div>
          <div className="flex min-h-0 flex-1 flex-col overflow-auto">
            {running ? (
              <Empty
                className="flex-1"
                icon={<Spinner size="xlarge" label="正在执行测试" />}
                description="正在执行测试…"
              />
            ) : error ? (
              <div className="p-5">
                <Alert id="ds-debug-error-message">
                  <div className="space-y-1">
                    <p>测试失败，{error}</p>
                    {errorParam && <p>请检查参数 {errorParam}</p>}
                  </div>
                </Alert>
              </div>
            ) : (
              <Empty
                className="flex-1"
                icon={<Terminal size={26} />}
                description="测试结果将在这里显示"
              />
            )}
          </div>
        </>
      )}
    </section>
  );
}

const ResponseResult = memo(function ResponseResult({
  result,
}: {
  result: DataServiceQueryResult;
}) {
  const [view, setView] = useState<"table" | "json">("table");
  const json = JSON.stringify(result, null, 2);
  const downloadResult = () => {
    const url = URL.createObjectURL(new Blob([json], { type: "application/json" }));
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = `data-service-result-${result.requestId || "test"}.json`;
    anchor.click();
    URL.revokeObjectURL(url);
  };
  const columns: TableColumns<Record<string, unknown>> = result.columns.map((column) => ({
    key: column,
    title: column,
    minWidth: 120,
    render: (_value, record) => {
      const value = record[column];
      return value == null
        ? "-"
        : typeof value === "object"
          ? JSON.stringify(value)
          : String(value);
    },
  }));
  return (
    <>
      <div className={panelHeader}>
        <h2 className="text-sm font-semibold">返回内容</h2>
        <div className="flex items-center gap-1">
          <Segmented
            aria-label="响应格式"
            value={view}
            options={RESULT_VIEWS}
            onValueChange={setView}
          />
          <CopyButton
            text={json}
            label="复制 JSON"
            successMessage="响应 JSON 已复制"
            isIconOnly
            variant="ghost"
          />
          <Button
            size="sm"
            isIconOnly
            variant="ghost"
            title="下载 JSON"
            aria-label="下载 JSON"
            onClick={downloadResult}
          >
            <Download size={14} />
          </Button>
        </div>
      </div>
      <div className="min-h-0 flex-1 overflow-auto max-lg:max-h-[480px]">
        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 px-5 py-2.5 text-xs text-slate-600">
          <span className="font-medium text-emerald-700">200 OK</span>
          <span>{formatCount(result.durationMs)} ms</span>
          <span>{formatCount(result.rowCount)} 行</span>
          {result.pageNum != null && <span>第 {result.pageNum} 页</span>}
          {result.totalNum != null && (
            <span>
              {result.totalNumCapped ? "上限内共 " : "共 "}
              {formatCount(result.totalNum)} 行
            </span>
          )}
          {result.truncated && (
            <Badge tone="warning">
              {result.totalNumCapped ? "已按最大返回行数截断" : "结果已截断"}
            </Badge>
          )}
          {result.requestId && (
            <span className="flex min-w-0 items-center gap-1">
              <span className="truncate" title={result.requestId}>
                Request ID {result.requestId}
              </span>
              <CopyButton
                text={result.requestId}
                label="复制 Request ID"
                successMessage="Request ID 已复制"
                isIconOnly
                variant="ghost"
              />
            </span>
          )}
        </div>
        {view === "json" ? (
          <pre className={codeStyle}>{json}</pre>
        ) : (
          <div className="px-5 pb-4">
            <Table
              columns={columns}
              dataSource={result.rows.map((row, index) => ({ ...row, __rowKey: index }))}
              rowKey="__rowKey"
              bordered
              pagination={false}
              emptyText="查询成功，但未返回数据"
            />
          </div>
        )}
      </div>
    </>
  );
});
