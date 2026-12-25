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
  type DataServiceParameterDoc,
  type DataServiceResponseFieldDoc,
  type DataServiceSchemaType,
} from "@/service/data-service";

import { CopyButton } from "../components/copy-button";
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

export function DocumentationPanel({ apiId, scope }: { apiId: number; scope: string }) {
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

  const exampleUrl = useMemo(
    () => (query.data ? buildExampleUrl(query.data.runtimePath, parameters) : ""),
    [query.data, parameters],
  );
  const snippets = useMemo(
    () => buildCodeSnippets(exampleUrl, query.data?.authMode),
    [exampleUrl, query.data?.authMode],
  );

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
          <div>
            <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
              <span className="text-sm font-medium">请求参数</span>
            </div>
            <div className="flex flex-col gap-2">
              {parameters.map((parameter, index) => {
                const pagination = PAGINATION_NAMES.has(parameter.name);
                const update = (patch: Partial<DataServiceParameterDoc>) => {
                  const next = parameters.slice();
                  next[index] = { ...parameter, ...patch };
                  setParameters(next);
                };
                return (
                  <div key={parameter.name} className="rounded border border-black/5 p-2.5">
                    <div className="grid grid-cols-12 items-center gap-2">
                      <div className="col-span-3 flex min-w-0 items-center gap-2 text-xs">
                        <span className="truncate font-mono font-medium">{parameter.name}</span>
                        <Badge tone={parameter.required ? "warning" : "neutral"}>
                          {parameter.required ? "必填" : "可选"}
                        </Badge>
                      </div>
                      {pagination ? (
                        <>
                          <div className="col-span-3 text-xs text-black/50">
                            类型：{parameter.type}
                          </div>
                          <div className="col-span-3 text-xs text-black/50">位置：Query 参数</div>
                          <div className="col-span-3 text-xs text-black/50">
                            默认值：{parameter.defaultValue || "-"}
                          </div>
                        </>
                      ) : (
                        <>
                          <div className="col-span-3">
                            <Select
                              size="small"
                              items={PARAMETER_TYPES}
                              value={parameter.type}
                              onValueChange={(value) =>
                                update({
                                  type: String(value) as Exclude<DataServiceSchemaType, "OBJECT">,
                                })
                              }
                            >
                              <SelectTrigger variant="outlined">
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
                          </div>
                          <div className="col-span-3">
                            <Select
                              size="small"
                              items={PARAMETER_OPERATOR_LABELS}
                              value={parameter.operator || "EQ"}
                              onValueChange={(value) => update({ operator: String(value) })}
                            >
                              <SelectTrigger variant="outlined">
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
                          </div>
                          <div className="col-span-3">
                            <Select
                              size="small"
                              items={PARAMETER_LOCATION_LABELS}
                              value={parameter.location || "QUERY"}
                              onValueChange={(value) => update({ location: String(value) })}
                            >
                              <SelectTrigger variant="outlined">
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
                          </div>
                        </>
                      )}
                    </div>
                    <div className="mt-2 grid grid-cols-12 items-center gap-2">
                      {pagination ? (
                        <div className="col-span-2" />
                      ) : (
                        <label className="col-span-2 flex items-center gap-2 text-xs">
                          <Switch
                            size="small"
                            checked={Boolean(parameter.required)}
                            onCheckedChange={(checked) => update({ required: Boolean(checked) })}
                          />
                          必填
                        </label>
                      )}
                      {!pagination ? (
                        <div className="col-span-3">
                          <Input
                            size="small"
                            variant="outlined"
                            placeholder="默认值"
                            value={parameter.defaultValue ?? ""}
                            onChange={(event) => update({ defaultValue: event.target.value })}
                          />
                        </div>
                      ) : null}
                      <div className={pagination ? "col-span-5" : "col-span-3"}>
                        <Input
                          size="small"
                          variant="outlined"
                          placeholder="参数说明"
                          value={parameter.description ?? ""}
                          onChange={(event) => update({ description: event.target.value })}
                        />
                      </div>
                      <div className={pagination ? "col-span-5" : "col-span-4"}>
                        <Input
                          size="small"
                          variant="outlined"
                          placeholder="示例值"
                          value={parameter.example ?? ""}
                          onChange={(event) => update({ example: event.target.value })}
                        />
                      </div>
                    </div>
                  </div>
                );
              })}
              {parameters.length === 0 ? (
                <div className="text-xs text-black/45">SQL 中没有命名参数</div>
              ) : null}
            </div>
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
            <div className="flex flex-col gap-2">
              {responseFields.map((field, index) => (
                <div key={index} className="grid grid-cols-12 items-center gap-2">
                  <div className="col-span-2">
                    <Input
                      size="small"
                      variant="outlined"
                      placeholder="字段名"
                      value={field.name}
                      onChange={(event) => {
                        const next = responseFields.slice();
                        next[index] = { ...field, name: event.target.value };
                        setResponseFields(next);
                      }}
                    />
                  </div>
                  <div className="col-span-2">
                    <Select
                      size="small"
                      items={FIELD_TYPES}
                      value={field.type}
                      onValueChange={(value) => {
                        const next = responseFields.slice();
                        next[index] = {
                          ...field,
                          type: String(value) as DataServiceSchemaType,
                        };
                        setResponseFields(next);
                      }}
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
                      onChange={(event) => {
                        const next = responseFields.slice();
                        next[index] = { ...field, description: event.target.value };
                        setResponseFields(next);
                      }}
                    />
                  </div>
                  <div className="col-span-3">
                    <Input
                      size="small"
                      variant="outlined"
                      placeholder="示例值"
                      value={field.example ?? ""}
                      onChange={(event) => {
                        const next = responseFields.slice();
                        next[index] = { ...field, example: event.target.value };
                        setResponseFields(next);
                      }}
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
          <div className="flex flex-wrap gap-2">
            <Button size="sm" variant="primary" isPending={saving} onClick={() => void save()}>
              保存文档
            </Button>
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
            <pre className="max-h-80 overflow-auto rounded bg-black/5 p-3 text-xs">
              {openApiText}
            </pre>
          ) : null}
        </div>
      ) : null}
    </SectionCard>
  );
}
