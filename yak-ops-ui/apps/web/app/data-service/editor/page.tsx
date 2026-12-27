import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  Empty,
  Input,
  Modal,
  Segmented,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Spinner,
  Switch,
  toast,
  type TreeSelectOption,
} from "@yak-ops/yak-ui";
import { CheckCircle2, FileText, Play, Save, Send, X } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { SqlCodeEditor } from "@/app/components/sql-code-editor";
import {
  createDataService,
  getDataService,
  getDataServiceDocumentation,
  listDataServiceMaskPolicies,
  precheckDataServiceSql,
  publishDataService,
  setDataServiceEnabled,
  updateDataService,
  type DataServiceApi,
  type DataServiceApiPayload,
} from "@/service/data-service";
import { testSavedDataSourceConnection } from "@/service/datasource";
import {
  PropertyFields,
  parseTags,
  propertyErrors,
  type ApiDraft,
  type ApiProperties,
  type EditorMode,
} from "../development/api-properties";
import { extractNamedParameters, extractSelectFields, isDynamicSql } from "../shared";
import { useDataSources } from "../use-data-sources";
import { DataServiceWizard } from "./DataServiceWizard";
import { FilterPanel } from "./filter-panel";
import { buildFilterPayload, loadFilters, validateFilterDraft } from "./filters";
import { PrecheckResult, type PrecheckState } from "./precheck";

const modes = [
  { value: "script", label: "脚本模式" },
  { value: "wizard", label: "向导模式" },
] as const;
const panels = ["属性", "请求参数", "返回参数", "过滤器", "版本"] as const;
type Panel = (typeof panels)[number];
const paging = ["pageNum", "pageSize", "returnTotalNum"];
type Props = {
  scope: string;
  tabKey: string;
  editId?: number;
  draft?: ApiDraft;
  folders: TreeSelectOption[];
  onStatus: (key: string, title: string, dirty: boolean, busy: boolean) => void;
  onSaved: (key: string, api: DataServiceApi) => void;
};

export function DataServiceEditor(props: Props) {
  const { scope, editId, draft } = props;
  const detail = useQuery({
    queryKey: ["data-service", scope, "api", editId],
    queryFn: ({ signal }) => getDataService(editId!, signal),
    enabled: Boolean(editId),
  });
  if (editId && detail.isPending)
    return (
      <div className="grid h-full place-items-center">
        <Spinner label="加载 API" />
      </div>
    );
  if (!draft && !detail.data)
    return (
      <Empty
        className="h-full"
        title="无法加载 API"
        description={detail.error?.message}
        action={<Button onClick={() => void detail.refetch()}>重试</Button>}
      />
    );
  return <Editor {...props} api={detail.data} />;
}

