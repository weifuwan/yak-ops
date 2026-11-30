import { normalizeNodeLocalParams } from "../common/node-resource-params/adapter";
import type { NodeLocalParam } from "../common/node-resource-params/types";

export type RemoteShellTaskForm = {
  datasource: string;
  rawScript: string;
  localParams: NodeLocalParam[];
};

export type RemoteShellTaskUpdateField = <K extends keyof RemoteShellTaskForm>(
  field: K,
  value: RemoteShellTaskForm[K],
) => void;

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

export function parseRemoteShellTaskForm(value: unknown): RemoteShellTaskForm {
  const raw = readObject(value);
  return {
    datasource: readDatasourceText(raw.datasource),
    rawScript: readString(raw.rawScript),
    localParams: normalizeNodeLocalParams(raw.localParams),
  };
}

export function buildRemoteShellTaskParams(
  form: RemoteShellTaskForm,
  originalValue?: unknown,
): Record<string, unknown> {
  const original = readObject(originalValue);
  // RemoteShell resolves its SSH connection through datasource, not resourceList.
  delete original.resourceList;

  const datasource = Number(form.datasource);
  return {
    ...original,
    type: "SSH",
    datasource: Number.isSafeInteger(datasource) && datasource > 0 ? datasource : 0,
    rawScript: form.rawScript,
    localParams: form.localParams
      .filter((item) => item.prop.trim())
      .map((item) => ({
        ...item,
        prop: item.prop.trim(),
        value: item.direct === "OUT" ? "" : item.value ?? "",
        sensitive: item.direct === "OUT" ? false : item.sensitive,
      })),
  };
}

export function validateRemoteShellTaskForm(
  form: RemoteShellTaskForm,
): string | undefined {
  const datasource = Number(form.datasource);
  if (
    !Number.isSafeInteger(datasource) ||
    datasource <= 0 ||
    datasource > 2_147_483_647
  ) {
    return "请选择有效的 SSH 数据源";
  }

  if (!form.rawScript.trim()) return "请输入远程 Shell 脚本";

  const names = form.localParams.map((item) => item.prop.trim()).filter(Boolean);
  if (new Set(names).size !== names.length) {
    return "本地参数名称不能重复";
  }

  return undefined;
}
