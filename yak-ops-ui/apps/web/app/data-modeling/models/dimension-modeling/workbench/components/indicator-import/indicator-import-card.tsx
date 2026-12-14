import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { useQuery } from "@tanstack/react-query";
import { Download, X } from "lucide-react";
import { Button, Checkbox, Input, Select, SelectContent, SelectItem, SelectItemText, SelectItemIndicator, SelectTrigger, SelectValue, toast } from "@yak-ops/yak-ui";
import { derivativeIndicatorApi } from "@/service/data-modeling/indicators/derivative-indicator";
import { compositeIndicatorApi } from "@/service/data-modeling/indicators/composite-indicator";
import { atomIndicatorApi } from "@/service/data-modeling/indicators/atom-indicator";
import { modifierApi } from "@/service/data-modeling/indicators/modifier";
import { timePeriodApi } from "@/service/data-modeling/indicators/time-period";
import { businessProcessApi } from "@/service/data-modeling/planning/common-layer/business-process";
import { dataMartApi } from "@/service/data-modeling/planning/application-layer/data-mart";
import { subjectDomainApi } from "@/service/data-modeling/planning/application-layer/subject-domain";
import type { ModelingRecord } from "@/service/data-modeling/shared/types";
import type { DimensionFieldRecord } from "@/service/data-modeling/models/dimension-modeling";
import { indicatorKey, indicatorToField, mergeIndicatorFields, splitIds, submitted, type IndicatorChoice, type IndicatorKind } from "./indicator-import-utils";

const PAGE_SIZE = 20;
const apiFor = (kind: IndicatorKind) => kind === "DERIVATIVE" ? derivativeIndicatorApi : compositeIndicatorApi;
const label = (record?: ModelingRecord) => String(record?.cnName || record?.businessName || record?.processName || record?.martName || record?.domainName || record?.enShortName || record?.id || "");
const idOf = (record: ModelingRecord) => String(record.id || "");
const nameOf = (records: ModelingRecord[], id: unknown) => label(records.find((r) => idOf(r) === String(id))) || String(id || "-");

function FilterSelect({ title, value, options, onChange }: { title: string; value: string; options: ModelingRecord[]; onChange: (value: string) => void }) {
  const items = [{ value: "__all__", label: "全部" }, ...options.filter((r) => r.id).map((r) => ({ value: idOf(r), label: label(r) }))];
  return <label className="flex min-w-0 items-center gap-2 text-xs">
    <span className="w-16 shrink-0 text-[var(--yak-components-muted-text)]">{title}</span>
    <Select<string> size="small" items={Object.fromEntries(items.map((r) => [r.value, r.label]))} value={value || "__all__"}
      onValueChange={(v) => onChange(v === "__all__" ? "" : String(v || ""))}>
      <SelectTrigger variant="outlined" className="min-w-0"><SelectValue /></SelectTrigger>
      <SelectContent>{items.map((r) => <SelectItem key={r.value} value={r.value}><SelectItemText>{r.label}</SelectItemText><SelectItemIndicator /></SelectItem>)}</SelectContent>
    </Select>
  </label>;
}

