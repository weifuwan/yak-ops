import type {
  DataServiceFilterConfig,
  DataServiceMaskPolicy,
  DataServiceResponseMaskRule,
} from "@/service/data-service";

import { filterEngineLabel, maskPolicyLabel, maskTypeLabel } from "../shared";

export function FilterConfigSummary({
  config,
  policies,
}: {
  config?: DataServiceFilterConfig | null;
  policies?: DataServiceMaskPolicy[];
}) {
  const request = config?.request ?? [];
  const response = config?.response;
  const includeFields = response?.includeFields ?? [];
  const excludeFields = response?.excludeFields ?? [];
  const masks = response?.masks ?? [];
  const hasResponse = includeFields.length > 0 || excludeFields.length > 0 || masks.length > 0;

  if (request.length === 0 && !hasResponse) {
    return <span className="text-black/45">未配置</span>;
  }

  const describeMask = (mask: DataServiceResponseMaskRule) => {
    if (mask.policyId != null) {
      const policy = policies?.find((item) => item.id === mask.policyId);
      const label = policy ? maskPolicyLabel(policy) : `策略 #${mask.policyId}`;
      return `${mask.field}（${label}）`;
    }
    return `${mask.field}（${maskTypeLabel(mask.type)}${
      mask.type === "CUSTOM" && mask.pattern
        ? ` ${mask.pattern} → ${mask.replacement || "****"}`
        : ""
    }）`;
  };

  return (
    <div className="flex flex-col gap-1.5 text-xs">
      {request.length > 0 ? (
        <div className="flex flex-col gap-1">
          <span className="text-black/45">请求转换</span>
          {request.map((rule, index) => (
            <code
              key={`${rule.target}-${index}`}
              className="w-fit break-all rounded bg-black/[0.04] px-1.5 py-0.5 text-[11px]"
            >
              {rule.target} = [{filterEngineLabel(rule.engine)}] {rule.expression}
            </code>
          ))}
        </div>
      ) : null}
      {includeFields.length > 0 || excludeFields.length > 0 ? (
        <div>
          <span className="text-black/45">字段裁剪：</span>
          {includeFields.length > 0 ? `保留 ${includeFields.join(", ")}` : "保留全部字段"}
          {excludeFields.length > 0 ? `；排除 ${excludeFields.join(", ")}` : ""}
        </div>
      ) : null}
      {masks.length > 0 ? (
        <div>
          <span className="text-black/45">字段脱敏：</span>
          {masks.map(describeMask).join("、")}
        </div>
      ) : null}
    </div>
  );
}
