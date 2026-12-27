import {
  Button,
  Input,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";
import { useMemo, type Dispatch, type SetStateAction } from "react";
import type { DataServiceMaskPolicy } from "@/service/data-service";
import { FieldMultiSelect } from "../components/field-multi-select";
import {
  FILTER_ENGINE_LABELS,
  FILTER_FUNCTION_DETAILS,
  FILTER_FUNCTION_HELP,
  maskPolicyLabel,
} from "../shared";
import type { FilterDraftState, FilterRequestDraft, FilterMaskDraft } from "./filters";

export function FilterPanel({
  filterDraft,
  setFilterDraft,
  parsedParameters,
  responseFieldOptions,
  maskPolicyList,
  error,
}: {
  filterDraft: FilterDraftState;
  setFilterDraft: Dispatch<SetStateAction<FilterDraftState>>;
  parsedParameters: string[];
  responseFieldOptions: string[];
  maskPolicyList: DataServiceMaskPolicy[];
  error?: string;
}) {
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

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-xs font-medium">前置请求参数转换</span>
            <details className="relative text-[11px] text-black/45">
              <summary className="cursor-pointer select-none hover:text-black/70">内置函数</summary>
              <div className="mt-1 max-h-56 max-w-2xl overflow-auto rounded border border-black/10 bg-white p-2 shadow-sm">
                <div className="grid grid-cols-1 gap-x-4 gap-y-1 @xl:grid-cols-2">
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
            <div className="hidden gap-2 px-2 text-[11px] text-black/40 @xl:grid @xl:grid-cols-[120px_105px_minmax(0,1fr)_auto]">
              <span>目标参数</span>
              <span>引擎</span>
              <span>表达式（新值）</span>
              <span className="w-14" />
            </div>
            <div className="flex flex-col gap-2">
              {filterDraft.request.map((rule, index) => (
                <div
                  key={index}
                  className="grid grid-cols-1 gap-2 rounded border border-black/5 p-2 @xl:grid-cols-[120px_105px_minmax(0,1fr)_auto]"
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
        <div className="text-xs font-medium">后置响应字段裁剪与脱敏</div>
        <div className="flex flex-col gap-1.5 text-xs ">
          <span>保留字段</span>
          <FieldMultiSelect
            ariaLabel="保留字段"
            value={filterDraft.includeFields}
            options={responseFieldOptions}
            placeholder="默认保留全部字段"
            onChange={(values) =>
              setFilterDraft((current) => ({
                ...current,
                includeFields: values,
              }))
            }
          />
        </div>
        <div className="flex flex-col gap-1.5 text-xs ">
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
          <span className="text-xs">响应字段脱敏</span>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={
              !maskPolicyList.some((policy) => policy.enabled) || filterDraft.masks.length >= 100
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
                  className="grid grid-cols-1 gap-2 rounded border border-black/5 p-2 @xl:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto]"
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
                      onChange={(event) => updateMaskRule(index, { field: event.target.value })}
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
      {error && (
        <p role="alert" className="text-xs text-red-600">
          {error}
        </p>
      )}
    </div>
  );
}
