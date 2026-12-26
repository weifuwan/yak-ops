import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  Input,
  SectionCard,
  Segmented,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Switch,
  toast,
} from "@yak-ops/yak-ui";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";

import {
  getDataServiceDocumentation,
  getDataServiceOpenApi,
  saveDataServiceDocumentation,
  type DataServiceMaskPolicy,
  type DataServiceParameterDoc,
  type DataServiceResponseFieldDoc,
  type DataServiceSchemaType,
} from "@/service/data-service";
import { formatApiTime } from "@/utils/time";

import { CopyButton } from "../components/copy-button";
import { FilterConfigSummary } from "../components/filter-summary";
import {
  PARAMETER_LOCATION_LABELS,
  PARAMETER_OPERATOR_LABELS,
  buildCodeSnippets,
  buildExampleUrl,
  buildPostmanCollection,
} from "../shared";

const FIELD_TYPES: Record<string, string> = {
  STRING: "STRING",
  INTEGER: "INTEGER",
  NUMBER: "NUMBER",
  BOOLEAN: "BOOLEAN",
  DATE: "DATE",
  DATETIME: "DATETIME",
  OBJECT: "OBJECT",
};

const SNIPPET_VIEWS = [
  { value: "curl", label: "cURL" },
  { value: "javascript", label: "JavaScript" },
  { value: "python", label: "Python" },
];

const PARAMETER_TYPES: Record<string, string> = {
  STRING: "STRING",
  INTEGER: "INTEGER",
  NUMBER: "NUMBER",
  BOOLEAN: "BOOLEAN",
  DATE: "DATE",
  DATETIME: "DATETIME",
};

const PAGINATION_NAMES = new Set(["pageNum", "pageSize", "returnTotalNum"]);

const PARAMETER_GRID =
  "grid grid-cols-1 gap-2 md:items-center md:grid-cols-[minmax(110px,1.2fr)_96px_116px_96px_52px_104px_minmax(120px,1.4fr)_minmax(100px,1.1fr)]";

function downloadJson(filename: string, value: unknown) {
  const blob = new Blob([JSON.stringify(value, null, 2)], { type: "application/json" });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = filename;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
}

