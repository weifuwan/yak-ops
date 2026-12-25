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
import { useSearchParams } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  getDataServiceDocumentation,
  listDataServices,
  testDataService,
  type DataServiceApi,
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
    setParameters(Object.fromEntries(selected.parameterNames.map((name) => [name, ""])));
  }, [selected]);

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
                <Badge tone={selected.enabled ? "success" : "neutral"}>
                  {selected.enabled ? "运行中" : "已停用"}
                </Badge>
              ) : null}
            </div>
            {selected ? (
              <>
                <div className="grid grid-cols-1 gap-2 md:grid-cols-2">
                  {selected.parameterNames.map((name) => {
                    const meta = parameterMeta.get(name);
                    return (
                      <label key={name} className="flex flex-col gap-1 text-xs">
                        <span className="flex flex-wrap items-center gap-1.5">
                          <span className="font-mono">{name}</span>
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
                          onChange={(event) =>
                            setParameters((current) => ({ ...current, [name]: event.target.value }))
                          }
                        />
                      </label>
                    );
                  })}
                  {selected.paginationEnabled ? (
                    <>
                      <label className="flex flex-col gap-1 text-xs">
                        <span>pageNum</span>
                        <Input
                          size="small"
                          variant="outlined"
                          value={parameters.pageNum ?? ""}
                          placeholder="默认 1"
                          onChange={(event) =>
                            setParameters((current) => ({
                              ...current,
                              pageNum: event.target.value,
                            }))
                          }
                        />
                      </label>
                      <label className="flex flex-col gap-1 text-xs">
                        <span>pageSize</span>
                        <Input
                          size="small"
                          variant="outlined"
                          value={parameters.pageSize ?? ""}
                          placeholder="默认 20"
                          onChange={(event) =>
                            setParameters((current) => ({
                              ...current,
                              pageSize: event.target.value,
                            }))
                          }
                        />
                      </label>
                      <label className="flex flex-col gap-1 text-xs">
                        <span>returnTotalNum</span>
                        <Input
                          size="small"
                          variant="outlined"
                          value={parameters.returnTotalNum ?? ""}
                          placeholder="true / false"
                          onChange={(event) =>
                            setParameters((current) => ({
                              ...current,
                              returnTotalNum: event.target.value,
                            }))
                          }
                        />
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
            ) : (
              <div className="text-xs text-black/45">请选择一个已创建的 API</div>
            )}
          </div>
        </SectionCard>
        {errorMessage ? (
          <Alert>
            <span>测试调用失败：{errorMessage}</span>
          </Alert>
        ) : null}
        {result ? (
          <SectionCard title="响应结果">
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-wrap items-center gap-2 text-xs">
                <Badge tone="neutral">{formatCount(result.rowCount)} 行</Badge>
                <Badge tone="neutral">{formatCount(result.durationMs)} ms</Badge>
                {result.pageNum != null ? (
                  <Badge tone="neutral">第 {result.pageNum} 页</Badge>
                ) : null}
                {result.totalNum != null ? (
                  <Badge tone="neutral">共 {formatCount(result.totalNum)} 行</Badge>
                ) : null}
                {result.truncated ? <Badge tone="warning">结果已按最大返回行数截断</Badge> : null}
                {result.requestId ? (
                  <Badge tone="neutral">Request ID {result.requestId}</Badge>
                ) : null}
              </div>
              <Segmented
                value={resultView}
                options={RESULT_VIEWS}
                onValueChange={(value) => setResultView(value as "table" | "json")}
              />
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
