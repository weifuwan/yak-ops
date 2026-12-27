import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  Input,
  Modal,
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
  Switch,
  toast,
} from "@yak-ops/yak-ui";
import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";

import { SqlCodeEditor } from "@/app/data-development/task-editor/sql/sql-code-editor";
import { useAuth } from "@/hooks/use-auth";
import { useUnsavedChanges } from "@/hooks/use-unsaved-changes";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  createDataService,
  getDataService,
  getDataServiceDocumentation,
  listDataServiceMaskPolicies,
  precheckDataServiceSql,
  publishDataService,
  setDataServiceEnabled,
  updateDataService,
  type DataServiceApiPayload,
  type DataServiceFilterConfig,
  type DataServiceMaskPolicy,
} from "@/service/data-service";
import { testSavedDataSourceConnection } from "@/service/datasource";

import { FieldMultiSelect } from "../components/field-multi-select";
import {
  FILTER_ENGINE_LABELS,
  FILTER_FUNCTION_DETAILS,
  FILTER_FUNCTION_HELP,
  VISIBILITY_LABELS,
  extractNamedParameters,
  extractSelectFields,
  isDynamicSql,
  maskPolicyLabel,
  validateFilterExpression,
} from "../shared";
import { useDataSources } from "../use-data-sources";
import { DataServiceWizard } from "./DataServiceWizard";

const PAGINATION_PARAMETER_NAMES = new Set(["pageNum", "pageSize", "returnTotalNum"]);
const EDITOR_MODES = [
  { value: "script", label: "脚本模式" },
  { value: "wizard", label: "向导模式" },
];

interface PrecheckState {
  valid: boolean;
  message: string;
  dynamic?: boolean;
  parameterNames?: string[];
  previewSql?: string | null;
  existenceChecked?: boolean;
  existenceMessage?: string | null;
  technicalDetail?: string | null;
  connectionOk?: boolean;
  connectionMessage?: string;
}

interface FilterRequestDraft {
  target: string;
  engine: "FUNCTION" | "SPEL";
  expression: string;
}

interface FilterMaskDraft {
  field: string;
  policyId: string;
  type: string;
  pattern: string;
  replacement: string;
}

interface FilterDraftState {
  request: FilterRequestDraft[];
  excludeFields: string[];
  masks: FilterMaskDraft[];
}

function emptyFilterDraft(): FilterDraftState {
  return { request: [], excludeFields: [], masks: [] };
}

interface EditorSnapshotValues {
  name: string;
  path: string;
  dataSourceId: string;
  sql: string;
  maxRows: string;
  timeoutSeconds: string;
  paginationEnabled: boolean;
  description: string;
  directory: string;
  tagsInput: string;
  owner: string;
  visibility: "PROJECT" | "PRIVATE";
  filterDraft: FilterDraftState;
}

function editorSnapshot(values: EditorSnapshotValues): string {
  return JSON.stringify(values);
}

