import { formatApiTime } from "../../utils/time.ts";

export const AUTH_MODE_LABELS: Record<string, string> = {
  NONE: "无需鉴权",
  API_KEY: "API Key",
};

export const IP_ACCESS_MODE_LABELS: Record<string, string> = {
  NONE: "不限制",
  ALLOWLIST: "白名单",
  DENYLIST: "黑名单",
};

export const RULE_TYPE_LABELS: Record<string, string> = {
  ALLOWLIST: "白名单",
  DENYLIST: "黑名单",
};

export const VISIBILITY_LABELS: Record<string, string> = {
  PROJECT: "项目可见",
  PRIVATE: "仅负责人可见",
};

export const CALLER_TYPE_LABELS: Record<string, string> = {
  PUBLIC: "公网调用",
  CONSOLE: "控制台调试",
  API_KEY: "API Key",
};

export const CIRCUIT_STATE_LABELS: Record<string, string> = {
  DISABLED: "未启用",
  CLOSED: "正常",
  OPEN: "熔断中",
  HALF_OPEN: "恢复探测",
};

export const METRICS_SCOPE_LABELS: Record<string, string> = {
  CLUSTER_INVOCATION_LOCAL_RESILIENCE: "集群调用统计 + 本机缓存/熔断",
  LOCAL: "本机缓存与熔断",
};

export const PARAMETER_OPERATOR_LABELS: Record<string, string> = {
  EQ: "= 等于",
  NE: "≠ 不等于",
  GT: "> 大于",
  GE: "≥ 大于等于",
  LT: "< 小于",
  LE: "≤ 小于等于",
  LIKE: "LIKE 模糊匹配",
  IN: "IN 多值",
};

export const PARAMETER_LOCATION_LABELS: Record<string, string> = {
  QUERY: "Query 参数",
  BODY: "Body 参数",
};

export const ALERT_METRIC_LABELS: Record<string, string> = {
  FAILURE_RATE: "失败率",
  AVG_DURATION_MS: "平均耗时",
};

export const WEBHOOK_STATUS_LABELS: Record<string, string> = {
  SKIPPED: "未配置 Webhook",
  PENDING: "发送中",
  SENT: "已发送",
  FAILED: "发送失败",
};

export const FILTER_ENGINE_LABELS: Record<string, string> = {
  FUNCTION: "内置函数",
  SPEL: "SpEL 表达式",
};

export const MASK_TYPE_LABELS: Record<string, string> = {
  PHONE: "手机号",
  EMAIL: "邮箱",
  ID_CARD: "身份证号",
  NAME: "姓名",
  BANK_CARD: "银行卡号",
  CUSTOM: "正则/自定义",
};

export function filterEngineLabel(engine?: string | null): string {
  if (!engine) return FILTER_ENGINE_LABELS.FUNCTION;
  return FILTER_ENGINE_LABELS[engine] ?? engine;
}

export function maskTypeLabel(type?: string | null): string {
  if (!type) return "-";
  return MASK_TYPE_LABELS[type] ?? type;
}

export function maskPolicyLabel(
  policy?: {
    name?: string | null;
    maskType?: string | null;
  } | null,
): string {
  if (!policy?.name) return "";
  const typeLabel = maskTypeLabel(policy.maskType);
  return policy.name === typeLabel ? policy.name : `${policy.name} · ${typeLabel}`;
}

export function parseFieldList(raw: string): string[] {
  const result: string[] = [];
  const seen = new Set<string>();
  for (const part of raw.split(/[,，\n]/)) {
    const field = part.trim();
    if (!field || seen.has(field)) continue;
    seen.add(field);
    result.push(field);
  }
  return result;
}

export function parameterOperatorLabel(operator?: string | null): string {
  if (!operator) return PARAMETER_OPERATOR_LABELS.EQ;
  return PARAMETER_OPERATOR_LABELS[operator] ?? operator;
}

export function parameterLocationLabel(location?: string | null): string {
  if (!location) return PARAMETER_LOCATION_LABELS.QUERY;
  return PARAMETER_LOCATION_LABELS[location] ?? location;
}

export function alertMetricLabel(metric?: string | null): string {
  if (!metric) return "-";
  return ALERT_METRIC_LABELS[metric] ?? metric;
}

export function webhookStatusLabel(status?: string | null): string {
  if (!status) return "-";
  return WEBHOOK_STATUS_LABELS[status] ?? status;
}

export function alertThresholdText(metric?: string | null, value?: number | null): string {
  if (value == null) return "-";
  return metric === "FAILURE_RATE" ? `${value}%` : `${value} ms`;
}

const YAK_OPS_CONTEXT_PATH = "/yak-ops";

export function authModeLabel(mode?: string | null): string {
  if (!mode) return AUTH_MODE_LABELS.NONE;
  return AUTH_MODE_LABELS[mode] ?? mode;
}

