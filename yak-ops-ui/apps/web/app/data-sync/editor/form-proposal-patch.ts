import type { AgentFormPatch } from "@/service/data-agent";

const ALLOWED_PATHS = [
  /^\\/source\\/(type|datasource-id|tables|scan\\.startup\\.mode)$/,
  /^\\/sink\\/(type|datasource-id)$/,
  /^\\/route\\/\\d+\\/(source-table|sink-table)$/,
  /^\\/pipeline\\/(execution\\.runtime-mode|parallelism)$/,
  /^\\/transform\\/\\d+\\/(projection|filter|primary-keys)$/,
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