function IndicatorImportDrawer({ projectCode, fields, allFields, mode, onClose, onChange }: {
  projectCode: string; fields: DimensionFieldRecord[]; allFields: DimensionFieldRecord[]; mode: "import" | "relations";
  onClose: () => void; onChange: (fields: DimensionFieldRecord[]) => void;
}) {
  const [kind, setKind] = useState<IndicatorKind>("DERIVATIVE");
  const [filters, setFilters] = useState<Record<string, string>>({});
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<Record<string, IndicatorChoice>>({});
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const references = fields.filter((f) => f.indicatorId && f.indicatorType);
  const query = useQuery({
    queryKey: ["modeling", "indicator-import", projectCode, kind],
    queryFn: () => apiFor(kind).all<ModelingRecord>(projectCode, { submit: "true" }),
    enabled: mode === "import",
  });
  const optionsQuery = useQuery({
    queryKey: ["modeling", "indicator-import-options", projectCode],
    queryFn: async () => {
      const result = await Promise.allSettled([
        atomIndicatorApi.all<ModelingRecord>(projectCode), timePeriodApi.all<ModelingRecord>(projectCode),
        modifierApi.all<ModelingRecord>(projectCode), businessProcessApi.all<ModelingRecord>(projectCode),
        dataMartApi.all<ModelingRecord>(projectCode), subjectDomainApi.all<ModelingRecord>(projectCode),
      ]);
      const rows = result.map((r) => r.status === "fulfilled" ? r.value : []);
      return { atoms: rows[0], periods: rows[1], modifiers: rows[2], processes: rows[3], marts: rows[4], subjects: rows[5], failed: result.some((r) => r.status === "rejected") };
    },
    enabled: mode === "import",
  });
  const relationQuery = useQuery({
    queryKey: ["modeling", "indicator-import-relations", projectCode, references.map((f) => [f.indicatorType, f.indicatorId])],
    queryFn: async () => {
      const pairs = await Promise.all(references.map(async (f) => {
        const key = indicatorKey(f.indicatorType!, f.indicatorId!);
        try { return [key, await apiFor(f.indicatorType!).getById<ModelingRecord>(projectCode, f.indicatorId!)] as const; }
        catch { return [key, null] as const; }
      }));
      return Object.fromEntries(pairs);
    },
    enabled: mode === "relations" && references.length > 0,
    staleTime: 0,
  });
  const opts = optionsQuery.data;
  const existing = new Set(references.map((f) => indicatorKey(f.indicatorType!, f.indicatorId!)));
  const names = new Set(allFields.map((f) => f.fieldName.trim().toLowerCase()));
  const filtered = (query.data || []).filter((r) => {
    if (!submitted(r)) return false;
    const keyword = (filters.keyword || "").trim().toLowerCase();
    if (keyword && ![r.cnName, r.enShortName, r.enName].join(" ").toLowerCase().includes(keyword)) return false;
    if (filters.busProcessId && String(r.busProcessId || "") !== filters.busProcessId) return false;
    if (filters.martId && String(r.martId || "") !== filters.martId) return false;
    if (filters.subjectId && String(r.subjectId || "") !== filters.subjectId) return false;
    if (kind === "DERIVATIVE") {
      if (filters.atomicId && String(r.atomicId || "") !== filters.atomicId) return false;
      if (filters.timePeriodId && String(r.timePeriodId || "") !== filters.timePeriodId) return false;
      if (filters.modifierId && !splitIds(r.modifierId).includes(filters.modifierId)) return false;
    }
    return Boolean(r.id);
  });
  const pageCount = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
  const currentPage = Math.min(page, pageCount);
  const rows = filtered.slice((currentPage - 1) * PAGE_SIZE, currentPage * PAGE_SIZE);
  const unavailable = (r: ModelingRecord) => existing.has(indicatorKey(kind, idOf(r))) || names.has(String(r.enShortName || "").trim().toLowerCase());
  const selectableRows = rows.filter((r) => !unavailable(r));
  const updateFilter = (key: string, value: string) => { setFilters((old) => ({ ...old, [key]: value })); setPage(1); };
  const toggle = (r: ModelingRecord, checked: boolean) => setSelected((old) => {
    const next = { ...old }, key = indicatorKey(kind, idOf(r));
    if (checked) next[key] = { kind, record: r }; else delete next[key];
    return next;
  });
  const close = () => { if (!busy) onClose(); };
  useEffect(() => {
    const handler = (event: KeyboardEvent) => { if (event.key === "Escape" && !busy && !event.defaultPrevented && !(event.target instanceof Element && event.target.closest("[role=listbox]"))) onClose(); };
    document.addEventListener("keydown", handler);
    return () => document.removeEventListener("keydown", handler);
  }, [busy, onClose]);
  const apply = async () => {
    setBusy(true);
    setError("");
    try {
      const additions = await Promise.all(Object.values(selected).map(async (choice) => {
        const record = await apiFor(choice.kind).getById<ModelingRecord>(projectCode, idOf(choice.record));
        const atom = choice.kind === "DERIVATIVE" && record.atomicId
          ? await atomIndicatorApi.getById<ModelingRecord>(projectCode, String(record.atomicId)) : undefined;
        return indicatorToField({ kind: choice.kind, record }, atom);
      }));
      mergeIndicatorFields(allFields, additions);
      onChange(mergeIndicatorFields(fields, additions));
      toast.success("已导入 " + additions.length + " 个指标字段");
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : "导入指标失败");
    } finally { setBusy(false); }
  };
  return <div className="absolute inset-0 z-30 flex flex-col justify-end" role="presentation">
    <button type="button" tabIndex={-1} aria-label="关闭指标面板" onClick={close} className="absolute inset-0 bg-black/10" />
    <section role="dialog" aria-label={mode === "import" ? "从指标导入" : "字段关联"} className="relative flex h-[74%] min-h-0 min-w-0 flex-col overflow-hidden rounded-t-md border border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)]">
      <header className="flex h-11 shrink-0 items-center justify-between border-b border-[var(--yak-components-panel-border)] px-4">
        <h3 className="text-sm font-medium">{mode === "import" ? "从指标导入" : "字段关联"}</h3>
        <button type="button" aria-label="关闭" disabled={busy} onClick={close} className="cursor-pointer p-1"><X size={16}/></button>
      </header>
      {mode === "import" ? <>
        <nav className="flex shrink-0 gap-5 border-b border-[var(--yak-components-panel-border)] px-4">
          {(["DERIVATIVE", "COMPOSITE"] as const).map((type) => <button key={type} type="button" aria-pressed={kind === type} disabled={busy} onClick={() => { setKind(type); setPage(1); }}
            className={"h-9 cursor-pointer border-b-2 text-xs " + (kind === type ? "border-[var(--yak-color-primary)] font-medium text-[var(--yak-color-primary)]" : "border-transparent")}>{type === "DERIVATIVE" ? "派生指标" : "复合指标"}</button>)}
        </nav>
        <div className="grid shrink-0 grid-cols-1 gap-2 px-4 py-3 md:grid-cols-2 xl:grid-cols-3">
          <label className="flex min-w-0 items-center gap-2 text-xs"><span className="w-16 shrink-0 text-[var(--yak-components-muted-text)]">名称</span><Input size="small" variant="outlined" placeholder="中文名称 / 英文缩写" value={filters.keyword || ""} onChange={(e) => updateFilter("keyword", e.target.value)} /></label>
          <FilterSelect title="业务过程" options={opts?.processes || []} value={filters.busProcessId || ""} onChange={(v) => updateFilter("busProcessId", v)} />
          <FilterSelect title="数据集市" options={opts?.marts || []} value={filters.martId || ""} onChange={(v) => updateFilter("martId", v)} />
          <FilterSelect title="主题域" options={opts?.subjects || []} value={filters.subjectId || ""} onChange={(v) => updateFilter("subjectId", v)} />
          {kind === "DERIVATIVE" && <>
            <FilterSelect title="原子指标" options={opts?.atoms || []} value={filters.atomicId || ""} onChange={(v) => updateFilter("atomicId", v)} />
            <FilterSelect title="时间周期" options={opts?.periods || []} value={filters.timePeriodId || ""} onChange={(v) => updateFilter("timePeriodId", v)} />
            <FilterSelect title="修饰词" options={opts?.modifiers || []} value={filters.modifierId || ""} onChange={(v) => updateFilter("modifierId", v)} />
          </>}
        </div>
        {opts?.failed && <p className="px-4 pb-2 text-xs text-amber-700">部分筛选选项加载失败，仍可按名称搜索。</p>}
        <div className="min-h-0 flex-1 overflow-auto px-4">
          {query.isPending ? <p className="p-8 text-center text-xs">正在加载指标...</p> : query.isError ? <div className="p-8 text-center text-xs">指标加载失败 <Button size="sm" variant="ghost" onClick={() => void query.refetch()}>重试</Button></div> : <table className="w-full min-w-[620px] border-collapse text-left text-xs">
            <thead className="sticky top-0 bg-[#f3f4f6]"><tr>
              <th className="w-10 p-2"><Checkbox aria-label="选择当前页" disabled={busy} checked={selectableRows.length > 0 && selectableRows.every((r) => Boolean(selected[indicatorKey(kind,idOf(r))]))} onCheckedChange={(checked) => selectableRows.forEach((r) => toggle(r, checked === true))}/></th>
              <th className="p-2">中文名称</th><th className="p-2">英文缩写</th>
              {kind === "DERIVATIVE" ? <><th className="p-2">原子指标</th><th className="p-2">时间周期</th><th className="p-2">修饰词</th></> : <th className="p-2">计算模式</th>}
              <th className="p-2">状态</th>
            </tr></thead>
            <tbody>{rows.map((r) => { const key = indicatorKey(kind, idOf(r)); const disabled = unavailable(r);
              return <tr key={key} className="border-b border-[var(--yak-components-panel-border)] hover:bg-[#f7f8fa]">
                <td className="p-2"><Checkbox aria-label={"选择 " + label(r)} disabled={disabled || busy} checked={existing.has(key) || Boolean(selected[key])} onCheckedChange={(checked) => toggle(r, checked === true)} /></td>
                <td className="p-2">{label(r)}</td><td className="p-2">{String(r.enShortName || "")}</td>
                {kind === "DERIVATIVE" ? <><td className="p-2">{nameOf(opts?.atoms || [], r.atomicId)}</td><td className="p-2">{nameOf(opts?.periods || [], r.timePeriodId)}</td><td className="p-2">{splitIds(r.modifierId).map((id) => nameOf(opts?.modifiers || [], id)).join("、") || "-"}</td></> : <td className="p-2">{String(r.computeMode) === "1" ? "同环比" : "计算表达式"}</td>}
                <td className="p-2 text-[var(--yak-components-muted-text)]">{existing.has(key) ? "已导入" : disabled ? "字段名冲突" : "已提交"}</td>
              </tr>;
            })}</tbody>
          </table>}
          {!query.isPending && !query.isError && rows.length === 0 && <p className="p-8 text-center text-xs text-[var(--yak-components-muted-text)]">暂无匹配的已提交指标</p>}
        </div>
        {error && <p role="alert" className="px-4 py-2 text-xs text-red-600">{error}</p>}
        <footer className="flex shrink-0 flex-wrap items-center gap-2 border-t border-[var(--yak-components-panel-border)] px-4 py-2">
          <Button size="sm" onClick={() => void apply()} isDisabled={busy || Object.keys(selected).length === 0}>{busy ? "导入中..." : "导入 (" + Object.keys(selected).length + ")"}</Button>
          <Button size="sm" variant="secondary" onClick={close} isDisabled={busy}>关闭</Button>
          <div className="ml-auto flex items-center gap-2 text-xs">
            <span>共 {filtered.length} 条</span>
            <Button size="sm" variant="ghost" isDisabled={currentPage <= 1} onClick={() => setPage(currentPage - 1)}>上一页</Button>
            <span>{currentPage} / {pageCount}</span>
            <Button size="sm" variant="ghost" isDisabled={currentPage >= pageCount} onClick={() => setPage(currentPage + 1)}>下一页</Button>
          </div>
        </footer>
      </> : <>
        <div className="min-h-0 flex-1 overflow-auto p-4">
          <table className="w-full border-collapse text-left text-xs"><thead className="bg-[#f3f4f6]"><tr><th className="p-2">模型字段</th><th className="p-2">指标</th><th className="p-2">引用版本</th><th className="p-2">当前版本</th><th className="p-2">操作</th></tr></thead>
            <tbody>{references.map((f) => { const key = indicatorKey(f.indicatorType!, f.indicatorId!); const current = relationQuery.data?.[key]; const changed = Number(current?.currentVersion || 0) > Number(f.indicatorVersion || 0);
              return <tr key={key} className="border-b border-[var(--yak-components-panel-border)]"><td className="p-2">{f.fieldName}</td><td className="p-2">{label(current || undefined) || f.cnName || f.fieldName}</td><td className="p-2">V{f.indicatorVersion}</td>
                <td className="p-2">{relationQuery.isPending ? "加载中" : !current ? "无法读取" : "V" + (current.currentVersion || "-") + (changed ? " · 有新版本" : !submitted(current) ? " · 草稿" : "")}</td>
                <td className="p-2"><Button size="sm" variant="ghost" onClick={() => onChange(fields.map((field) => field === f ? { ...field, indicatorId: undefined, indicatorType: undefined, indicatorVersion: undefined } : field))}>取消关联</Button></td></tr>;
            })}</tbody>
          </table>
          {!references.length && <p className="p-8 text-center text-xs text-[var(--yak-components-muted-text)]">暂无关联指标</p>}
        </div>
        <footer className="border-t border-[var(--yak-components-panel-border)] p-3"><Button size="sm" variant="secondary" onClick={close}>关闭</Button></footer>
      </>}
    </section>
  </div>;
}