export function DataServiceEditorPage() {
  const params = useParams<{ id?: string }>();
  const editId = params.id ? Number(params.id) : undefined;
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const { datasources } = useDataSources(scope);

  const [name, setName] = useState("");
  const [path, setPath] = useState("");
  const [dataSourceId, setDataSourceId] = useState("");
  const [sql, setSql] = useState("");
  const [maxRows, setMaxRows] = useState("1000");
  const [timeoutSeconds, setTimeoutSeconds] = useState("30");
  const [paginationEnabled, setPaginationEnabled] = useState(false);
  const [description, setDescription] = useState("");
  const [directory, setDirectory] = useState("");
  const [tagsInput, setTagsInput] = useState("");
  const [owner, setOwner] = useState("");
  const [visibility, setVisibility] = useState<"PROJECT" | "PRIVATE">("PROJECT");
  const [filterDraft, setFilterDraft] = useState<FilterDraftState>(() => emptyFilterDraft());
  const [saving, setSaving] = useState<"draft" | "publish">();
  const [offlining, setOfflining] = useState(false);
  const [submitAttempted, setSubmitAttempted] = useState(false);
  const [mode, setMode] = useState<"script" | "wizard">("script");
  const [prechecking, setPrechecking] = useState(false);
  const [precheck, setPrecheck] = useState<PrecheckState>();
  const [leaveConfirmOpen, setLeaveConfirmOpen] = useState(false);
  const skipLeaveGuard = useRef(false);
  const [baselineSnapshot, setBaselineSnapshot] = useState<string>(() =>
    editorSnapshot({
      name: "",
      path: "",
      dataSourceId: "",
      sql: "",
      maxRows: "1000",
      timeoutSeconds: "30",
      paginationEnabled: false,
      description: "",
      directory: "",
      tagsInput: "",
      owner: "",
      visibility: "PROJECT",
      filterDraft: emptyFilterDraft(),
    }),
  );

  const currentSnapshot = editorSnapshot({
    name,
    path,
    dataSourceId,
    sql,
    maxRows,
    timeoutSeconds,
    paginationEnabled,
    description,
    directory,
    tagsInput,
    owner,
    visibility,
    filterDraft,
  });
  const dirty = currentSnapshot !== baselineSnapshot;
  useUnsavedChanges(() => dirty && !skipLeaveGuard.current, "当前有未保存的修改，离开后将丢失。");

  useEffect(() => {
    setPrecheck(undefined);
  }, [sql, dataSourceId]);

  const detailQuery = useQuery({
    queryKey: ["data-service", scope, "api", editId],
    queryFn: ({ signal }) => getDataService(editId as number, signal),
    enabled: Boolean(scope && editId),
  });
  const documentationQuery = useQuery({
    queryKey: ["data-service", scope, "documentation", editId],
    queryFn: ({ signal }) => getDataServiceDocumentation(editId as number, signal),
    enabled: Boolean(scope && editId && detailQuery.data && !detailQuery.data.enabled),
  });
  const maskPoliciesQuery = useQuery({
    queryKey: ["data-service", scope, "mask-policies"],
    queryFn: ({ signal }) => listDataServiceMaskPolicies(signal),
    enabled: Boolean(scope),
  });

  useEffect(() => {
    const api = detailQuery.data;
    if (!api) return;
    setName(api.name);
    setPath(api.path);
    setDataSourceId(String(api.dataSourceId));
    setSql(api.sql);
    setMaxRows(String(api.maxRows));
    setTimeoutSeconds(String(api.timeoutSeconds));
    setPaginationEnabled(api.paginationEnabled);
    setDescription(api.description ?? "");
    setDirectory(api.directory ?? "");
    setTagsInput((api.tags ?? []).join(", "));
    setOwner(api.owner ?? "");
    setVisibility(api.visibility === "PRIVATE" ? "PRIVATE" : "PROJECT");
    const filters = api.filterConfig;
    const loadedFilterDraft: FilterDraftState = {
      request: (filters?.request ?? []).map((rule) => ({
        target: rule.target ?? "",
        engine: rule.engine === "SPEL" ? "SPEL" : "FUNCTION",
        expression: rule.expression ?? "",
      })),
      excludeFields: [...(filters?.response?.excludeFields ?? [])],
      masks: (filters?.response?.masks ?? []).map((mask) => ({
        field: mask.field ?? "",
        policyId: mask.policyId ? String(mask.policyId) : "",
        type: mask.type ?? "",
        pattern: mask.pattern ?? "",
        replacement: mask.replacement ?? "",
      })),
    };
    setFilterDraft(loadedFilterDraft);
    setBaselineSnapshot(
      editorSnapshot({
        name: api.name,
        path: api.path,
        dataSourceId: String(api.dataSourceId),
        sql: api.sql,
        maxRows: String(api.maxRows),
        timeoutSeconds: String(api.timeoutSeconds),
        paginationEnabled: api.paginationEnabled,
        description: api.description ?? "",
        directory: api.directory ?? "",
        tagsInput: (api.tags ?? []).join(", "),
        owner: api.owner ?? "",
        visibility: api.visibility === "PRIVATE" ? "PRIVATE" : "PROJECT",
        filterDraft: loadedFilterDraft,
      }),
    );
  }, [detailQuery.data]);

  useEffect(() => {
    const policies = maskPoliciesQuery.data;
    if (!policies || policies.length === 0) return;
    setFilterDraft((current) => {
      let changed = false;
      const masks = current.masks.map((mask) => {
        if (mask.policyId) return mask;
        const matched = policies.find((policy) => {
          if (policy.maskType !== mask.type) return false;
          if (mask.type !== "CUSTOM") return true;
          return (
            (policy.pattern ?? "") === mask.pattern &&
            (policy.replacement || "****") === (mask.replacement || "****")
          );
        });
        if (!matched) return mask;
        changed = true;
        return { ...mask, policyId: String(matched.id) };
      });
      return changed ? { ...current, masks } : current;
    });
  }, [detailQuery.data, maskPoliciesQuery.data]);

  const parsedTags = useMemo(() => {
    const seen = new Set<string>();
    const result: string[] = [];
    for (const raw of tagsInput.split(/[,，]/)) {
      const tag = raw.trim();
      if (!tag || seen.has(tag)) continue;
      seen.add(tag);
      result.push(tag);
    }
    return result;
  }, [tagsInput]);

  const datasourceItems = useMemo(
    () => Object.fromEntries(datasources.map((item) => [String(item.id), item.name])),
    [datasources],
  );
  const parsedParameters = useMemo(() => extractNamedParameters(sql), [sql]);
  const dynamicSql = useMemo(() => isDynamicSql(sql), [sql]);
  const paginationConflicts = useMemo(
    () => parsedParameters.filter((parameter) => PAGINATION_PARAMETER_NAMES.has(parameter)),
    [parsedParameters],
  );
  const currentDataSource = datasources.find((item) => String(item.id) === dataSourceId);
  const filterTargetItems = useMemo(() => {
    const items: Record<string, string> = {};
    for (const parameter of parsedParameters) {
      items[parameter] = parameter;
    }
    for (const rule of filterDraft.request) {
      const target = rule.target.trim();
      if (target && !items[target]) {
        items[target] = `${target}（不在 SQL 参数中）`;
      }
    }
    return items;
  }, [filterDraft.request, parsedParameters]);
  const maskPolicyList = useMemo(() => maskPoliciesQuery.data ?? [], [maskPoliciesQuery.data]);
  const responseFieldOptions = useMemo(() => {
    const fields = new Set<string>();
    for (const field of documentationQuery.data?.responseFields ?? []) {
      const name = field.name?.trim();
      if (name) fields.add(name);
    }
    for (const field of extractSelectFields(sql)) {
      fields.add(field);
    }
    for (const field of filterDraft.excludeFields) {
      fields.add(field);
    }
    for (const mask of filterDraft.masks) {
      const field = mask.field.trim();
      if (field) fields.add(field);
    }
    return Array.from(fields);
  }, [documentationQuery.data?.responseFields, filterDraft.excludeFields, filterDraft.masks, sql]);

  const errors = useMemo(() => {
    const result: Record<string, string> = {};
    if (!name.trim()) result.name = "请输入名称";
    const value = path.trim();
    if (!value) result.path = "请输入路径";
    else if (!value.startsWith("/")) result.path = "路径需以 / 开头";
    else if (!/^\/[A-Za-z0-9._~/-]*$/.test(value)) {
      result.path = "路径仅支持字母、数字、-、_、. 和 /";
    }
    const dataSource = Number(dataSourceId);
    if (!Number.isSafeInteger(dataSource) || dataSource <= 0) result.dataSourceId = "请选择数据源";
    if (!sql.trim()) result.sql = "请输入 SQL";
    const rows = Number(maxRows);
    if (!Number.isInteger(rows) || rows < 1 || rows > 10000) {
      result.maxRows = "最大返回行数需在 1~10000 之间";
    }
    const timeout = Number(timeoutSeconds);
    if (!Number.isInteger(timeout) || timeout < 1 || timeout > 3600) {
      result.timeoutSeconds = "超时时间需在 1~3600 秒之间";
    }
    if (directory.trim().length > 128) result.directory = "目录不能超过 128 个字符";
    if (parsedTags.length > 5) result.tags = "标签数量不能超过 5 个";
    else if (parsedTags.some((tag) => tag.length > 20)) {
      result.tags = "单个标签不能超过 20 个字符";
    }
    if (owner.trim().length > 64) result.owner = "负责人不能超过 64 个字符";
    const filterError = validateFilterDraft(filterDraft, parsedParameters, maskPolicyList);
    if (filterError) result.filters = filterError;
    return result;
  }, [
    directory,
    filterDraft,
    maskPolicyList,
    name,
    owner,
    parsedParameters,
    parsedTags,
    path,
    dataSourceId,
    sql,
    maxRows,
    timeoutSeconds,
  ]);

  const fieldError = (field: string) => (submitAttempted ? errors[field] : undefined);

  const runPrecheck = async () => {
    const dataSource = Number(dataSourceId);
    if (!Number.isSafeInteger(dataSource) || dataSource <= 0) {
      toast.error("请先选择数据源");
      return;
    }
    if (!sql.trim()) {
      toast.error("请输入 SQL");
      return;
    }
    setPrechecking(true);
    try {
      const result = await precheckDataServiceSql({ dataSourceId: dataSource, sql: sql.trim() });
      let connectionOk: boolean | undefined;
      let connectionMessage: string | undefined;
      try {
        connectionOk = await testSavedDataSourceConnection(dataSourceId);
        connectionMessage = connectionOk ? "连接正常" : "连接测试未通过";
      } catch (error) {
        connectionOk = false;
        connectionMessage = `连接失败：${(error as Error)?.message || "请检查数据源配置"}`;
      }
      setPrecheck({ ...result, connectionOk, connectionMessage });
    } catch (error) {
      setPrecheck({
        valid: false,
        message: (error as Error)?.message || "SQL 预检失败",
      });
    } finally {
      setPrechecking(false);
    }
  };

  const save = async (publish: boolean) => {
    setSubmitAttempted(true);
    if (Object.keys(errors).length > 0) {
      toast.error("请修正表单中的错误");
      requestAnimationFrame(() => {
        const element = document.querySelector("[data-field-error]");
        if (element instanceof HTMLElement) {
          element.scrollIntoView({ behavior: "smooth", block: "center" });
        }
      });
      return;
    }
    const payload: DataServiceApiPayload = {
      name: name.trim(),
      path: path.trim(),
      dataSourceId: Number(dataSourceId),
      sql: sql.trim(),
      maxRows: Number(maxRows),
      timeoutSeconds: Number(timeoutSeconds),
      paginationEnabled,
      enabled: !editId && publish,
      description: description.trim() || null,
      filterConfig: buildFilterPayload(filterDraft),
      directory: directory.trim() || null,
      tags: parsedTags,
      owner: owner.trim() || null,
      visibility,
    };
    setSaving(publish ? "publish" : "draft");
    try {
      const saved = editId
        ? await updateDataService(editId, payload)
        : await createDataService(payload);
      if (editId && publish) {
        await publishDataService(saved.id);
      }
      toast.success(
        publish
          ? editId
            ? "草稿已更新并发布"
            : "API 已创建并发布"
          : editId
            ? "草稿已保存"
            : "API 已保存为草稿",
      );
      await queryClient.invalidateQueries({ queryKey: ["data-service", scope] });
      skipLeaveGuard.current = true;
      navigate(`/data-service/${saved.id}`);
    } finally {
      setSaving(undefined);
    }
  };

  const updateRequestRule = (index: number, patch: Partial<FilterRequestDraft>) => {
    setFilterDraft((current) => ({
      ...current,
      request: current.request.map((rule, itemIndex) =>
        itemIndex === index ? { ...rule, ...patch } : rule,
      ),
    }));
  };

  const updateMaskRule = (index: number, patch: Partial<FilterMaskDraft>) => {
    setFilterDraft((current) => ({
      ...current,
      masks: current.masks.map((mask, itemIndex) =>
        itemIndex === index ? { ...mask, ...patch } : mask,
      ),
    }));
  };

  const offlineAndEdit = async () => {
    if (!editId) return;
    setOfflining(true);
    try {
      await setDataServiceEnabled(editId, false);
      toast.success("API 已下线，可以开始编辑");
      await Promise.all([
        detailQuery.refetch(),
        queryClient.invalidateQueries({ queryKey: ["data-service", scope] }),
      ]);
    } finally {
      setOfflining(false);
    }
  };

  if (editId && detailQuery.isPending) {
    return <div className="p-6 text-sm text-black/50">加载中...</div>;
  }

  if (editId && detailQuery.data?.enabled) {
    return (
      <div className="flex min-h-full flex-col bg-white">
        <PageHeader title="编辑 API" bordered className="px-6 max-md:px-4" />
        <div className="flex max-w-3xl flex-col gap-4 p-6 max-md:p-4">
          <div className="text-sm">API 运行中，请先下线后编辑。</div>
          <div className="flex flex-wrap gap-2">
            <Button
              size="sm"
              variant="primary"
              isPending={offlining}
              onClick={() => void offlineAndEdit()}
            >
              下线并编辑
            </Button>
            <Button
              size="sm"
              variant="secondary"
              onClick={() => navigate(`/data-service/${editId}`)}
            >
              返回详情
            </Button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader title={editId ? "编辑 API" : "新建 API"} bordered className="px-6 max-md:px-4" />
      <div className="flex max-w-5xl flex-col gap-4 p-6 max-md:p-4">
        <SectionCard title="基本信息">
          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            <label className="flex flex-col gap-1.5 text-sm">
              <span>名称</span>
              <Input
                size="small"
                variant="outlined"
                value={name}
                onChange={(event) => setName(event.target.value)}
              />
              <FieldError message={fieldError("name")} />
            </label>
            <label className="flex flex-col gap-1.5 text-sm">
              <span>路径</span>
              <Input
                size="small"
                variant="outlined"
                placeholder="/order/query"
                value={path}
                onChange={(event) => setPath(event.target.value)}
              />
              <FieldError message={fieldError("path")} />
            </label>
            <label className="flex flex-col gap-1.5 text-sm">
              <span>目录</span>
              <Input
                size="small"
                variant="outlined"
                placeholder="/交易域/订单"
                value={directory}
                onChange={(event) => setDirectory(event.target.value)}
              />
              <FieldError message={fieldError("directory")} />
            </label>
            <label className="flex flex-col gap-1.5 text-sm">
              <span>负责人</span>
              <Input
                size="small"
                variant="outlined"
                placeholder="负责人"
                value={owner}
                onChange={(event) => setOwner(event.target.value)}
              />
              <FieldError message={fieldError("owner")} />
            </label>
            <label className="flex flex-col gap-1.5 text-sm">
              <span>可见范围</span>
              <Select
                size="small"
                items={VISIBILITY_LABELS}
                value={visibility}
                onValueChange={(value) =>
                  setVisibility(String(value) === "PRIVATE" ? "PRIVATE" : "PROJECT")
                }
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {Object.entries(VISIBILITY_LABELS).map(([value, label]) => (
                    <SelectItem key={value} value={value}>
                      <SelectItemText>{label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </label>
            <label className="flex flex-col gap-1.5 text-sm">
              <span>标签</span>
              <Input
                size="small"
                variant="outlined"
                placeholder="逗号分隔，最多 5 个"
                value={tagsInput}
                onChange={(event) => setTagsInput(event.target.value)}
              />
              <FieldError message={fieldError("tags")} />
            </label>
            <label className="flex flex-col gap-1.5 text-sm md:col-span-2">
              <span>说明</span>
              <Input
                size="small"
                variant="outlined"
                value={description}
                onChange={(event) => setDescription(event.target.value)}
              />
            </label>
          </div>
        </SectionCard>

        <SectionCard title="数据源与 SQL">
          <div className="flex flex-col gap-4">
            <label className="flex flex-col gap-1.5 text-sm md:w-1/2">
              <span>数据源</span>
              <Select
                size="small"
                items={datasourceItems}
                value={dataSourceId}
                onValueChange={(value) => setDataSourceId(String(value ?? ""))}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue placeholder="选择数据源" />
                </SelectTrigger>
                <SelectContent>
                  {datasources.map((item) => (
                    <SelectItem key={item.id} value={String(item.id)}>
                      <SelectItemText>{item.name}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              <FieldError message={fieldError("dataSourceId")} />
            </label>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2 text-sm">
                <span>编辑模式</span>
                <Segmented
                  value={mode}
                  options={EDITOR_MODES}
                  onValueChange={(value) => setMode(value as "script" | "wizard")}
                />
              </div>
              {mode === "script" ? (
                <Button
                  size="sm"
                  variant="secondary"
                  isPending={prechecking}
                  onClick={() => void runPrecheck()}
                >
                  校验 SQL 与数据源
                </Button>
              ) : null}
            </div>

            {mode === "wizard" ? (
              <div className="flex flex-col gap-3">
                <DataServiceWizard
                  dataSourceId={dataSourceId}
                  dbType={currentDataSource?.dbType}
                  scope={scope}
                  onApply={(generated) => {
                    setSql(generated);
                    setMode("script");
                  }}
                />
              </div>
            ) : (
              <>
                <div className="flex flex-col gap-1.5 text-sm">
                  <span className="flex items-center gap-2">
                    SQL
                    {dynamicSql ? <Badge tone="warning">高级 SQL 动态标签</Badge> : null}
                  </span>
                  <div className="h-72 overflow-hidden rounded border border-[var(--yak-components-control-border)]">
                    <SqlCodeEditor value={sql} readOnly={false} onChange={setSql} />
                  </div>
                  {parsedParameters.length > 0 ? (
                    <div className="text-xs text-black/45">
                      命名参数：{parsedParameters.join(", ")}
                    </div>
                  ) : null}
                  {paginationEnabled && paginationConflicts.length > 0 ? (
                    <Alert>
                      <span>
                        开启分页时，SQL 参数不能使用系统分页参数名：
                        {paginationConflicts.join(", ")}
                      </span>
                    </Alert>
                  ) : null}
                  <FieldError message={fieldError("sql")} />
                </div>

                {precheck ? (
                  <Alert>
                    <div className="flex flex-col gap-1 text-xs">
                      <span className={precheck.valid ? "text-green-700" : "text-red-700"}>
                        {precheck.valid ? "预检通过" : "预检失败"}：{precheck.message}
                      </span>
                      {precheck.existenceMessage &&
                      (precheck.valid || precheck.existenceMessage !== precheck.message) ? (
                        <span
                          className={
                            precheck.valid && precheck.existenceChecked
                              ? "text-green-700"
                              : precheck.valid
                                ? "text-amber-700"
                                : "text-red-700"
                          }
                        >
                          表/列校验：{precheck.existenceMessage}
                        </span>
                      ) : null}
                      {precheck.connectionMessage ? (
                        <span>
                          数据源连接：
                          <span
                            className={precheck.connectionOk ? "text-green-700" : "text-red-700"}
                          >
                            {precheck.connectionMessage}
                          </span>
                        </span>
                      ) : null}
                      {precheck.previewSql && precheck.dynamic ? (
                        <pre className="max-h-40 overflow-auto whitespace-pre-wrap rounded bg-black/[0.04] p-2 font-mono text-[11px]">
                          {precheck.previewSql}
                        </pre>
                      ) : null}
                      {precheck.technicalDetail ? (
                        <details className="mt-1">
                          <summary className="cursor-pointer select-none text-[11px] text-black/45 hover:text-black/70">
                            技术详情
                          </summary>
                          <pre className="mt-1 max-h-48 overflow-auto whitespace-pre-wrap break-all rounded bg-black/[0.04] p-2 font-mono text-[11px] text-black/60">
                            {precheck.technicalDetail}
                          </pre>
                        </details>
                      ) : null}
                    </div>
                  </Alert>
                ) : null}
              </>
            )}
          </div>
        </SectionCard>

        <SectionCard title="过滤器">
          <div className="flex flex-col gap-4">
            <div className="flex flex-col gap-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-sm font-medium">前置请求参数转换</span>
                  <details className="relative text-[11px] text-black/45">
                    <summary className="cursor-pointer select-none hover:text-black/70">
                      内置函数
                    </summary>
                    <div className="mt-1 max-h-56 max-w-2xl overflow-auto rounded border border-black/10 bg-white p-2 shadow-sm">
                      <div className="grid grid-cols-1 gap-x-4 gap-y-1 md:grid-cols-2">
                        {FILTER_FUNCTION_DETAILS.map((item) => (
                          <div key={item.name} className="flex gap-2">
                            <code className="shrink-0 font-mono text-black/70">{item.usage}</code>
                            <span>{item.description}</span>
                          </div>
                        ))}
                      </div>
                    </div>
                  </details>
                </div>
                <Button
                  size="sm"
                  variant="secondary"
                  isDisabled={parsedParameters.length === 0 || filterDraft.request.length >= 20}
                  title={parsedParameters.length === 0 ? "请先在 SQL 中添加 :参数名" : undefined}
                  onClick={() =>
                    setFilterDraft((current) => ({
                      ...current,
                      request: [
                        ...current.request,
                        {
                          target: parsedParameters[0] ?? "",
                          engine: "FUNCTION",
                          expression: "",
                        },
                      ],
                    }))
                  }
                >
                  添加转换
                </Button>
              </div>
              {filterDraft.request.length > 0 ? (
                <div className="flex flex-col gap-1">
                  <div className="hidden gap-2 px-2 text-[11px] text-black/40 md:grid md:grid-cols-[150px_130px_minmax(0,1fr)_auto]">
                    <span>目标参数</span>
                    <span>引擎</span>
                    <span>表达式（新值）</span>
                    <span className="w-14" />
                  </div>
                  <div className="flex flex-col gap-2">
                    {filterDraft.request.map((rule, index) => (
                      <div
                        key={index}
                        className="grid grid-cols-1 gap-2 rounded border border-black/5 p-2 md:grid-cols-[150px_130px_minmax(0,1fr)_auto]"
                      >
                        <Select
                          size="small"
                          items={filterTargetItems}
                          value={rule.target}
                          onValueChange={(value) =>
                            updateRequestRule(index, { target: String(value ?? "") })
                          }
                        >
                          <SelectTrigger variant="outlined">
                            <SelectValue placeholder="目标参数" />
                          </SelectTrigger>
                          <SelectContent>
                            {Object.entries(filterTargetItems).map(([value, label]) => (
                              <SelectItem key={value} value={value}>
                                <SelectItemText>{label}</SelectItemText>
                                <SelectItemIndicator />
                              </SelectItem>
                            ))}
                          </SelectContent>
                        </Select>
                        <Select
                          size="small"
                          items={FILTER_ENGINE_LABELS}
                          value={rule.engine}
                          onValueChange={(value) =>
                            updateRequestRule(index, {
                              engine: String(value) === "SPEL" ? "SPEL" : "FUNCTION",
                            })
                          }
                        >
                          <SelectTrigger variant="outlined">
                            <SelectValue />
                          </SelectTrigger>
                          <SelectContent>
                            {Object.entries(FILTER_ENGINE_LABELS).map(([value, label]) => (
                              <SelectItem key={value} value={value}>
                                <SelectItemText>{label}</SelectItemText>
                                <SelectItemIndicator />
                              </SelectItem>
                            ))}
                          </SelectContent>
                        </Select>
                        <Input
                          size="small"
                          variant="outlined"
                          title={
                            rule.engine === "SPEL"
                              ? "支持属性访问、比较与三元表达式，禁止方法调用与类型引用"
                              : FILTER_FUNCTION_HELP
                          }
                          placeholder={
                            rule.engine === "SPEL"
                              ? `${rule.target || "status"} == 'paid' ? 'PAID' : ${rule.target || "status"}`
                              : `upper(${rule.target || "name"})`
                          }
                          value={rule.expression}
                          onChange={(event) =>
                            updateRequestRule(index, { expression: event.target.value })
                          }
                        />
                        <Button
                          size="sm"
                          variant="secondary"
                          onClick={() =>
                            setFilterDraft((current) => ({
                              ...current,
                              request: current.request.filter((_item, i) => i !== index),
                            }))
                          }
                        >
                          删除
                        </Button>
                      </div>
                    ))}
                  </div>
                </div>
              ) : null}
            </div>

            <div className="flex flex-col gap-2 border-t border-black/5 pt-4">
              <div className="text-sm font-medium">后置响应字段裁剪与脱敏</div>
              <div className="flex flex-col gap-1.5 text-sm md:w-1/2">
                <span>排除字段</span>
                <FieldMultiSelect
                  ariaLabel="排除字段"
                  value={filterDraft.excludeFields}
                  options={responseFieldOptions}
                  placeholder="选择排除字段"
                  onChange={(values) =>
                    setFilterDraft((current) => ({
                      ...current,
                      excludeFields: values,
                    }))
                  }
                />
              </div>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-sm">响应字段脱敏</span>
                <Button
                  size="sm"
                  variant="secondary"
                  isDisabled={
                    !maskPolicyList.some((policy) => policy.enabled) ||
                    filterDraft.masks.length >= 100
                  }
                  onClick={() =>
                    setFilterDraft((current) => ({
                      ...current,
                      masks: [
                        ...current.masks,
                        {
                          field: "",
                          policyId: "",
                          type: "",
                          pattern: "",
                          replacement: "",
                        },
                      ],
                    }))
                  }
                >
                  添加脱敏
                </Button>
              </div>
              {filterDraft.masks.length > 0 ? (
                <div className="flex flex-col gap-2">
                  {filterDraft.masks.map((mask, index) => {
                    const fieldItems: Record<string, string> = {};
                    for (const field of responseFieldOptions) {
                      const usedByOther = filterDraft.masks.some(
                        (other, otherIndex) => otherIndex !== index && other.field === field,
                      );
                      if (!usedByOther || field === mask.field) {
                        fieldItems[field] = field;
                      }
                    }
                    if (mask.field && !fieldItems[mask.field]) {
                      fieldItems[mask.field] = mask.field;
                    }
                    const policyItems: Record<string, string> = {};
                    for (const policy of maskPolicyList) {
                      const policyValue = String(policy.id);
                      if (!policy.enabled && policyValue !== mask.policyId) continue;
                      policyItems[policyValue] =
                        maskPolicyLabel(policy) + (policy.enabled ? "" : "（已禁用）");
                    }
                    if (mask.policyId && !policyItems[mask.policyId]) {
                      policyItems[mask.policyId] = `策略 #${mask.policyId}（不可用）`;
                    }
                    return (
                      <div
                        key={index}
                        className="grid grid-cols-1 gap-2 rounded border border-black/5 p-2 md:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto]"
                      >
                        {responseFieldOptions.length > 0 ? (
                          <Select
                            size="small"
                            items={fieldItems}
                            value={mask.field}
                            onValueChange={(value) =>
                              updateMaskRule(index, { field: String(value ?? "") })
                            }
                          >
                            <SelectTrigger variant="outlined">
                              <SelectValue placeholder="选择脱敏字段" />
                            </SelectTrigger>
                            <SelectContent>
                              {Object.entries(fieldItems).map(([value, label]) => (
                                <SelectItem key={value} value={value}>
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
                            placeholder="输入脱敏字段名"
                            value={mask.field}
                            onChange={(event) =>
                              updateMaskRule(index, { field: event.target.value })
                            }
                          />
                        )}
                        <Select
                          size="small"
                          items={policyItems}
                          value={mask.policyId}
                          onValueChange={(value) =>
                            updateMaskRule(index, { policyId: String(value ?? "") })
                          }
                        >
                          <SelectTrigger variant="outlined">
                            <SelectValue placeholder="选择脱敏策略" />
                          </SelectTrigger>
                          <SelectContent>
                            {Object.entries(policyItems).map(([value, label]) => (
                              <SelectItem key={value} value={value}>
                                <SelectItemText>{label}</SelectItemText>
                                <SelectItemIndicator />
                              </SelectItem>
                            ))}
                          </SelectContent>
                        </Select>
                        <Button
                          size="sm"
                          variant="secondary"
                          onClick={() =>
                            setFilterDraft((current) => ({
                              ...current,
                              masks: current.masks.filter((_item, i) => i !== index),
                            }))
                          }
                        >
                          删除
                        </Button>
                      </div>
                    );
                  })}
                </div>
              ) : null}
            </div>
            <FieldError message={fieldError("filters")} />
          </div>
        </SectionCard>

        <SectionCard title="返回与分页设置">
          <div className="flex flex-col gap-4">
            <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
              <label className="flex flex-col gap-1.5 text-sm">
                <span>最大返回行数</span>
                <Input
                  size="small"
                  variant="outlined"
                  type="number"
                  min={1}
                  max={10000}
                  value={maxRows}
                  onChange={(event) => setMaxRows(event.target.value)}
                />
                <FieldError message={fieldError("maxRows")} />
              </label>
              <label className="flex flex-col gap-1.5 text-sm">
                <span>超时时间（秒）</span>
                <Input
                  size="small"
                  variant="outlined"
                  type="number"
                  min={1}
                  max={3600}
                  value={timeoutSeconds}
                  onChange={(event) => setTimeoutSeconds(event.target.value)}
                />
                <FieldError message={fieldError("timeoutSeconds")} />
              </label>
            </div>
            <div className="flex items-center gap-3 text-sm">
              <Switch
                size="small"
                checked={paginationEnabled}
                onCheckedChange={(checked) => setPaginationEnabled(Boolean(checked))}
              />
              <span>启用分页参数</span>
            </div>
          </div>
        </SectionCard>

        <div className="flex flex-wrap items-center gap-2">
          {dirty ? <Badge tone="warning">有未保存修改</Badge> : null}
          <Button
            size="sm"
            variant="primary"
            isPending={saving === "publish"}
            isDisabled={Boolean(saving && saving !== "publish")}
            onClick={() => void save(true)}
          >
            {editId ? "保存并发布新版本" : "保存并发布 V1"}
          </Button>
          <Button
            size="sm"
            variant="secondary"
            isPending={saving === "draft"}
            isDisabled={Boolean(saving && saving !== "draft")}
            onClick={() => void save(false)}
          >
            {editId ? "保存草稿" : "保存为草稿"}
          </Button>
          <Button
            size="sm"
            variant="secondary"
            onClick={() => {
              if (dirty) setLeaveConfirmOpen(true);
              else navigate(-1);
            }}
          >
            取消
          </Button>
        </div>
      </div>
      <Modal
        open={leaveConfirmOpen}
        onClose={() => setLeaveConfirmOpen(false)}
        title="放弃未保存修改"
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setLeaveConfirmOpen(false)}>
              继续编辑
            </Button>
            <Button
              size="sm"
              variant="danger"
              onClick={() => {
                setLeaveConfirmOpen(false);
                skipLeaveGuard.current = true;
                navigate(-1);
              }}
            >
              放弃并离开
            </Button>
          </div>
        }
      >
        <p className="text-sm">当前有未保存的修改，离开后将丢失。</p>
      </Modal>
    </div>
  );
}

function validateFilterDraft(
  draft: FilterDraftState,
  parameterNames: string[],
  maskPolicies: DataServiceMaskPolicy[],
): string | undefined {
  if (draft.request.length > 20) {
    return "请求转换数量不能超过 20 个";
  }
  for (let index = 0; index < draft.request.length; index += 1) {
    const rule = draft.request[index];
    const target = rule.target.trim();
    if (!target) {
      return `第 ${index + 1} 条请求转换未选择目标参数`;
    }
    if (!parameterNames.includes(target)) {
      return `请求转换目标参数不在 SQL 参数中：${target}`;
    }
    if (!rule.expression.trim()) {
      return `第 ${index + 1} 条请求转换的表达式不能为空`;
    }
    if (rule.expression.trim().length > 500) {
      return `第 ${index + 1} 条请求转换表达式不能超过 500 个字符`;
    }
    const expressionError = validateFilterExpression(rule.engine, rule.expression);
    if (expressionError) {
      return `第 ${index + 1} 条请求转换表达式无效：${expressionError}`;
    }
  }
  const excludeFields = draft.excludeFields;
  if (excludeFields.length > 100) {
    return "排除字段数量不能超过 100 个";
  }
  if (excludeFields.some((field) => field.length > 128)) {
    return "字段名不能超过 128 个字符";
  }
  if (draft.masks.length > 100) {
    return "脱敏规则数量不能超过 100 个";
  }
  const seenFields = new Set<string>();
  for (let index = 0; index < draft.masks.length; index += 1) {
    const mask = draft.masks[index];
    const field = mask.field.trim();
    if (!field) {
      return `第 ${index + 1} 条脱敏规则的字段不能为空`;
    }
    if (field.length > 128) {
      return `脱敏字段不能超过 128 个字符：${field}`;
    }
    if (seenFields.has(field)) {
      return `脱敏字段重复：${field}`;
    }
    seenFields.add(field);
    if (!mask.policyId) {
      return `第 ${index + 1} 条脱敏规则未选择脱敏策略`;
    }
    const policy = maskPolicies.find((item) => String(item.id) === mask.policyId);
    if (!policy) {
      return `第 ${index + 1} 条脱敏规则引用的策略不存在`;
    }
    if (!policy.enabled) {
      return `第 ${index + 1} 条脱敏规则引用的策略已禁用：${policy.name}`;
    }
  }
  return undefined;
}

function buildFilterPayload(draft: FilterDraftState): DataServiceFilterConfig {
  return {
    request: draft.request.map((rule) => ({
      target: rule.target.trim(),
      engine: rule.engine,
      expression: rule.expression.trim(),
    })),
    response: {
      includeFields: [],
      excludeFields: draft.excludeFields,
      masks: draft.masks.map((mask) => ({
        field: mask.field.trim(),
        policyId: mask.policyId ? Number(mask.policyId) : null,
        type: null,
        pattern: null,
        replacement: null,
      })),
    },
  };
}

function FieldError({ message }: { message?: string }) {
  return message ? (
    <span data-field-error="true" className="text-xs text-red-600">
      {message}
    </span>
  ) : null;
}
