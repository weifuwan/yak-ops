import { normalizeNodeLocalParams } from "../common/node-resource-params/adapter";
import type { NodeLocalParam } from "../common/node-resource-params/types";

export const GRPC_CREDENTIAL_TYPES = ["INSECURE", "TLS_DEFAULT"] as const;
export type GrpcCredentialType = (typeof GRPC_CREDENTIAL_TYPES)[number];

export const GRPC_CHECK_CONDITIONS = [
  "STATUS_CODE_DEFAULT",
  "STATUS_CODE_CUSTOM",
  "STATUS_CODE_DESCRIPTION_CONTAIN",
] as const;
export type GrpcCheckCondition = (typeof GRPC_CHECK_CONDITIONS)[number];

export const GRPC_STATUS_CODES = [
  "OK",
  "CANCELLED",
  "UNKNOWN",
  "INVALID_ARGUMENT",
  "DEADLINE_EXCEEDED",
  "NOT_FOUND",
  "ALREADY_EXISTS",
  "PERMISSION_DENIED",
  "RESOURCE_EXHAUSTED",
  "FAILED_PRECONDITION",
  "ABORTED",
  "OUT_OF_RANGE",
  "UNAUTHENTICATED",
  "INTERNAL",
  "UNAVAILABLE",
  "DATA_LOSS",
  "UNIMPLEMENTED",
] as const;

export type GrpcTaskForm = {
  url: string;
  channelCredentialType: GrpcCredentialType;
  grpcServiceDefinitionJSON: string;
  methodName: string;
  message: string;
  grpcCheckCondition: GrpcCheckCondition;
  condition: string;
  grpcConnectTimeoutMs: string;
  localParams: NodeLocalParam[];
};

export type GrpcTaskUpdateField = <K extends keyof GrpcTaskForm>(
  field: K,
  value: GrpcTaskForm[K],
) => void;

const DEFAULT_CONNECT_TIMEOUT_MS = 10_000;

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
  if (value === null || value === undefined) return "";
  if (typeof value === "string") return value;
  if (typeof value === "object") return JSON.stringify(value, null, 2);
  return String(value);
}

function isCredentialType(value: unknown): value is GrpcCredentialType {
  return GRPC_CREDENTIAL_TYPES.some((item) => item === value);
}

function isCheckCondition(value: unknown): value is GrpcCheckCondition {
  return GRPC_CHECK_CONDITIONS.some((item) => item === value);
}

export function parseGrpcTaskForm(value: unknown): GrpcTaskForm {
  const raw = readObject(value);
  const timeout = raw.grpcConnectTimeoutMs ?? raw.connectTimeoutMs;

  return {
    url: readString(raw.url),
    channelCredentialType: isCredentialType(raw.channelCredentialType)
      ? raw.channelCredentialType
      : "INSECURE",
    grpcServiceDefinitionJSON: readString(raw.grpcServiceDefinitionJSON),
    methodName: readString(raw.methodName),
    message: raw.message === null || raw.message === undefined
      ? "{}"
      : readString(raw.message),
    grpcCheckCondition: isCheckCondition(raw.grpcCheckCondition)
      ? raw.grpcCheckCondition
      : "STATUS_CODE_DEFAULT",
    condition: readString(raw.condition),
    grpcConnectTimeoutMs: timeout === null || timeout === undefined || timeout === ""
      ? String(DEFAULT_CONNECT_TIMEOUT_MS)
      : String(timeout),
    localParams: normalizeNodeLocalParams(raw.localParams),
  };
}

export function buildGrpcTaskParams(
  form: GrpcTaskForm,
  originalValue?: unknown,
): Record<string, unknown> {
  const original = readObject(originalValue);
  const timeout = Number(form.grpcConnectTimeoutMs);

  return {
    ...original,
    url: form.url.trim(),
    channelCredentialType: form.channelCredentialType,
    grpcServiceDefinitionJSON: form.grpcServiceDefinitionJSON,
    methodName: form.methodName.trim(),
    message: form.message,
    grpcCheckCondition: form.grpcCheckCondition,
    condition: form.grpcCheckCondition === "STATUS_CODE_CUSTOM"
      ? form.condition.trim()
      : "",
    grpcConnectTimeoutMs: Number.isFinite(timeout) ? timeout : form.grpcConnectTimeoutMs,
    localParams: form.localParams
      .filter((item) => item.prop.trim())
      .map((item) => ({
        ...item,
        prop: item.prop.trim(),
        value: item.value ?? "",
      })),
  };
}

function isJsonObject(value: string): boolean {
  try {
    const parsed: unknown = JSON.parse(value);
    return Boolean(parsed) && typeof parsed === "object" && !Array.isArray(parsed);
  } catch {
    return false;
  }
}

export function validateGrpcTaskForm(form: GrpcTaskForm): string | undefined {
  if (!form.url.trim()) return "请输入 gRPC 服务地址";
  if (!form.grpcServiceDefinitionJSON.trim()) return "请填写 Protobuf 服务定义 JSON";
  if (!isJsonObject(form.grpcServiceDefinitionJSON)) {
    return "Protobuf 服务定义不是有效的 JSON 对象";
  }

  const methodName = form.methodName.trim();
  const methodParts = methodName.split("/");
  if (methodParts.length !== 2 || !methodParts[0] || !methodParts[1]) {
    return "RPC 方法名格式应为 ServiceName/MethodName";
  }

  if (!form.message.trim() || !isJsonObject(form.message)) {
    return "请求消息必须是有效的 JSON 对象";
  }

  const timeout = Number(form.grpcConnectTimeoutMs);
  if (!Number.isSafeInteger(timeout) || timeout <= 0) {
    return "连接超时必须是大于 0 的整数，单位为毫秒";
  }

  if (
    form.grpcCheckCondition === "STATUS_CODE_CUSTOM" &&
    !GRPC_STATUS_CODES.some((code) => code === form.condition.trim())
  ) {
    return "请选择有效的 gRPC 状态码";
  }

  if (form.grpcCheckCondition === "STATUS_CODE_DESCRIPTION_CONTAIN") {
    return "当前后端尚未实现状态描述包含检查，请改用默认状态码或自定义状态码";
  }

  const names = form.localParams.map((item) => item.prop.trim()).filter(Boolean);
  if (new Set(names).size !== names.length) {
    return "本地参数名称不能重复";
  }
  if (form.localParams.some((item) => item.prop.trim() && item.direct === "OUT")) {
    return "gRPC 节点暂不支持自定义 OUT 参数，响应会自动写入节点 response 变量";
  }

  return undefined;
}
