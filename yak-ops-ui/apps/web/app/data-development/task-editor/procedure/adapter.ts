import { normalizeNodeLocalParams } from "../common/node-resource-params/adapter";
import type { NodeLocalParam } from "../common/node-resource-params/types";

export type ProcedureTaskForm = {
  type: string;
  datasource: string;
  method: string;
  localParams: NodeLocalParam[];
};

export type ProcedureTaskUpdateField = <K extends keyof ProcedureTaskForm>(
  field: K,
  value: ProcedureTaskForm[K],
) => void;

export const PROCEDURE_PARAM_TYPE_OPTIONS = [
  { value: "VARCHAR", label: "VARCHAR" },
  { value: "INTEGER", label: "INTEGER" },
  { value: "LONG", label: "LONG" },
  { value: "FLOAT", label: "FLOAT" },
  { value: "DOUBLE", label: "DOUBLE" },
  { value: "DATE", label: "DATE" },
  { value: "TIME", label: "TIME" },
  { value: "TIMESTAMP", label: "TIMESTAMP" },
  { value: "BOOLEAN", label: "BOOLEAN" },
] as const;

const PROCEDURE_PARAM_TYPES = new Set<string>(
  PROCEDURE_PARAM_TYPE_OPTIONS.map((item) => item.value),
);

function readObject(value: unknown): Record<string, unknown> {
  if (typeof value === "string") {
    try {
      const parsed: unknown = JSON.parse(value);
      return parsed && typeof parsed === "object" && !Array.isArray(parsed)
        ? (parsed as Record<string, unknown>)
        : {};
    } catch {
      return {};
    }
  }

  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : {};
}

function readString(value: unknown): string {
  return value === null || value === undefined ? "" : String(value);
}

function readDatasourceText(value: unknown): string {
  const normalized = readString(value).trim();
  if (!normalized || Number(normalized) === 0) return "";
  const parsed = Number(normalized);
  return Number.isFinite(parsed) ? String(parsed) : normalized;
}

export function normalizeProcedureDbType(value: string): string {
  const normalized = value.trim().toUpperCase();
  return normalized === "POSTGRE_SQL" || normalized === "POSTGRES"
    ? "POSTGRESQL"
    : normalized;
}

export function parseProcedureTaskForm(value: unknown): ProcedureTaskForm {
  const raw = readObject(value);
  return {
    type: normalizeProcedureDbType(readString(raw.type)),
    datasource: readDatasourceText(raw.datasource),
    method: readString(raw.method),
    localParams: normalizeNodeLocalParams(raw.localParams),
  };
}

export function buildProcedureTaskParams(
  form: ProcedureTaskForm,
  originalValue?: unknown,
): Record<string, unknown> {
  const original = readObject(originalValue);
  // ProcedureParameters does not consume generic resourceList entries.
  delete original.resourceList;
  const datasource = Number(form.datasource);

  return {
    ...original,
    type: normalizeProcedureDbType(form.type),
    datasource: Number.isFinite(datasource) ? datasource : 0,
    method: form.method,
    localParams: form.localParams
      .filter((item) => item.prop.trim())
      .map((item) => ({
        ...item,
        prop: item.prop.trim(),
        // OUT values are populated by CallableStatement and should not be
        // passed as JDBC user-defined type names during registration.
        value: item.direct === "OUT" ? "" : item.value ?? "",
        sensitive: item.direct === "OUT" ? false : item.sensitive,
      })),
  };
}

export function getProcedurePlaceholderNames(method: string): string[] {
  const names: string[] = [];
  const pattern = /\$\{([^}]+)\}/g;
  let match: RegExpExecArray | null;
  while ((match = pattern.exec(method)) !== null) {
    const name = match[1].trim();
    if (name && !names.includes(name)) names.push(name);
  }
  return names;
}

export function validateProcedureTaskForm(form: ProcedureTaskForm): string | undefined {
  const datasource = Number(form.datasource);
  if (!Number.isSafeInteger(datasource) || datasource <= 0 || datasource > 2_147_483_647) {
    return "请选择有效的数据源";
  }
  if (!form.type.trim()) return "所选数据源缺少数据库类型，请重新选择数据源";
  if (!form.method.trim()) return "请输入存储过程调用语句";

  const names = form.localParams.map((item) => item.prop.trim()).filter(Boolean);
  if (new Set(names).size !== names.length) {
    return "本地参数名称不能重复";
  }

  for (const item of form.localParams) {
    if (!item.prop.trim()) continue;
    if (!PROCEDURE_PARAM_TYPES.has(item.type)) {
      return "存储过程参数不支持 " + item.type + " 类型，请选择 VARCHAR、数值、日期时间或 BOOLEAN 类型";
    }
    if (item.direct === "OUT" && !getProcedurePlaceholderNames(form.method).includes(item.prop.trim())) {
      return "OUT 参数 " + item.prop.trim() + " 未出现在调用语句中，请检查参数占位符";
    }
  }

  const placeholderPattern = /\$\{([^}]+)\}/g;
  let match: RegExpExecArray | null;
  while ((match = placeholderPattern.exec(form.method)) !== null) {
    if (!match[1].trim() || match[1] !== match[1].trim()) {
      return "调用语句中的参数占位符不能为空，也不能包含首尾空格";
    }
  }

  return undefined;
}