function safeFileName(name: string): string {
  return name.replace(/[\\/:*?"<>|]+/g, "_").trim() || "data-service";
}

function docSnapshot(
  parameters: DataServiceParameterDoc[],
  responseFields: DataServiceResponseFieldDoc[],
): string {
  return JSON.stringify({ parameters, responseFields });
}

export function DocumentationPanel({
  apiId,
  scope,
  maskPolicies,
}: {
  apiId: number;
  scope: string;
  maskPolicies?: DataServiceMaskPolicy[];
}) {
  const queryClient = useQueryClient();
  const [parameters, setParameters] = useState<DataServiceParameterDoc[]>([]);
  const [responseFields, setResponseFields] = useState<DataServiceResponseFieldDoc[]>([]);
  const [openApiText, setOpenApiText] = useState("");
  const [snippetView, setSnippetView] = useState<"curl" | "javascript" | "python">("curl");
  const [saving, setSaving] = useState(false);

  const query = useQuery({
    queryKey: ["data-service", scope, "documentation", apiId],
    queryFn: ({ signal }) => getDataServiceDocumentation(apiId, signal),
  });

  useEffect(() => {
    if (!query.data) return;
    setParameters(query.data.parameters.map((item) => ({ ...item })));
    setResponseFields(query.data.responseFields.map((item) => ({ ...item })));
  }, [query.data]);

  const savedSnapshot = useMemo(
    () =>
      query.data
        ? docSnapshot(
            query.data.parameters.map((item) => ({ ...item })),
            query.data.responseFields.map((item) => ({ ...item })),
          )
        : "",
    [query.data],
  );
  const dirty = Boolean(query.data) && docSnapshot(parameters, responseFields) !== savedSnapshot;

  useEffect(() => {
    if (!dirty) return;
    const handler = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      event.returnValue = "";
    };
    window.addEventListener("beforeunload", handler);
    return () => window.removeEventListener("beforeunload", handler);
  }, [dirty]);

  const editableParameters = parameters
    .map((parameter, index) => ({ parameter, index }))
    .filter((item) => !PAGINATION_NAMES.has(item.parameter.name));
  const paginationParameters = parameters.filter((parameter) =>
    PAGINATION_NAMES.has(parameter.name),
  );

  const exampleUrl = useMemo(
    () => (query.data ? buildExampleUrl(query.data.runtimePath, parameters) : ""),
    [query.data, parameters],
  );
  const snippets = useMemo(
    () => buildCodeSnippets(exampleUrl, query.data?.authMode),
    [exampleUrl, query.data?.authMode],
  );

  const updateParameter = (index: number, patch: Partial<DataServiceParameterDoc>) => {
    setParameters((current) =>
      current.map((item, itemIndex) => (itemIndex === index ? { ...item, ...patch } : item)),
    );
  };

  const updateResponseField = (index: number, patch: Partial<DataServiceResponseFieldDoc>) => {
    setResponseFields((current) =>
      current.map((item, itemIndex) => (itemIndex === index ? { ...item, ...patch } : item)),
    );
  };

  const save = async () => {
    setSaving(true);
    try {
      await saveDataServiceDocumentation(apiId, {
        parameters: parameters.map((item) => ({
          ...item,
          type: item.type as Exclude<DataServiceSchemaType, "OBJECT">,
          required: Boolean(item.required),
          defaultValue: item.defaultValue?.trim() || null,
          operator: item.operator || "EQ",
          location: item.location || "QUERY",
          description: item.description?.trim() || null,
          example: item.example?.trim() || null,
        })),
        responseFields: responseFields
          .filter((item) => item.name.trim())
          .map((item) => ({
            ...item,
            name: item.name.trim(),
            description: item.description?.trim() || null,
            example: item.example?.trim() || null,
          })),
      });
      toast.success("文档已保存");
      await queryClient.invalidateQueries({
        queryKey: ["data-service", scope, "documentation", apiId],
      });
    } finally {
      setSaving(false);
    }
  };

  const loadOpenApi = async () => {
    const document = await getDataServiceOpenApi(apiId);
    setOpenApiText(JSON.stringify(document, null, 2));
  };

  const downloadOpenApi = async () => {
    const document = await getDataServiceOpenApi(apiId);
    downloadJson(`${safeFileName(query.data?.name ?? "data-service")}-openapi.json`, document);
    toast.success("OpenAPI 文档已下载");
  };

  const downloadPostman = () => {
    if (!query.data) return;
    const collection = buildPostmanCollection(
      query.data.name,
      query.data.description,
      exampleUrl,
      parameters,
      query.data.authMode,
    );
    downloadJson(`${safeFileName(query.data.name)}-postman.json`, collection);
    toast.success("Postman Collection 已下载");
  };

  return (
    <SectionCard title="接口文档">
      {query.data?.schemaStale ? (
        <Alert className="mb-3">
          <span>SQL 已变更，当前保存的响应字段文档可能已过期，请核对后重新保存。</span>
        </Alert>
      ) : null}
      {query.isPending ? <div className="text-xs text-black/50">加载中...</div> : null}
      {query.isError ? <div className="text-xs text-red-600">文档加载失败</div> : null}
      {query.data ? (
        <div className="flex flex-col gap-4">
          <div className="flex flex-wrap items-start gap-2 rounded border border-black/5 bg-black/[0.02] p-2.5 text-xs">
            <span className="w-24 shrink-0 text-black/45">过滤器与脱敏</span>
            <div className="min-w-0 flex-1">
              <FilterConfigSummary config={query.data.filterConfig} policies={maskPolicies} />
            </div>
          </div>

          <div>
            <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
              <span className="text-sm font-medium">请求参数</span>
            </div>
            <div className="hidden px-2.5 pb-1 text-[11px] text-black/40 md:grid md:grid-cols-[minmax(110px,1.2fr)_96px_116px_96px_52px_104px_minmax(120px,1.4fr)_minmax(100px,1.1fr)] md:gap-2">
              <span>参数</span>
              <span>类型</span>
              <span>操作符</span>
              <span>位置</span>
              <span>必填</span>
              <span>默认值</span>
              <span>说明</span>
              <span>示例</span>
            </div>
            <div className="flex flex-col gap-2">
              {editableParameters.map(({ parameter, index }) => (
                <div
                  key={parameter.name}
                  className={`${PARAMETER_GRID} rounded border border-black/5 p-2.5`}
                >
                  <div className="flex min-w-0 items-center gap-1.5 text-xs">
                    <span className="truncate font-mono font-medium">{parameter.name}</span>
                  </div>
                  <Select
                    size="small"
                    items={PARAMETER_TYPES}
                    value={parameter.type}
                    onValueChange={(value) =>
                      updateParameter(index, {
                        type: String(value) as Exclude<DataServiceSchemaType, "OBJECT">,
                      })
                    }
                  >
                    <SelectTrigger variant="outlined" aria-label={`${parameter.name} 类型`}>
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {Object.entries(PARAMETER_TYPES).map(([value, label]) => (
                        <SelectItem key={value} value={value}>
                          <SelectItemText>{label}</SelectItemText>
                          <SelectItemIndicator />
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                  <Select
                    size="small"
                    items={PARAMETER_OPERATOR_LABELS}
                    value={parameter.operator || "EQ"}
                    onValueChange={(value) => updateParameter(index, { operator: String(value) })}
                  >
                    <SelectTrigger variant="outlined" aria-label={`${parameter.name} 操作符`}>
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {Object.entries(PARAMETER_OPERATOR_LABELS).map(([value, label]) => (
                        <SelectItem key={value} value={value}>
                          <SelectItemText>{label}</SelectItemText>
                          <SelectItemIndicator />
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                  <Select
                    size="small"
                    items={PARAMETER_LOCATION_LABELS}
                    value={parameter.location || "QUERY"}
                    onValueChange={(value) => updateParameter(index, { location: String(value) })}
                  >
                    <SelectTrigger variant="outlined" aria-label={`${parameter.name} 位置`}>
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {Object.entries(PARAMETER_LOCATION_LABELS).map(([value, label]) => (
                        <SelectItem key={value} value={value}>
                          <SelectItemText>{label}</SelectItemText>
                          <SelectItemIndicator />
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                  <div className="flex items-center md:justify-center">
                    <Switch
                      size="small"
                      checked={Boolean(parameter.required)}
                      onCheckedChange={(checked) =>
                        updateParameter(index, { required: Boolean(checked) })
                      }
                    />
                  </div>
                  <Input
                    size="small"
                    variant="outlined"
                    aria-label={`${parameter.name} 默认值`}
                    placeholder="默认值"
                    value={parameter.defaultValue ?? ""}
                    onChange={(event) =>
                      updateParameter(index, { defaultValue: event.target.value })
                    }
                  />
                  <Input
                    size="small"
                    variant="outlined"
                    aria-label={`${parameter.name} 说明`}
                    placeholder="说明"
                    value={parameter.description ?? ""}
                    onChange={(event) =>
                      updateParameter(index, { description: event.target.value })
                    }
                  />
                  <Input
                    size="small"
                    variant="outlined"
                    aria-label={`${parameter.name} 示例`}
                    placeholder="示例"
                    value={parameter.example ?? ""}
                    onChange={(event) => updateParameter(index, { example: event.target.value })}
                  />
                </div>
              ))}
              {editableParameters.length === 0 && paginationParameters.length === 0 ? (
                <div className="text-xs text-black/45">SQL 中没有命名参数</div>
              ) : null}
            </div>
            {paginationParameters.length > 0 ? (
              <div className="mt-3 rounded border border-black/5 bg-black/[0.02] p-2.5">
                <div className="mb-1.5 text-xs font-medium">分页参数（系统内置）</div>
                <div className="flex flex-col gap-1 text-xs text-black/60">
                  {paginationParameters.map((parameter) => (
                    <div key={parameter.name} className="flex flex-wrap items-center gap-2">
                      <span className="w-28 font-mono">{parameter.name}</span>
                      <span>{parameter.type}</span>
                      <span>默认 {parameter.defaultValue || "-"}</span>
                      <span className="text-black/45">{parameter.description || ""}</span>
                    </div>
                  ))}
                </div>
              </div>
            ) : null}
          </div>

          <div>
            <div className="mb-2 flex items-center justify-between">
              <span className="text-sm font-medium">响应字段</span>
              <Button
                size="sm"
                variant="secondary"
                onClick={() =>
                  setResponseFields([
                    ...responseFields,
                    { name: "", type: "STRING", nullable: false, description: "", example: "" },
                  ])
                }
              >
                添加字段
              </Button>
            </div>
            {responseFields.length > 0 ? (
              <div className="hidden grid-cols-12 gap-2 px-0 pb-1 text-[11px] text-black/40 md:grid">
                <span className="col-span-2">字段名</span>
                <span className="col-span-2">类型</span>
                <span className="col-span-3">说明</span>
                <span className="col-span-3">示例</span>
                <span className="col-span-2" />
              </div>
            ) : null}
            <div className="flex flex-col gap-2">
              {responseFields.map((field, index) => (
                <div key={index} className="grid grid-cols-12 items-center gap-2">
                  <div className="col-span-2">
                    <Input
                      size="small"
                      variant="outlined"
                      placeholder="字段名"
                      value={field.name}
                      onChange={(event) => updateResponseField(index, { name: event.target.value })}
                    />
                  </div>
                  <div className="col-span-2">
                    <Select
                      size="small"
                      items={FIELD_TYPES}
                      value={field.type}
                      onValueChange={(value) =>
                        updateResponseField(index, {
                          type: String(value) as DataServiceSchemaType,
                        })
                      }
                    >
                      <SelectTrigger variant="outlined">
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        {Object.entries(FIELD_TYPES).map(([value, label]) => (
                          <SelectItem key={value} value={value}>
                            <SelectItemText>{label}</SelectItemText>
                            <SelectItemIndicator />
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </div>
                  <div className="col-span-3">
                    <Input
                      size="small"
                      variant="outlined"
                      placeholder="字段说明"
                      value={field.description ?? ""}
                      onChange={(event) =>
                        updateResponseField(index, { description: event.target.value })
                      }
                    />
                  </div>
                  <div className="col-span-3">
                    <Input
                      size="small"
                      variant="outlined"
                      placeholder="示例值"
                      value={field.example ?? ""}
                      onChange={(event) =>
                        updateResponseField(index, { example: event.target.value })
                      }
                    />
                  </div>
                  <div className="col-span-2">
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={() =>
                        setResponseFields(responseFields.filter((_, i) => i !== index))
                      }
                    >
                      移除
                    </Button>
                  </div>
                </div>
              ))}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Button
              size="sm"
              variant="primary"
              isPending={saving}
              isDisabled={!dirty && !query.data.schemaStale}
              onClick={() => void save()}
            >
              保存文档
            </Button>
            {dirty ? <Badge tone="warning">有未保存修改</Badge> : null}
            {!dirty && query.data.schemaStale ? <Badge tone="warning">需重新保存</Badge> : null}
            {!dirty && query.data.updateTime ? (
              <span className="text-xs text-black/45">
                最近保存：{formatApiTime(query.data.updateTime)}
              </span>
            ) : null}
            <Button size="sm" variant="secondary" onClick={() => void loadOpenApi()}>
              查看 OpenAPI
            </Button>
            <Button size="sm" variant="secondary" onClick={() => void downloadOpenApi()}>
              下载 OpenAPI
            </Button>
            <Button size="sm" variant="secondary" onClick={downloadPostman}>
              下载 Postman
            </Button>
            <Link to={`/data-service/debug?apiId=${apiId}`}>
              <Button size="sm" variant="secondary">
                去调试
              </Button>
            </Link>
          </div>
          {exampleUrl ? (
            <div className="rounded border border-black/5 bg-black/[0.02] p-3">
              <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
                <span className="text-xs font-medium">调用示例</span>
                <div className="flex flex-wrap items-center gap-2">
                  <Segmented
                    value={snippetView}
                    options={SNIPPET_VIEWS}
                    onValueChange={(value) =>
                      setSnippetView(value as "curl" | "javascript" | "python")
                    }
                  />
                  <CopyButton
                    text={snippets[snippetView]}
                    label="复制示例"
                    successMessage="调用示例已复制"
                  />
                </div>
              </div>
              <div className="mb-2 break-all font-mono text-[11px] text-black/45">{exampleUrl}</div>
              <pre className="max-h-48 overflow-auto whitespace-pre-wrap break-all rounded bg-black/5 p-3 text-xs">
                {snippets[snippetView]}
              </pre>
            </div>
          ) : null}
          {openApiText ? (
            <div className="rounded border border-black/5 bg-black/[0.02] p-3">
              <div className="mb-2 flex items-center justify-between">
                <span className="text-xs font-medium">OpenAPI</span>
                <CopyButton text={openApiText} label="复制 JSON" successMessage="OpenAPI 已复制" />
              </div>
              <pre className="max-h-80 overflow-auto rounded bg-black/5 p-3 text-xs">
                {openApiText}
              </pre>
            </div>
          ) : null}
        </div>
      ) : null}
    </SectionCard>
  );
}
