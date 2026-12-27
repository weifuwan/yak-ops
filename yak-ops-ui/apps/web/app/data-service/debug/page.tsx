import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  Input,
  PageHeader,
  SectionCard,
  Segmented,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Table,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { useEffect, useMemo, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  getDataServiceDocumentation,
  listDataServices,
  testDataService,
  type DataServiceApi,
  type DataServiceParameterDoc,
  type DataServiceQueryResult,
} from "@/service/data-service";

import { CopyButton } from "../components/copy-button";
import { buildCurlCommand, buildRuntimeUrl, formatCount, parameterOperatorLabel } from "../shared";

const RESULT_VIEWS = [
  { value: "table", label: "表格" },
  { value: "json", label: "JSON" },
];

export function DataServiceDebugPage() {
  const [search, setSearch] = useSearchParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const [apiId, setApiId] = useState(search.get("apiId") ?? "");
  const [parameters, setParameters] = useState<Record<string, string>>({});
  const [result, setResult] = useState<DataServiceQueryResult>();
  const [resultView, setResultView] = useState<"table" | "json">("table");
  const [errorMessage, setErrorMessage] = useState<string>();
  const [running, setRunning] = useState(false);

  const apisQuery = useQuery({
    queryKey: ["data-service", scope, "apis", "debug"],
    queryFn: ({ signal }) => listDataServices({ pageNo: 1, pageSize: 200 }, signal),
    enabled: Boolean(scope),
  });
  const apis = apisQuery.data?.totalList ?? [];
  const apiItems = useMemo(
    () => Object.fromEntries(apis.map((api) => [String(api.id), `${api.name} (${api.path})`])),
    [apis],
  );
  const selected = apis.find((api) => String(api.id) === apiId);
  const documentationQuery = useQuery({
    queryKey: ["data-service", scope, "documentation", selected?.id],
    queryFn: ({ signal }) => getDataServiceDocumentation(selected!.id, signal),
    enabled: Boolean(scope && selected?.id),
  });
  const parameterMeta = useMemo(
    () =>
      new Map(
        (documentationQuery.data?.parameters ?? []).map((parameter) => [parameter.name, parameter]),
      ),
    [documentationQuery.data],
  );

  useEffect(() => {
    if (!selected) return;
    setResult(undefined);
    setErrorMessage(undefined);
    setResultView("table");
    const initial: Record<string, string> = Object.fromEntries(
      selected.parameterNames.map((name) => [name, ""]),
    );
    if (selected.paginationEnabled) {
      initial.pageNum = "1";
      initial.pageSize = "20";
      initial.returnTotalNum = "true";
    }
    setParameters(initial);
  }, [selected?.id]);

  useEffect(() => {
    const documented = documentationQuery.data?.parameters ?? [];
    if (!selected || documented.length === 0) return;
    setParameters((current) => {
      let changed = false;
      const next = { ...current };
      for (const parameter of documented) {
        if ((next[parameter.name] ?? "") === "" && parameter.defaultValue) {
          next[parameter.name] = parameter.defaultValue;
          changed = true;
        }
      }
      return changed ? next : current;
    });
  }, [documentationQuery.data, selected?.id]);

  const errorParam = useMemo(() => {
    if (!errorMessage || !selected) return undefined;
    const names = [
      ...selected.parameterNames,
      ...(selected.paginationEnabled ? ["pageNum", "pageSize", "returnTotalNum"] : []),
    ];
    return names.find((name) => errorMessage.includes(name));
  }, [errorMessage, selected]);

  const selectApi = (value: string) => {
    setApiId(value);
    setSearch((current) => {
      const next = new URLSearchParams(current);
      if (value) next.set("apiId", value);
      else next.delete("apiId");
      return next;
    });
  };

  const requestQuery = useMemo(() => {
    const query = new URLSearchParams();
    for (const [key, value] of Object.entries(parameters)) {
      if (value !== "") query.set(key, value);
    }
    return query.toString();
  }, [parameters]);

  const runtimeUrl = selected ? buildRuntimeUrl(selected.runtimePath) : "";
  const requestUrl = runtimeUrl
    ? requestQuery
      ? `${runtimeUrl}?${requestQuery}`
      : runtimeUrl
    : "";
  const curlCommand = selected
    ? `${buildCurlCommand(requestUrl, [], selected.authMode, false)}`
    : "";

  const downloadResult = () => {
    if (!result) return;
    const blob = new Blob([JSON.stringify(result, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = `data-service-result-${result.requestId || "test"}.json`;
    document.body.appendChild(anchor);
    anchor.click();
    anchor.remove();
    URL.revokeObjectURL(url);
  };

  const renderParameterInput = (
    name: string,
    meta: DataServiceParameterDoc | undefined,
    invalid: boolean,
  ) => {
    const ariaProps = {
      "aria-invalid": invalid || undefined,
      "aria-describedby": invalid ? "ds-debug-error-message" : undefined,
    };
    if (meta?.type === "BOOLEAN") {
      return (
        <Select
          size="small"
          items={{ __EMPTY__: "不传（使用默认）", true: "true", false: "false" }}
          value={(parameters[name] ?? "") === "" ? "__EMPTY__" : parameters[name]}
          onValueChange={(value) =>
            setParameters((current) => ({
              ...current,
              [name]: value === "__EMPTY__" ? "" : String(value),
            }))
          }
        >
          <SelectTrigger
            variant="outlined"
            className={invalid ? "border-[var(--yak-components-input-border-danger)]" : undefined}
            {...ariaProps}
          >
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="__EMPTY__">
              <SelectItemText>不传（使用默认）</SelectItemText>
              <SelectItemIndicator />
            </SelectItem>
            <SelectItem value="true">
              <SelectItemText>true</SelectItemText>
              <SelectItemIndicator />
            </SelectItem>
            <SelectItem value="false">
              <SelectItemText>false</SelectItemText>
              <SelectItemIndicator />
            </SelectItem>
          </SelectContent>
        </Select>
      );
    }
    return (
      <Input
        size="small"
        variant="outlined"
        value={parameters[name] ?? ""}
        placeholder={
          meta?.defaultValue
            ? `默认 ${meta.defaultValue}`
            : meta?.example
              ? `示例 ${meta.example}`
              : undefined
        }
        {...ariaProps}
        onChange={(event) =>
          setParameters((current) => ({ ...current, [name]: event.target.value }))
        }
      />
    );
  };

  const run = async () => {
    if (!selected) {
      toast.error("请先选择 API");
      return;
    }
    const payload: Record<string, string> = {};
    for (const [key, value] of Object.entries(parameters)) {
      if (value !== "") payload[key] = value;
    }
    setRunning(true);
    setErrorMessage(undefined);
    try {
      setResult(await testDataService(selected.id, payload));
      setResultView("table");
      await queryClient.invalidateQueries({
        queryKey: ["data-service", scope, "documentation", selected.id],
      });
      toast.success("测试成功，已同步响应字段文档");
    } catch (error) {
      setResult(undefined);
      setErrorMessage((error as Error)?.message || "测试调用失败");
    } finally {
      setRunning(false);
    }
  };

  const columns: TableColumns<Record<string, unknown>> = (result?.columns ?? []).map((column) => ({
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
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader
        title="API 调试"
        description="测试已启用 API 的真实查询并记录调用日志"
        bordered
        className="px-6 max-md:px-4"
      />
      <div className="flex flex-col gap-4 p-6 max-md:p-4">
        <SectionCard title="请求">
          <div className="flex flex-col gap-3">
            <div className="flex items-center gap-2">
              <span className="w-24 text-xs text-black/60">选择 API</span>
              <div className="w-[420px] max-w-full">
                <Select
                  size="small"
                  items={apiItems}
                  value={apiId}
                  onValueChange={(value) => selectApi(String(value ?? ""))}
                >
                  <SelectTrigger variant="outlined">
                    <SelectValue placeholder="选择 API" />
                  </SelectTrigger>
                  <SelectContent>
                    {apis.map((api: DataServiceApi) => (
                      <SelectItem key={api.id} value={String(api.id)}>
                        <SelectItemText>{`${api.name} (${api.path})`}</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              {selected ? (
                <Badge
                  tone={
                    selected.enabled
                      ? "success"
                      : selected.publishedVersionNo
                        ? "warning"
                        : "neutral"
                  }
                >
                  {selected.enabled
                    ? "运行中"
                    : selected.publishedVersionNo
                      ? "已下线"
                      : "草稿未发布"}
                </Badge>
              ) : null}
            </div>
            {selected ? (
              <>
                {selected.authMode === "API_KEY" ? (
                  <Alert>
                    <span>管理员调试会跳过 API Key 与 IP 访问限制，以控制台身份执行。</span>
                  </Alert>
                ) : null}
                <div className="grid grid-cols-1 gap-2 md:grid-cols-2">
                  {selected.parameterNames.map((name) => {
                    const meta = parameterMeta.get(name);
                    return (
                      <label key={name} className="flex flex-col gap-1 text-xs">
                        <span className="flex flex-wrap items-center gap-1.5">
                          <span
                            className={errorParam === name ? "font-mono text-red-600" : "font-mono"}
                          >
                            {name}
                          </span>
                          {meta?.required ? <span className="text-red-500">*</span> : null}
                          {meta?.type ? <Badge tone="neutral">{meta.type}</Badge> : null}
                          {meta?.operator && meta.operator !== "EQ" ? (
                            <span className="text-[10px] text-black/45">
                              {parameterOperatorLabel(meta.operator)}
                            </span>
                          ) : null}
                          {meta?.location === "BODY" ? (
                            <span className="text-[10px] text-black/45">Body</span>
                          ) : null}
                        </span>
                        {renderParameterInput(name, meta, errorParam === name)}
                      </label>
                    );
                  })}
                  {selected.paginationEnabled ? (
                    <>
                      <label className="flex flex-col gap-1 text-xs">
                        <span
                          className={
                            errorParam === "pageNum" ? "font-mono text-red-600" : "font-mono"
                          }
                        >
                          pageNum
                        </span>
                        <Input
                          size="small"
                          variant="outlined"
                          value={parameters.pageNum ?? ""}
                          placeholder="默认 1"
                          aria-invalid={errorParam === "pageNum" || undefined}
                          aria-describedby={
                            errorParam === "pageNum" ? "ds-debug-error-message" : undefined
                          }
                          onChange={(event) =>
                            setParameters((current) => ({
                              ...current,
                              pageNum: event.target.value,
                            }))
                          }
                        />
                      </label>
                      <label className="flex flex-col gap-1 text-xs">
                        <span
                          className={
                            errorParam === "pageSize" ? "font-mono text-red-600" : "font-mono"
                          }
                        >
                          pageSize
                        </span>
                        <Input
                          size="small"
                          variant="outlined"
                          value={parameters.pageSize ?? ""}
                          placeholder="默认 20"
                          aria-invalid={errorParam === "pageSize" || undefined}
                          aria-describedby={
                            errorParam === "pageSize" ? "ds-debug-error-message" : undefined
                          }
                          onChange={(event) =>
                            setParameters((current) => ({
                              ...current,
                              pageSize: event.target.value,
                            }))
                          }
                        />
                      </label>
                      <label className="flex flex-col gap-1 text-xs">
                        <span
                          className={
                            errorParam === "returnTotalNum" ? "font-mono text-red-600" : "font-mono"
                          }
                        >
                          returnTotalNum
                        </span>
                        <Select
                          size="small"
                          items={{ __EMPTY__: "不传（默认 true）", true: "true", false: "false" }}
                          value={
                            (parameters.returnTotalNum ?? "") === ""
                              ? "__EMPTY__"
                              : parameters.returnTotalNum
                          }
                          onValueChange={(value) =>
                            setParameters((current) => ({
                              ...current,
                              returnTotalNum: value === "__EMPTY__" ? "" : String(value),
                            }))
                          }
                        >
                          <SelectTrigger
                            variant="outlined"
                            className={
                              errorParam === "returnTotalNum"
                                ? "border-[var(--yak-components-input-border-danger)]"
                                : undefined
                            }
                            aria-invalid={errorParam === "returnTotalNum" || undefined}
                            aria-describedby={
                              errorParam === "returnTotalNum" ? "ds-debug-error-message" : undefined
                            }
                          >
                            <SelectValue />
                          </SelectTrigger>
                          <SelectContent>
                            <SelectItem value="__EMPTY__">
                              <SelectItemText>不传（默认 true）</SelectItemText>
                              <SelectItemIndicator />
                            </SelectItem>
                            <SelectItem value="true">
                              <SelectItemText>true</SelectItemText>
                              <SelectItemIndicator />
                            </SelectItem>
                            <SelectItem value="false">
                              <SelectItemText>false</SelectItemText>
                              <SelectItemIndicator />
                            </SelectItem>
                          </SelectContent>
                        </Select>
                      </label>
                    </>
                  ) : null}
                </div>
                <div className="rounded border border-black/5 bg-black/[0.02] p-3">
                  <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
                    <span className="text-xs font-medium">调用预览</span>
                    <div className="flex gap-1.5">
                      <CopyButton
                        text={requestUrl}
                        label="复制地址"
                        successMessage="调用地址已复制"
                      />
                      <CopyButton
                        text={curlCommand}
                        label="复制 cURL"
                        successMessage="cURL 已复制"
                      />
                    </div>
                  </div>
                  <pre className="overflow-auto whitespace-pre-wrap break-all text-xs">
                    {curlCommand}
                  </pre>
                </div>
                <div>
                  <Button
                    size="sm"
                    variant="primary"
                    isPending={running}
                    onClick={() => void run()}
                  >
                    执行测试
                  </Button>
                </div>
              </>
            ) : !apisQuery.isPending && apis.length === 0 ? (
              <div className="flex flex-wrap items-center justify-between gap-2 rounded border border-black/5 bg-black/[0.02] px-3 py-2">
                <span className="text-xs text-black/55">还没有可调试的 API</span>
                <Button size="sm" variant="secondary" onClick={() => navigate("/data-service/new")}>
                  新建 API
                </Button>
              </div>
            ) : (
              <div className="text-xs text-black/45">请选择一个已创建的 API</div>
            )}
          </div>
        </SectionCard>
        {errorMessage ? (
          <Alert>
            <div id="ds-debug-error-message" className="flex flex-col gap-1">
              <span>测试调用失败：{errorMessage}</span>
              {errorParam ? <span>请检查参数：{errorParam}</span> : null}
            </div>
          </Alert>
        ) : null}
        {result ? (
          <SectionCard title="响应结果">
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-wrap items-center gap-2 text-xs">
                <Badge tone="success">HTTP 200</Badge>
                <Badge tone="neutral">{formatCount(result.rowCount)} 行</Badge>
                <Badge tone="neutral">{formatCount(result.durationMs)} ms</Badge>
                {result.pageNum != null ? (
                  <Badge tone="neutral">第 {result.pageNum} 页</Badge>
                ) : null}
                {result.totalNum != null ? (
                  <Badge tone="neutral">
                    {result.totalNumCapped ? "上限内共 " : "共 "}
                    {formatCount(result.totalNum)} 行
                  </Badge>
                ) : null}
                {result.truncated ? (
                  <Badge tone="warning">
                    {result.totalNumCapped ? "已按最大返回行数截断" : "结果已截断"}
                  </Badge>
                ) : null}
                {result.requestId ? (
                  <span className="flex items-center gap-1">
                    <Badge tone="neutral">Request ID {result.requestId}</Badge>
                    <CopyButton
                      text={result.requestId}
                      label="复制 ID"
                      title="复制 Request ID"
                      successMessage="Request ID 已复制"
                    />
                  </span>
                ) : null}
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <CopyButton
                  text={JSON.stringify(result, null, 2)}
                  label="复制 JSON"
                  successMessage="响应 JSON 已复制"
                />
                <Button size="sm" variant="secondary" onClick={downloadResult}>
                  下载 JSON
                </Button>
                <Segmented
                  value={resultView}
                  options={RESULT_VIEWS}
                  onValueChange={(value) => setResultView(value as "table" | "json")}
                />
              </div>
            </div>
            {resultView === "json" ? (
              <pre className="max-h-[480px] overflow-auto rounded bg-black/5 p-3 text-xs">
                {JSON.stringify(result, null, 2)}
              </pre>
            ) : (
              <Table
                columns={columns}
                dataSource={result.rows.map((row, index) => ({ ...row, __rowKey: index }))}
                rowKey="__rowKey"
                bordered
                pagination={false}
                emptyText="查询成功，但未返回数据"
              />
            )}
          </SectionCard>
        ) : null}
      </div>
    </div>
  );
}