export function IndicatorImportCard({ projectCode, fields, allFields, onChange, disabled = false }: {
  projectCode: string; fields: DimensionFieldRecord[]; allFields: DimensionFieldRecord[]; onChange: (fields: DimensionFieldRecord[]) => void; disabled?: boolean;
}) {
  const [drawer, setDrawer] = useState<{ host: HTMLElement; mode: "import" | "relations" } | null>(null);
  const open = (button: HTMLElement, mode: "import" | "relations") => {
    const host = button.closest<HTMLElement>("[data-dimension-editor]");
    if (host) setDrawer({ host, mode });
  };
  return <div className="mb-2 flex min-w-0 flex-wrap items-center gap-3 rounded-sm border border-[var(--yak-components-panel-border)] px-3 py-2 text-xs">
    <span className="font-medium">从指标导入</span>
    <Button size="sm" variant="secondary" isDisabled={disabled} onClick={(event) => open(event.currentTarget, "import")}><Download size={13}/>快速导入</Button>
    <span className="ml-auto text-[var(--yak-components-muted-text)]">统计粒度：{fields.filter((f) => f.fieldType === "DIMENSION").length} 个</span>
    <span className="text-[var(--yak-components-muted-text)]">统计指标：{fields.filter((f) => f.indicatorId).length} 个</span>
    <Button size="sm" variant="ghost" isDisabled={disabled} onClick={(event) => open(event.currentTarget, "relations")}>字段关联</Button>
    {drawer && createPortal(<IndicatorImportDrawer projectCode={projectCode} fields={fields} allFields={allFields} mode={drawer.mode} onClose={() => setDrawer(null)} onChange={onChange}/>, drawer.host)}
  </div>;
}