export function visibilityLabel(visibility?: string | null): string {
  if (!visibility) return VISIBILITY_LABELS.PROJECT;
  return VISIBILITY_LABELS[visibility] ?? visibility;
}

export function callerTypeLabel(callerType?: string | null, apiKeyName?: string | null): string {
  if (apiKeyName) return apiKeyName;
  if (!callerType) return "-";
  return CALLER_TYPE_LABELS[callerType] ?? callerType;
}

export function circuitStateLabel(state?: string | null): string {
  if (!state) return "-";
  return CIRCUIT_STATE_LABELS[state] ?? state;
}

export function metricsScopeLabel(scope?: string | null): string {
  if (!scope) return "-";
  return METRICS_SCOPE_LABELS[scope] ?? scope;
}

export function formatPercent(value?: number | null, digits = 1): string {
  if (value == null || !Number.isFinite(value)) return "0%";
  const rounded = Number(value.toFixed(digits));
  return `${rounded}%`;
}

export function formatRatioPercent(value?: number | null, digits = 1): string {
  if (value == null || !Number.isFinite(value)) return "0%";
  return formatPercent(value * 100, digits);
}

export function formatCount(value?: number | null): string {
  return (value ?? 0).toLocaleString("zh-CN");
}

export function keyExpiryText(expiresAt?: string | null): string {
  return expiresAt ? formatApiTime(expiresAt) : "永不过期";
}

export function keyLastUsedText(lastUsedAt?: string | null): string {
  return lastUsedAt ? formatApiTime(lastUsedAt) : "从未使用";
}

export function buildRuntimeUrl(runtimePath: string, configuredBase?: string): string {
  const envBase = import.meta.env?.VITE_DATA_SERVICE_PUBLIC_BASE_URL?.trim();
  const fallbackBase = typeof window !== "undefined" ? window.location.origin : "";
  const base = (configuredBase ?? envBase ?? fallbackBase).replace(/\/+$/, "");
  const normalizedPath = runtimePath.startsWith("/") ? runtimePath : `/${runtimePath}`;
  const prefix = base.endsWith(YAK_OPS_CONTEXT_PATH) ? "" : YAK_OPS_CONTEXT_PATH;
  return `${base}${prefix}${normalizedPath}`;
}

export function buildCurlCommand(
  runtimeUrl: string,
  parameterNames: readonly string[] = [],
  authMode = "NONE",
  paginationEnabled = false,
): string {
  const query = parameterNames.map((name) => `${name}=<${name}>`);
  if (paginationEnabled) {
    query.push("pageNum=1", "pageSize=20");
  }
  const url = query.length > 0 ? `${runtimeUrl}?${query.join("&")}` : runtimeUrl;
  const lines = [`curl -X GET '${url}'`];
  if (authMode === "API_KEY") {
    lines.push("  -H 'X-API-Key: <YOUR_API_KEY>'");
  }
  return lines.join(" \\\n");
}

