import type { AgentFormPatch } from "@/service/data-agent";

const ALLOWED_PATHS = [
  /^\/source\/(type|datasource-id|tables|scan\.startup\.mode)$/,
  /^\/sink\/(type|datasource-id)$/,
  /^\/route\/\d+\/(source-table|sink-table)$/,
  /^\/pipeline\/(execution\.runtime-mode|parallelism)$/,
  /^\/transform\/\d+\/(projection|filter|primary-keys)$/,
];

function isAllowedPath(path: string) {
  return ALLOWED_PATHS.some((pattern) => pattern.test(path));
}

function decodePointer(path: string): string[] {
  if (!path.startsWith("/") || path.length > 512) throw new Error("修改建议包含无效字段路径");
  const segments = path.slice(1).split("/").map((part) => part.replace(/~1/g, "/").replace(/~0/g, "~"));
  if (segments.some((part) => !part || part === "__proto__" || part === "prototype" || part === "constructor")) {
    throw new Error("修改建议包含不允许的字段路径");
  }
  return segments;
}

export function sanitizeFormProposalDefinition<T>(source: T): T {
  const result = structuredClone(source) as Record<string, unknown>;
  for (const key of ["source", "sink"]) {
    const config = result[key];
    if (config && typeof config === "object" && !Array.isArray(config)) {
      delete (config as Record<string, unknown>).password;
    }
  }
  return result as T;
}

export function mergeFormProposalDefinition<T>(current: T, snapshot: unknown): T {
  const merge = (base: unknown, incoming: unknown): unknown => {
    if (Array.isArray(incoming)) {
      const existing = Array.isArray(base) ? base : [];
      return incoming.map((item, index) => merge(existing[index], item));
    }
    if (incoming && typeof incoming === "object") {
      const existing = base && typeof base === "object" && !Array.isArray(base)
        ? base as Record<string, unknown>
        : {};
      const next: Record<string, unknown> = { ...existing };
      for (const [key, value] of Object.entries(incoming as Record<string, unknown>)) {
        if (key === "password") continue;
        next[key] = merge(existing[key], value);
      }
      return next;
    }
    return incoming;
  };
  return merge(current, snapshot) as T;
}

export function captureFormProposalSnapshot(source: unknown): Record<string, unknown> {
  const paths = [
    "/source/type",
    "/source/datasource-id",
    "/source/tables",
    "/source/scan.startup.mode",
    "/sink/type",
    "/sink/datasource-id",
    "/pipeline/execution.runtime-mode",
    "/pipeline/parallelism",
  ];
  const root = source as Record<string, unknown>;
  if (Array.isArray(root.route)) {
    root.route.forEach((_item, index) => {
      paths.push("/route/" + index + "/source-table", "/route/" + index + "/sink-table");
    });
  }
  if (Array.isArray(root.transform)) {
    root.transform.forEach((_item, index) => {
      paths.push(
        "/transform/" + index + "/projection",
        "/transform/" + index + "/filter",
        "/transform/" + index + "/primary-keys",
      );
    });
  }

  const values: Record<string, unknown> = {};
  for (const path of paths) {
    if (!isAllowedPath(path)) continue;
    let current: unknown = source;
    for (const segment of decodePointer(path)) {
      if (Array.isArray(current)) {
        current = /^\d+$/.test(segment) ? current[Number(segment)] : undefined;
      } else if (current && typeof current === "object") {
        current = (current as Record<string, unknown>)[segment];
      } else {
        current = undefined;
      }
      if (typeof current === "undefined") break;
    }
    if (typeof current !== "undefined") values[path] = current;
  }
  return values;
}

export function applyFormProposalPatch<T>(source: T, patches: AgentFormPatch[]): T {
  if (!Array.isArray(patches) || patches.length === 0 || patches.length > 100) {
    throw new Error("修改建议为空或超出允许的字段数量");
  }
  const result = structuredClone(source) as unknown;

  for (const patch of patches) {
    if (!isAllowedPath(patch.path)) throw new Error("修改建议包含未授权字段：" + patch.path);
    const segments = decodePointer(patch.path);
    let target = result as Record<string, unknown> | unknown[];
    for (let index = 0; index < segments.length - 1; index += 1) {
      const segment = segments[index];
      if (Array.isArray(target)) {
        if (!/^\d+$/.test(segment) || Number(segment) >= target.length) {
          throw new Error("修改建议引用了不存在的配置项：" + patch.path);
        }
        target = target[Number(segment)] as Record<string, unknown> | unknown[];
      } else {
        if (!Object.prototype.hasOwnProperty.call(target, segment)) {
          throw new Error("修改建议引用了不存在的配置项：" + patch.path);
        }
        target = target[segment] as Record<string, unknown> | unknown[];
      }
      if (!target || typeof target !== "object") throw new Error("修改建议路径不是有效对象：" + patch.path);
    }

    const last = segments[segments.length - 1];
    if (Array.isArray(target)) {
      if (!/^\d+$/.test(last) || Number(last) >= target.length) {
        throw new Error("修改建议引用了不存在的配置项：" + patch.path);
      }
      target[Number(last)] = patch.value;
    } else {
      if (!Object.prototype.hasOwnProperty.call(target, last)) {
        throw new Error("修改建议引用了不存在的配置项：" + patch.path);
      }
      target[last] = patch.value;
    }
  }

  return result as T;
}
