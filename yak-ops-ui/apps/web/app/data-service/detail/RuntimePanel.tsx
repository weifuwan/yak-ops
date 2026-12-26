import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, Button, Input, SectionCard, Switch, toast } from "@yak-ops/yak-ui";
import { useEffect, useState } from "react";
import { Link } from "react-router-dom";

import {
  getDataServiceRuntime,
  updateDataServiceRuntime,
  type DataServiceRuntimePolicyPayload,
} from "@/service/data-service";
import { formatApiTime } from "@/utils/time";

import {
  circuitStateLabel,
  formatCount,
  formatPercent,
  formatRatioPercent,
  metricsScopeLabel,
} from "../shared";

export function RuntimePanel({ apiId, scope }: { apiId: number; scope: string }) {
  const queryClient = useQueryClient();
  const [cacheEnabled, setCacheEnabled] = useState(false);
  const [cacheTtlSeconds, setCacheTtlSeconds] = useState("60");
  const [cacheMaxEntries, setCacheMaxEntries] = useState("200");
  const [circuitBreakerEnabled, setCircuitBreakerEnabled] = useState(true);
  const [failureThreshold, setFailureThreshold] = useState("5");
  const [recoverySeconds, setRecoverySeconds] = useState("30");
  const [saving, setSaving] = useState(false);

  const queryKey = ["data-service", scope, "runtime", apiId] as const;
  const query = useQuery({
    queryKey,
    queryFn: () => getDataServiceRuntime(apiId),
    retry: false,
  });

  useEffect(() => {
    const data = query.data;
    if (!data) return;
    setCacheEnabled(data.cacheEnabled);
    setCacheTtlSeconds(String(data.cacheTtlSeconds));
    setCacheMaxEntries(String(data.cacheMaxEntries));
    setCircuitBreakerEnabled(data.circuitBreakerEnabled);
    setFailureThreshold(String(data.failureThreshold));
    setRecoverySeconds(String(data.recoverySeconds));
  }, [query.data]);

  const save = async () => {
    const payload: DataServiceRuntimePolicyPayload = {
      cacheEnabled,
      cacheTtlSeconds: Number(cacheTtlSeconds),
      cacheMaxEntries: Number(cacheMaxEntries),
      circuitBreakerEnabled,
      failureThreshold: Number(failureThreshold),
      recoverySeconds: Number(recoverySeconds),
    };
    setSaving(true);
    try {
      await updateDataServiceRuntime(apiId, payload);
      toast.success("运行策略已更新");
      await Promise.all([
        queryClient.invalidateQueries({ queryKey }),
        queryClient.invalidateQueries({ queryKey: ["data-service", scope, "api", apiId] }),
      ]);
    } finally {
      setSaving(false);
    }
  };

  const data = query.data;
  return (
    <SectionCard title="运行状态与缓存熔断">
      {query.isError ? (
        <Alert className="mb-3">
          <span>
            运行状态加载失败，请确认数据服务运行实例已启动：{(query.error as Error)?.message || ""}
          </span>
        </Alert>
      ) : null}
      <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
        <div className="flex flex-col gap-3">
          <div className="flex items-center gap-3 text-xs">
            <Switch
              size="small"
              checked={cacheEnabled}
              onCheckedChange={(checked) => setCacheEnabled(Boolean(checked))}
            />
            <span>启用本机结果缓存</span>
          </div>
          <div className={`grid grid-cols-2 gap-2 ${cacheEnabled ? "" : "opacity-50"}`}>
            <label className="flex flex-col gap-1 text-xs">
              <span>缓存有效期（秒）</span>
              <Input
                size="small"
                variant="outlined"
                type="number"
                min={1}
                max={3600}
                disabled={!cacheEnabled}
                value={cacheTtlSeconds}
                onChange={(event) => setCacheTtlSeconds(event.target.value)}
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span>缓存最大条目</span>
              <Input
                size="small"
                variant="outlined"
                type="number"
                min={1}
                max={5000}
                disabled={!cacheEnabled}
                value={cacheMaxEntries}
                onChange={(event) => setCacheMaxEntries(event.target.value)}
              />
            </label>
          </div>
          <div className="flex items-center gap-3 text-xs">
            <Switch
              size="small"
              checked={circuitBreakerEnabled}
              onCheckedChange={(checked) => setCircuitBreakerEnabled(Boolean(checked))}
            />
            <span>启用熔断保护</span>
          </div>
          <div className={`grid grid-cols-2 gap-2 ${circuitBreakerEnabled ? "" : "opacity-50"}`}>
            <label className="flex flex-col gap-1 text-xs">
              <span>连续失败阈值</span>
              <Input
                size="small"
                variant="outlined"
                type="number"
                min={1}
                max={20}
                disabled={!circuitBreakerEnabled}
                value={failureThreshold}
                onChange={(event) => setFailureThreshold(event.target.value)}
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span>熔断恢复时间（秒）</span>
              <Input
                size="small"
                variant="outlined"
                type="number"
                min={1}
                max={300}
                disabled={!circuitBreakerEnabled}
                value={recoverySeconds}
                onChange={(event) => setRecoverySeconds(event.target.value)}
              />
            </label>
          </div>
          <div className="flex gap-2">
            <Button size="sm" variant="primary" isPending={saving} onClick={() => void save()}>
              保存策略
            </Button>
            <Link to={`/data-service/debug?apiId=${apiId}`}>
              <Button size="sm" variant="secondary">
                去调试
              </Button>
            </Link>
          </div>
        </div>
        <div className="grid grid-cols-2 gap-2 text-xs">
          <Metric label="总调用" value={formatCount(data?.totalCalls)} />
          <Metric
            label="成功率"
            title="成功率 = 成功调用 / 总调用（失败包含 4xx 与 5xx）"
            value={(data?.totalCalls ?? 0) > 0 ? formatPercent(data?.successRate) : "—"}
          />
          <Metric label="调用方错误（4xx）" value={formatCount(data?.clientErrorCalls)} />
          <Metric label="服务端失败（5xx）" value={formatCount(data?.serverFailureCalls)} />
          <Metric label="平均耗时" value={`${formatCount(data?.averageDurationMs)} ms`} />
          <Metric label="P95 耗时" value={`${formatCount(data?.p95DurationMs)} ms`} />
          <Metric label="熔断状态" value={circuitStateLabel(data?.circuitState)} />
          <Metric label="缓存条目" value={formatCount(data?.cacheEntries)} />
          <Metric label="缓存命中率" value={formatRatioPercent(data?.cacheHitRate)} />
          <Metric label="指标口径" value={metricsScopeLabel(data?.metricsScope)} />
          <Metric label="最近成功" value={formatApiTime(data?.lastSuccessAt)} />
          <Metric label="最近失败" value={formatApiTime(data?.lastFailureAt)} />
        </div>
      </div>
    </SectionCard>
  );
}

function Metric({
  label,
  value,
  title,
}: {
  label: string;
  value: string | number;
  title?: string;
}) {
  return (
    <div className="rounded border border-black/5 px-3 py-2" title={title}>
      <div className="text-black/45">{label}</div>
      <div className="mt-1 text-sm font-medium">{value}</div>
    </div>
  );
}