export function extractNamedParameters(sql: string): string[] {
  const names: string[] = [];
  const seen = new Set<string>();
  let singleQuote = false;
  let doubleQuote = false;
  let backtick = false;
  let lineComment = false;
  let blockComment = false;
  for (let index = 0; index < sql.length; index += 1) {
    const current = sql[index];
    const next = index + 1 < sql.length ? sql[index + 1] : "";
    if (lineComment) {
      if (current === "\n" || current === "\r") lineComment = false;
      continue;
    }
    if (blockComment) {
      if (current === "*" && next === "/") {
        blockComment = false;
        index += 1;
      }
      continue;
    }
    if (!singleQuote && !doubleQuote && !backtick) {
      if (current === "-" && next === "-") {
        lineComment = true;
        index += 1;
        continue;
      }
      if (current === "/" && next === "*") {
        blockComment = true;
        index += 1;
        continue;
      }
    }
    if (!doubleQuote && !backtick && current === "'") {
      if (singleQuote && next === "'") {
        index += 1;
        continue;
      }
      singleQuote = !singleQuote;
      continue;
    }
    if (!singleQuote && !backtick && current === '"') {
      doubleQuote = !doubleQuote;
      continue;
    }
    if (!singleQuote && !doubleQuote && current === "`") {
      backtick = !backtick;
      continue;
    }
    if (singleQuote || doubleQuote || backtick || current !== ":") continue;
    if (next === ":" || (index > 0 && sql[index - 1] === ":")) continue;
    if (!/[A-Za-z_]/.test(next)) continue;
    let end = index + 2;
    while (end < sql.length && /[A-Za-z0-9_]/.test(sql[end])) end += 1;
    const name = sql.slice(index + 1, end);
    if (!seen.has(name)) {
      seen.add(name);
      names.push(name);
    }
    index = end - 1;
  }
  if (isDynamicSql(sql)) {
    const foreachPattern = /<foreach\b[^>]*\bcollection\s*=\s*["']([A-Za-z_][A-Za-z0-9_]*)["']/gi;
    let match: RegExpExecArray | null;
    while ((match = foreachPattern.exec(sql))) {
      const name = match[1];
      if (!seen.has(name)) {
        seen.add(name);
        names.push(name);
      }
    }
  }
  return names;
}

export function isDynamicSql(sql: string): boolean {
  return /<\/?(?:if|choose|when|otherwise|where|trim|foreach)\b/i.test(sql);
}

export function extractSelectFields(sql: string): string[] {
  if (!sql?.trim()) return [];
  const words: Array<{ word: string; start: number; end: number }> = [];
  let depth = 0;
  let singleQuote = false;
  let doubleQuote = false;
  let backtick = false;
  let lineComment = false;
  let blockComment = false;
  for (let index = 0; index < sql.length; index += 1) {
    const current = sql[index];
    const next = index + 1 < sql.length ? sql[index + 1] : "";
    if (lineComment) {
      if (current === "\n" || current === "\r") lineComment = false;
      continue;
    }
    if (blockComment) {
      if (current === "*" && next === "/") {
        blockComment = false;
        index += 1;
      }
      continue;
    }
    if (!singleQuote && !doubleQuote && !backtick) {
      if (current === "-" && next === "-") {
        lineComment = true;
        index += 1;
        continue;
      }
      if (current === "/" && next === "*") {
        blockComment = true;
        index += 1;
        continue;
      }
    }
    if (!doubleQuote && !backtick && current === "'") {
      if (singleQuote && next === "'") {
        index += 1;
        continue;
      }
      singleQuote = !singleQuote;
      continue;
    }
    if (!singleQuote && !backtick && current === '"') {
      doubleQuote = !doubleQuote;
      continue;
    }
    if (!singleQuote && !doubleQuote && current === "`") {
      backtick = !backtick;
      continue;
    }
    if (singleQuote || doubleQuote || backtick) continue;
    if (current === "(") {
      depth += 1;
      continue;
    }
    if (current === ")") {
      depth = Math.max(0, depth - 1);
      continue;
    }
    if (depth > 0) continue;
    if (/[A-Za-z_]/.test(current)) {
      let end = index + 1;
      while (end < sql.length && /[A-Za-z0-9_$]/.test(sql[end])) end += 1;
      words.push({ word: sql.slice(index, end).toLowerCase(), start: index, end });
      index = end - 1;
    }
  }
  const selectIndex = words.findIndex((item) => item.word === "select");
  if (selectIndex < 0) return [];
  const fromWord = words.slice(selectIndex + 1).find((item) => item.word === "from");
  if (!fromWord) return [];
  const selectList = sql.slice(words[selectIndex].end, fromWord.start).trim();
  const cleaned = selectList.replace(/^(?:distinct|all)\s+/i, "");
  const fields: string[] = [];
  const seen = new Set<string>();
  for (const rawPart of splitTopLevelComma(cleaned)) {
    const part = rawPart.trim();
    if (!part || part === "*" || part.endsWith(".*")) continue;
    let name: string | null = null;
    const aliasMatch = part.match(/\s+as\s+(`[^`]+`|"[^"]+"|\[[^\]]+\]|[A-Za-z_][A-Za-z0-9_$]*)$/i);
    if (aliasMatch) {
      name = unquoteSqlIdentifier(aliasMatch[1]);
    } else if (
      /^(?:`[^`]+`|"[^"]+"|\[[^\]]+\]|[A-Za-z_][A-Za-z0-9_$]*)(?:\.(?:`[^`]+`|"[^"]+"|\[[^\]]+\]|[A-Za-z_][A-Za-z0-9_$]*))*$/.test(
        part,
      )
    ) {
      const segments = part.split(".");
      name = unquoteSqlIdentifier(segments[segments.length - 1]);
    } else {
      const implicitMatch = part.match(/\s+(`[^`]+`|"[^"]+"|\[[^\]]+\]|[A-Za-z_][A-Za-z0-9_$]*)$/);
      const prefix = implicitMatch ? part.slice(0, implicitMatch.index).trim() : "";
      if (implicitMatch && prefix && !/[+\-*/%<>=|&]$/.test(prefix) && !prefix.endsWith("(")) {
        name = unquoteSqlIdentifier(implicitMatch[1]);
      }
    }
    if (name && !name.includes("*") && !seen.has(name)) {
      seen.add(name);
      fields.push(name);
    }
  }
  return fields;
}

function unquoteSqlIdentifier(raw: string): string {
  const value = raw.trim();
  if (
    (value.startsWith("`") && value.endsWith("`")) ||
    (value.startsWith('"') && value.endsWith('"')) ||
    (value.startsWith("[") && value.endsWith("]"))
  ) {
    return value.slice(1, -1);
  }
  return value;
}

function splitTopLevelComma(value: string): string[] {
  const parts: string[] = [];
  let start = 0;
  let depth = 0;
  let singleQuote = false;
  let doubleQuote = false;
  let backtick = false;
  for (let index = 0; index < value.length; index += 1) {
    const current = value[index];
    const next = index + 1 < value.length ? value[index + 1] : "";
    if (!doubleQuote && !backtick && current === "'") {
      if (singleQuote && next === "'") {
        index += 1;
        continue;
      }
      singleQuote = !singleQuote;
      continue;
    }
    if (!singleQuote && !backtick && current === '"') {
      doubleQuote = !doubleQuote;
      continue;
    }
    if (!singleQuote && !doubleQuote && current === "`") {
      backtick = !backtick;
      continue;
    }
    if (singleQuote || doubleQuote || backtick) continue;
    if (current === "(") depth += 1;
    else if (current === ")") depth = Math.max(0, depth - 1);
    else if (current === "," && depth === 0) {
      parts.push(value.slice(start, index));
      start = index + 1;
    }
  }
  parts.push(value.slice(start));
  return parts;
}

