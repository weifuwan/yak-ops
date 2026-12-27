import type { DataServiceFilterConfig, DataServiceMaskPolicy } from "@/service/data-service";
import { validateFilterExpression } from "../shared";

export interface FilterRequestDraft {
  target: string;
  engine: "FUNCTION" | "SPEL";
  expression: string;
}

export interface FilterMaskDraft {
  field: string;
  policyId: string;
  type: string;
  pattern: string;
  replacement: string;
}

export interface FilterDraftState {
  request: FilterRequestDraft[];
  includeFields: string[];
  excludeFields: string[];
  masks: FilterMaskDraft[];
}

export function loadFilters(filters?: DataServiceFilterConfig | null): FilterDraftState {
  return {
    request: (filters?.request ?? []).map((rule) => ({
      target: rule.target ?? "",
      engine: rule.engine === "SPEL" ? "SPEL" : "FUNCTION",
      expression: rule.expression ?? "",
    })),
    includeFields: [...(filters?.response?.includeFields ?? [])],
    excludeFields: [...(filters?.response?.excludeFields ?? [])],
    masks: (filters?.response?.masks ?? []).map((mask) => ({
      field: mask.field ?? "",
      policyId: mask.policyId ? String(mask.policyId) : "",
      type: mask.type ?? "",
      pattern: mask.pattern ?? "",
      replacement: mask.replacement ?? "",
    })),
  };
}

export function validateFilterDraft(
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
  if (draft.includeFields.length > 100) return "保留字段数量不能超过 100 个";
  if (draft.includeFields.some((field) => excludeFields.includes(field)))
    return "保留字段与排除字段不能重复";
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

export function buildFilterPayload(draft: FilterDraftState): DataServiceFilterConfig {
  return {
    request: draft.request.map((rule) => ({
      target: rule.target.trim(),
      engine: rule.engine,
      expression: rule.expression.trim(),
    })),
    response: {
      includeFields: draft.includeFields,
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
