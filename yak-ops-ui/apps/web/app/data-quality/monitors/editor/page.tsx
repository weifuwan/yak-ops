import { useQuery } from "@tanstack/react-query";
import { Alert, Skeleton } from "@yak-ops/yak-ui";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";

import { getQualityMonitor, getQualityRule, getQualityTable } from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { MonitorEditorForm } from "./monitor-editor-form";

export function DataQualityMonitorEditorPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [search] = useSearchParams();
  const scope = useQualityScope();
  const hasId = id !== undefined;
  const parsedId = hasId ? Number(id) : undefined;
  const validId = parsedId !== undefined && Number.isSafeInteger(parsedId) && parsedId > 0;

  const monitorQuery = useQuery({
    queryKey: qualityKeys.monitor(scope, validId ? parsedId : "new"),
    queryFn: ({ signal }) => getQualityMonitor(parsedId as number, signal),
    enabled: Boolean(scope && validId),
  });
  const tableId = validId
    ? monitorQuery.data?.dimensionTableId
    : search.get("dimensionTableId")?.trim() || undefined;
  const tableQuery = useQuery({
    queryKey: qualityKeys.table(scope, tableId ?? ""),
    queryFn: ({ signal }) => getQualityTable(tableId as string, signal),
    enabled: Boolean(scope && tableId),
  });
  const ruleId = Number(search.get("ruleId"));
  const withRule = !hasId && Number.isSafeInteger(ruleId) && ruleId > 0;
  const ruleQuery = useQuery({
    queryKey: qualityKeys.rule(scope, ruleId),
    queryFn: ({ signal }) => getQualityRule(ruleId, signal),
    enabled: Boolean(scope && tableId && withRule),
  });
  if (hasId && !validId) {
    return (
      <QualityPageShell title="编辑质量监控">
        <QualityLoadError
          message="监控编号无效"
          actionLabel="返回列表"
          onRetry={() => navigate("/data-quality/monitors")}
        />
      </QualityPageShell>
    );
  }
  if (validId && monitorQuery.isError) {
    return (
      <QualityPageShell title="编辑质量监控">
        <QualityLoadError
          message={
            monitorQuery.error instanceof Error ? monitorQuery.error.message : "监控加载失败"
          }
          onRetry={() => void monitorQuery.refetch()}
        />
      </QualityPageShell>
    );
  }
  if (validId && (monitorQuery.isPending || !monitorQuery.data)) {
    return (
      <QualityPageShell title="编辑质量监控">
        <div className="space-y-3">
          <Skeleton className="h-24 rounded-md" />
          <Skeleton className="h-56 rounded-md" />
        </div>
      </QualityPageShell>
    );
  }
  if (!tableId) {
    return (
      <QualityPageShell title="新建质量监控">
        <Alert className="flex flex-wrap items-center justify-between gap-3">
          <span>请先从按表配置选择已发布模型后再新建质量监控。</span>
          <Link
            to="/data-quality/tables"
            className="text-xs text-[var(--yak-color-primary)] hover:underline"
          >
            前往按表配置
          </Link>
        </Alert>
      </QualityPageShell>
    );
  }
  if (tableQuery.isError) {
    return (
      <QualityPageShell title={validId ? "编辑质量监控" : "新建质量监控"}>
        <QualityLoadError
          message={tableQuery.error instanceof Error ? tableQuery.error.message : "模型加载失败"}
          onRetry={() => void tableQuery.refetch()}
        />
      </QualityPageShell>
    );
  }
  if (tableQuery.isPending || !tableQuery.data) {
    return (
      <QualityPageShell title={validId ? "编辑质量监控" : "新建质量监控"}>
        <div className="space-y-3">
          <Skeleton className="h-24 rounded-md" />
          <Skeleton className="h-56 rounded-md" />
        </div>
      </QualityPageShell>
    );
  }
  if (withRule && (ruleQuery.isError || ruleQuery.data?.dimensionTableId !== tableId)) {
    return (
      <QualityPageShell title="新建质量监控">
        {ruleQuery.isPending ? (
          <Skeleton className="h-24" />
        ) : (
          <QualityLoadError
            message="规则加载失败或与模型不匹配"
            onRetry={() => void ruleQuery.refetch()}
          />
        )}
      </QualityPageShell>
    );
  }
  const monitor = validId ? monitorQuery.data : undefined;
  return (
    <QualityPageShell
      title={validId ? "编辑质量监控" : "新建质量监控"}
      description="配置质量规则与问题处理策略"
    >
      <MonitorEditorForm
        key={monitor?.id ?? `new:${tableId}:${ruleId}`}
        initialRule={withRule ? ruleQuery.data : undefined}
        monitor={monitor}
        table={tableQuery.data}
      />
    </QualityPageShell>
  );
}