export interface ApiExampleParameter {
  name: string;
  type?: string | null;
  example?: string | null;
  description?: string | null;
}

export function sampleParameterValue(type?: string | null, example?: string | null): string {
  if (example && example.trim()) return example.trim();
  switch ((type ?? "STRING").toUpperCase()) {
    case "INTEGER":
    case "NUMBER":
      return "1";
    case "BOOLEAN":
      return "true";
    case "DATE":
      return "2026-01-01";
    case "DATETIME":
      return "2026-01-01 00:00:00";
    default:
      return "value";
  }
}

export function buildExampleUrl(
  runtimePath: string,
  parameters: readonly ApiExampleParameter[],
  configuredBase?: string,
): string {
  const url = buildRuntimeUrl(runtimePath, configuredBase);
  const query = parameters
    .map(
      (parameter) =>
        `${encodeURIComponent(parameter.name)}=${encodeURIComponent(
          sampleParameterValue(parameter.type, parameter.example),
        )}`,
    )
    .join("&");
  return query ? `${url}?${query}` : url;
}

export function buildCodeSnippets(
  url: string,
  authMode = "NONE",
): { curl: string; javascript: string; python: string } {
  const hasApiKey = authMode === "API_KEY";
  const curl = [
    `curl -X GET '${url}'`,
    ...(hasApiKey ? ["  -H 'X-API-Key: <YOUR_API_KEY>'"] : []),
  ].join(" \\\n");
  const javascript = hasApiKey
    ? `const response = await fetch("${url}", {\n` +
      `  headers: { "X-API-Key": "<YOUR_API_KEY>" },\n` +
      `});\n` +
      `const data = await response.json();\n` +
      `console.log(data);`
    : `const response = await fetch("${url}");\n` +
      `const data = await response.json();\n` +
      `console.log(data);`;
  const python = hasApiKey
    ? `import requests\n\n` +
      `response = requests.get(\n` +
      `    "${url}",\n` +
      `    headers={"X-API-Key": "<YOUR_API_KEY>"},\n` +
      `    timeout=30,\n` +
      `)\n` +
      `response.raise_for_status()\n` +
      `print(response.json())`
    : `import requests\n\n` +
      `response = requests.get("${url}", timeout=30)\n` +
      `response.raise_for_status()\n` +
      `print(response.json())`;
  return { curl, javascript, python };
}

export function buildPostmanCollection(
  name: string,
  description: string | null | undefined,
  urlString: string,
  parameters: readonly ApiExampleParameter[],
  authMode = "NONE",
): Record<string, unknown> {
  const parsed = new URL(urlString);
  const headers =
    authMode === "API_KEY" ? [{ key: "X-API-Key", value: "<YOUR_API_KEY>", type: "text" }] : [];
  return {
    info: {
      name,
      description: description ?? "Yak Ops Data Service",
      schema: "https://schema.getpostman.com/json/collection/v2.1.0/collection.json",
    },
    item: [
      {
        name,
        request: {
          method: "GET",
          header: headers,
          url: {
            raw: urlString,
            protocol: parsed.protocol.replace(":", ""),
            host: parsed.hostname.split("."),
            port: parsed.port || undefined,
            path: parsed.pathname.split("/").filter(Boolean),
            query: parameters.map((parameter) => ({
              key: parameter.name,
              value: sampleParameterValue(parameter.type, parameter.example),
              description: parameter.description ?? undefined,
            })),
          },
        },
        response: [],
      },
    ],
  };
}