function Editor({
  scope,
  tabKey,
  editId,
  draft,
  folders,
  onStatus,
  onSaved,
  api,
}: Props & { api?: DataServiceApi }) {
  const client = useQueryClient();
  const { datasources, query: sourceQuery } = useDataSources(scope);
  const [properties, setProperties] = useState<ApiProperties>(
    () =>
      draft?.properties ?? {
        name: api!.name,
        path: api!.path,
        description: api!.description ?? "",
        directory: api!.directory ?? "",
        tagsInput: (api!.tags ?? []).join(", "),
        owner: api!.owner ?? "",
        visibility: api!.visibility ?? "PROJECT",
      },
  );
  const [mode, setMode] = useState<EditorMode>(draft?.mode ?? "script");
  const [sql, setSql] = useState(api?.sql ?? "");
  const [dataSourceId, setDataSourceId] = useState(api ? String(api.dataSourceId) : "");
  const [sourceType, setSourceType] = useState("");
  const [rawFilters, setFilterDraft] = useState(() => loadFilters(api?.filterConfig));
  const [maxRows, setMaxRows] = useState(String(api?.maxRows ?? 1000));
  const [timeoutSeconds, setTimeoutSeconds] = useState(String(api?.timeoutSeconds ?? 30));
  const [paginationEnabled, setPaginationEnabled] = useState(api?.paginationEnabled ?? false);
  const [panel, setPanel] = useState<Panel>();
  const [saving, setSaving] = useState<"draft" | "publish" | "offline">();
  const [offlineOpen, setOfflineOpen] = useState(false);
  const [attempted, setAttempted] = useState(false);
  const [prechecking, setPrechecking] = useState(false);
  const [check, setPrecheck] = useState<PrecheckState & { sql: string; dataSourceId: string }>();
  const precheck = check?.sql === sql && check.dataSourceId === dataSourceId ? check : undefined;
  const snapshot = JSON.stringify({
    properties,
    dataSourceId,
    sql,
    maxRows,
    timeoutSeconds,
    paginationEnabled,
    rawFilters,
  });
  const [baseline, setBaseline] = useState(editId ? snapshot : "");
  const dirty = baseline !== snapshot;
  const readOnly = Boolean(api?.enabled);
  const title = properties.name.trim() || "未命名 API";
  useEffect(() => {
    onStatus(tabKey, title, dirty, Boolean(saving));
  }, [onStatus, tabKey, title, dirty, saving]);

  const documentation = useQuery({
    queryKey: ["data-service", scope, "documentation", editId],
    queryFn: ({ signal }) => getDataServiceDocumentation(editId!, signal),
    enabled: Boolean(editId),
  });
  const maskPoliciesQuery = useQuery({
    queryKey: ["data-service", scope, "mask-policies"],
    queryFn: ({ signal }) => listDataServiceMaskPolicies(signal),
    enabled: !readOnly,
  });
  const maskPolicyList = maskPoliciesQuery.data ?? [];
  const filterDraft = useMemo(() => {
    const policies = maskPoliciesQuery.data;
    if (!policies?.length) return rawFilters;

    let changed = false;
    const masks = rawFilters.masks.map((mask) => {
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
    return changed ? { ...rawFilters, masks } : rawFilters;
  }, [rawFilters, maskPoliciesQuery.data]);

  const currentSource = datasources.find((item) => String(item.id) === dataSourceId);
  const selectedType = currentSource?.dbType || sourceType;
  const types = Array.from(new Set(datasources.map((item) => item.dbType).filter(Boolean)));
  const sources = datasources.filter((item) => !selectedType || item.dbType === selectedType);
  const parsedParameters = useMemo(() => extractNamedParameters(sql), [sql]);
  const resultFields = useMemo(
    () =>
      Array.from(
        new Set([
          ...extractSelectFields(sql),
          ...(documentation.data?.responseFields ?? []).map((field) => field.name),
        ]),
      ),
    [sql, documentation.data],
  );
  const responseFieldOptions = Array.from(
    new Set([
      ...resultFields,
      ...filterDraft.includeFields,
      ...filterDraft.excludeFields,
      ...filterDraft.masks.map((item) => item.field).filter(Boolean),
    ]),
  );
  const conflicts = paginationEnabled
    ? parsedParameters.filter((name) => paging.includes(name))
    : [];
  const errors = propertyErrors(properties);
  const filterError = validateFilterDraft(filterDraft, parsedParameters, maskPolicyList);
  const rows = Number(maxRows);
  const timeout = Number(timeoutSeconds);
  if (!Number.isInteger(rows) || rows < 1 || rows > 10000)
    errors.maxRows = "最大返回行数需在 1~10000 之间";
  if (!Number.isInteger(timeout) || timeout < 1 || timeout > 3600)
    errors.timeout = "超时时间需在 1~3600 秒之间";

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
      setPrecheck({ sql, dataSourceId, ...result, connectionOk, connectionMessage });
    } catch (error) {
      setPrecheck({
        sql,
        dataSourceId,
        valid: false,
        message: (error as Error)?.message || "SQL 预检失败",
      });
    } finally {
      setPrechecking(false);
    }
  };

  const refresh = () => client.invalidateQueries({ queryKey: ["data-service", scope] });
  const save = async (publish: boolean) => {
    setAttempted(true);
    if (Object.keys(errors).length) {
      setPanel("属性");
      toast.error(Object.values(errors)[0]);
      return;
    }
    if (!dataSourceId) {
      toast.error("请选择数据源");
      return;
    }
    if (!sql.trim()) {
      toast.error("请先填写 SQL");
      return;
    }
    if (conflicts.length) {
      toast.error("请修改与分页参数重名的 SQL 参数");
      return;
    }
    if (filterError) {
      setPanel("过滤器");
      toast.error(filterError);
      return;
    }
    const payload: DataServiceApiPayload = {
      name: properties.name.trim(),
      path: properties.path.trim(),
      dataSourceId: Number(dataSourceId),
      sql: sql.trim(),
      maxRows: rows,
      timeoutSeconds: timeout,
      paginationEnabled,
      enabled: !editId && publish,
      description: properties.description.trim() || null,
      filterConfig: buildFilterPayload(filterDraft),
      directory: properties.directory,
      tags: parseTags(properties.tagsInput),
      owner: properties.owner.trim(),
      visibility: properties.visibility,
    };
    setSaving(publish ? "publish" : "draft");
    try {
      const saved = editId
        ? await updateDataService(editId, payload)
        : await createDataService(payload);
      client.setQueryData(["data-service", scope, "api", saved.id], saved);
      setBaseline(snapshot);
      if (!editId) onSaved(tabKey, saved);
      if (editId && publish) {
        try {
          await publishDataService(saved.id);
        } catch {
          toast.error("草稿已保存，发布失败，请检查后重试");
          return;
        }
      }
      toast.success(publish ? "API 已发布" : "草稿已保存");
    } finally {
      void refresh();
      setSaving(undefined);
    }
  };
  const offline = async () => {
    if (!editId) return;
    setSaving("offline");
    try {
      const saved = await setDataServiceEnabled(editId, false);
      client.setQueryData(["data-service", scope, "api", editId], saved);
      setOfflineOpen(false);
      toast.success("API 已下线，可以编辑");
      void refresh();
    } finally {
      setSaving(undefined);
    }
  };
  const togglePanel = (item: Panel) => setPanel((prev) => (prev === item ? undefined : item));
  const parameterNames =
    panel === "请求参数"
      ? [...parsedParameters, ...(paginationEnabled ? paging : [])]
      : resultFields;
  const linkStyle = "inline-flex h-7 items-center gap-1.5 rounded px-2 text-xs hover:bg-black/5";
  return (
    <div className="flex h-full min-h-0 min-w-0 flex-col bg-white">
      <div className="flex min-h-10 shrink-0 flex-wrap items-center gap-1 border-b border-black/[0.07] px-3 py-1.5">
        {readOnly ? (
          <>
            <Badge tone="success">运行中</Badge>
            <Button variant="secondary" size="sm" onClick={() => setOfflineOpen(true)}>
              下线并编辑
            </Button>
          </>
        ) : (
          <>
            <Button
              size="sm"
              variant="ghost"
              isPending={saving === "draft"}
              isDisabled={Boolean(saving) || mode === "wizard"}
              onClick={() => void save(false)}
            >
              <Save size={14} />
              保存草稿
            </Button>
            <Button
              size="sm"
              variant="ghost"
              isPending={prechecking}
              isDisabled={mode === "wizard"}
              onClick={() => void runPrecheck()}
            >
              <CheckCircle2 size={14} />
              校验 SQL
            </Button>
          </>
        )}
        {editId && !dirty ? (
          <Link
            className={linkStyle}
            to={`/data-service/debug?apiId=${editId}`}
            target="_blank"
            rel="noopener noreferrer"
          >
            <Play size={14} />
            测试
          </Link>
        ) : (
          <Button size="sm" variant="ghost" title="请先保存草稿再测试" isDisabled>
            <Play size={14} />
            测试
          </Button>
        )}
        {editId && (
          <Link
            className={linkStyle}
            to={`/data-service/${editId}`}
            target="_blank"
            rel="noopener noreferrer"
          >
            <FileText size={14} />
            详情
          </Link>
        )}
        {!readOnly && (
          <Button
            className="ml-auto"
            size="sm"
            variant="primary"
            isPending={saving === "publish"}
            isDisabled={Boolean(saving) || mode === "wizard"}
            onClick={() => void save(true)}
          >
            <Send size={14} />
            保存并发布
          </Button>
        )}
      </div>
      <div
        ref={(element) => {
          if (element) element.inert = Boolean(saving);
        }}
        className="relative flex min-h-0 flex-1"
      >
        <div className="flex min-w-0 flex-1 flex-col overflow-auto">
          <div className="flex min-h-full flex-col px-5 pt-4 pb-3">
            <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
              <h3 className="text-[13px] font-semibold">选择数据源</h3>
              {!readOnly && (
                <Segmented
                  aria-label="编辑模式"
                  options={modes}
                  value={mode}
                  onValueChange={setMode}
                />
              )}
            </div>
            <div className="grid grid-cols-1 gap-3 text-xs">
              <div className="grid grid-cols-[100px_minmax(0,1fr)] items-center gap-3">
                <span className="text-right text-slate-600">
                  <span className="text-red-500">*</span> 数据源类型
                </span>
                <Select
                  size="small"
                  disabled={readOnly}
                  items={Object.fromEntries(types.map((type) => [type, type]))}
                  value={selectedType || null}
                  onValueChange={(next) => {
                    if (next !== selectedType) {
                      setSourceType(String(next ?? ""));
                      setDataSourceId("");
                    }
                  }}
                >
                  <SelectTrigger variant="outlined" aria-label="数据源类型">
                    <SelectValue placeholder="请选择数据源类型" />
                  </SelectTrigger>
                  <SelectContent emptyContent={!types.length ? "暂无可用类型" : undefined}>
                    {types.map((type) => (
                      <SelectItem key={type} value={type}>
                        <SelectItemText>{type}</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              <div className="grid grid-cols-[100px_minmax(0,1fr)] items-center gap-3">
                <span className="text-right text-slate-600">
                  <span className="text-red-500">*</span> 数据源名称
                </span>
                <Select
                  size="small"
                  disabled={readOnly}
                  items={Object.fromEntries(sources.map((item) => [String(item.id), item.name]))}
                  value={dataSourceId || null}
                  onValueChange={(value) => setDataSourceId(String(value ?? ""))}
                >
                  <SelectTrigger variant="outlined" aria-label="数据源名称">
                    <SelectValue placeholder={sourceQuery.isPending ? "加载中…" : "请选择数据源"} />
                  </SelectTrigger>
                  <SelectContent emptyContent={!sources.length ? "暂无可用数据源" : undefined}>
                    {sources.map((item) => (
                      <SelectItem key={item.id} value={String(item.id)}>
                        <SelectItemText>{item.name}</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              {sourceQuery.isError && (
                <Alert>
                  数据源加载失败
                  <Button size="sm" variant="ghost" onClick={() => void sourceQuery.refetch()}>
                    重新加载
                  </Button>
                </Alert>
              )}
            </div>
            <div className="mt-5 mb-3 flex flex-wrap items-center justify-between gap-2 border-t border-black/[0.07] pt-4">
              <h3 className="flex items-center gap-2 text-[13px] font-semibold">
                {mode === "script" ? "编写查询 SQL" : "配置查询条件"}
                {isDynamicSql(sql) && <Badge tone="warning">动态 SQL</Badge>}
              </h3>
              <label className="flex items-center gap-2 text-xs text-slate-600">
                返回结果分页
                <Switch
                  aria-label="返回结果分页"
                  size="small"
                  disabled={readOnly}
                  checked={paginationEnabled}
                  onCheckedChange={setPaginationEnabled}
                />
              </label>
            </div>
            {mode === "wizard" ? (
              <DataServiceWizard
                dataSourceId={dataSourceId}
                dbType={currentSource?.dbType}
                scope={scope}
                onApply={(generated) => {
                  setSql(generated);
                  setMode("script");
                }}
              />
            ) : (
              <div className="min-h-[282px] flex-1 overflow-hidden rounded border border-black/10">
                <SqlCodeEditor
                  value={sql}
                  readOnly={readOnly || Boolean(saving)}
                  onChange={setSql}
                  placeholder="输入只读查询 SQL，使用 :参数名 定义请求参数"
                />
              </div>
            )}
            {conflicts.length > 0 && <Alert>SQL 参数与分页参数重名：{conflicts.join(", ")}</Alert>}
            {precheck && (
              <div className="mt-2 max-h-40 overflow-auto">
                <PrecheckResult precheck={precheck} />
              </div>
            )}
            <div className="mt-2 flex flex-wrap items-center gap-4 text-[11px] text-slate-500">
              <span className="max-w-full truncate font-mono" title={properties.path}>
                GET {properties.path}
              </span>
              <button
                type="button"
                className="cursor-pointer hover:underline"
                onClick={() => togglePanel("请求参数")}
              >
                请求参数 {parsedParameters.length + (paginationEnabled ? 3 : 0)}
              </button>
              <span>最多 {maxRows} 行</span>
              <span>超时 {timeoutSeconds} s</span>
            </div>
          </div>
        </div>
        {panel && (
          <aside className="@container absolute inset-y-0 right-10 z-10 flex w-[min(480px,calc(100%-40px))] flex-col border-l border-black/10 bg-white shadow-[-6px_0_16px_#00000006]">
            <div className="flex h-11 shrink-0 items-center justify-between border-b border-black/10 px-4 text-[13px] font-semibold">
              {panel}
              <Button
                size="sm"
                variant="ghost"
                isIconOnly
                aria-label="收起面板"
                onClick={() => setPanel(undefined)}
              >
                <X size={15} />
              </Button>
            </div>
            <div className="min-h-0 flex-1 overflow-y-auto p-4">
              {panel === "属性" && (
                <div
                  ref={(element) => {
                    if (element) element.inert = readOnly;
                  }}
                  className="space-y-4"
                >
                  <PropertyFields
                    value={properties}
                    onChange={setProperties}
                    folders={folders}
                    errors={attempted ? errors : {}}
                  />
                  <div className="grid grid-cols-[104px_minmax(0,1fr)] items-center gap-3 border-t border-black/10 pt-4 text-right text-xs text-slate-600">
                    <span>最大返回行数</span>
                    <Input
                      aria-label="最大返回行数"
                      size="small"
                      variant="outlined"
                      type="number"
                      min={1}
                      max={10000}
                      value={maxRows}
                      onChange={(e) => setMaxRows(e.target.value)}
                    />
                    <span>超时时间（秒）</span>
                    <Input
                      aria-label="超时时间"
                      size="small"
                      variant="outlined"
                      type="number"
                      min={1}
                      max={3600}
                      value={timeoutSeconds}
                      onChange={(e) => setTimeoutSeconds(e.target.value)}
                    />
                  </div>
                  {attempted && (errors.maxRows || errors.timeout) && (
                    <Alert>{errors.maxRows || errors.timeout}</Alert>
                  )}
                </div>
              )}
              {panel === "过滤器" && (
                <div
                  ref={(element) => {
                    if (element) element.inert = readOnly;
                  }}
                >
                  <FilterPanel
                    filterDraft={filterDraft}
                    setFilterDraft={setFilterDraft}
                    parsedParameters={parsedParameters}
                    responseFieldOptions={responseFieldOptions}
                    maskPolicyList={maskPolicyList}
                    error={attempted ? filterError : undefined}
                  />
                </div>
              )}
              {(panel === "请求参数" || panel === "返回参数") && (
                <>
                  {parameterNames.length ? (
                    <div className="divide-y divide-black/5 text-xs">
                      {parameterNames.map((name) => {
                        const doc =
                          panel === "请求参数"
                            ? documentation.data?.parameters.find((p) => p.name === name)
                            : documentation.data?.responseFields.find((f) => f.name === name);
                        return (
                          <div key={name} className="flex flex-wrap items-center gap-2 py-3">
                            <code className="break-all">{name}</code>
                            {doc && <Badge tone="neutral">{doc.type}</Badge>}
                            {doc && "required" in doc && doc.required && (
                              <span className="text-red-500">必填</span>
                            )}
                            {doc?.description && (
                              <span className="text-slate-500">{doc.description}</span>
                            )}
                          </div>
                        );
                      })}
                    </div>
                  ) : (
                    <Empty
                      description={
                        panel === "请求参数"
                          ? "在 SQL 中使用 :参数名 定义请求参数"
                          : "编写查询 SQL 或执行测试后查看返回字段"
                      }
                    />
                  )}
                  {editId && (
                    <Link
                      target="_blank"
                      rel="noopener noreferrer"
                      className="text-xs text-[var(--yak-color-primary)]"
                      to={`/data-service/${editId}#ds-docs`}
                    >
                      查看与维护 API 文档
                    </Link>
                  )}
                </>
              )}
              {panel === "版本" && (
                <div className="space-y-4 text-xs">
                  {editId ? (
                    <>
                      <p>
                        {api?.publishedVersionNo
                          ? "当前发布版本 V" + api.publishedVersionNo
                          : "尚未发布"}
                      </p>
                      <Link
                        target="_blank"
                        rel="noopener noreferrer"
                        className="text-[var(--yak-color-primary)]"
                        to={`/data-service/${editId}#ds-versions`}
                      >
                        查看版本与发布记录
                      </Link>
                    </>
                  ) : (
                    <Empty description="保存 API 后可查看版本记录" />
                  )}
                </div>
              )}
            </div>
          </aside>
        )}
        <nav
          className="flex w-10 shrink-0 flex-col overflow-y-auto border-l border-black/10 bg-slate-50/60 py-1"
          aria-label="API 配置"
        >
          {panels.map((item) => (
            <button
              key={item}
              type="button"
              aria-pressed={panel === item}
              className="flex w-full shrink-0 cursor-pointer items-center justify-center py-4 text-xs tracking-widest text-slate-600 hover:bg-black/5 aria-pressed:bg-blue-50 aria-pressed:text-[var(--yak-color-primary)]"
              onClick={() => togglePanel(item)}
            >
              <span className="[writing-mode:vertical-rl]">{item}</span>
            </button>
          ))}
        </nav>
      </div>
      <Modal
        open={offlineOpen}
        centered
        width={420}
        title="下线并编辑"
        onClose={() => setOfflineOpen(false)}
        footer={
          <>
            <Button size="sm" variant="secondary" onClick={() => setOfflineOpen(false)}>
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              isPending={saving === "offline"}
              onClick={() => void offline()}
            >
              确认下线
            </Button>
          </>
        }
      >
        <p className="text-sm">
          下线「{title}」会中断当前线上调用。确认后可编辑，重新发布后恢复服务。
        </p>
      </Modal>
    </div>
  );
}
