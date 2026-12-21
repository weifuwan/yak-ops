import { useQuery } from "@tanstack/react-query";
import { Alert, Button, Skeleton } from "@yak-ops/yak-ui";
import { useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";

import {
  getQualityMonitor,
  getQualityTable,
  listAllQualityTables,
  type DataQualityMonitor,
} from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { QualityLoadError } from "../../components/quality-page-state";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { MonitorEditorForm } from "./monitor-editor-form";
import { createMonitorDraft, monitorToDraft, type MonitorDraft } from "./model";

function EditorContent({
  monitor,
  initialTableId,
}: {
  monitor?: DataQualityMonitor;
  initialTableId: string;
}) {
  const scope = useQualityScope();
  const navigate = useNavigate();
  const pageTitle = monitor ? "编辑质量监控" : "新建质量监控";
  const backPath = monitor ? `/data-quality/monitors/${monitor.id}` : "/data-quality/monitors";
  const [selectedTableId, setSelectedTableId] = useState(initialTableId);
  const tablesQuery = useQuery({
    queryKey: [...qualityKeys.tables(scope), "editor-options"],
    queryFn: ({ signal }) => listAllQualityTables(signal),
    enabled: Boolean(scope),
  });
  const tableQuery = useQuery({
    queryKey: qualityKeys.table(scope, selectedTableId),
    queryFn: ({ signal }) => getQualityTable(selectedTableId, signal),
    enabled: Boolean(scope && selectedTableId),
  });
  const tables = tablesQuery.data ?? [];
  const selectedTable = tableQuery.data;
  const fields = selectedTable?.fields ?? [];
  const initialDraft: MonitorDraft = monitor
    ? monitorToDraft(monitor)
    : createMonitorDraft(initialTableId || undefined);

  const backButton = (
    <Button size="sm" variant="secondary" onClick={() => navigate(backPath)}>
      返回
    </Button>
  );
  if (tablesQuery.isError) {
    return (
      <QualityPageShell title={pageTitle} extra={backButton}>
        <QualityLoadError
          message={
            tablesQuery.error instanceof Error ? tablesQuery.error.message : "模型表加载失败"
          }
          onRetry={() => void tablesQuery.refetch()}
        />
      </QualityPageShell>
    );
  }
  if (tablesQuery.isPending) {
    return (
      <QualityPageShell title={pageTitle} extra={backButton}>
        <div className="space-y-3">
          <Skeleton className="h-24 rounded-md" />
          <Skeleton className="h-48 rounded-md" />
        </div>
      </QualityPageShell>
    );
  }
  if (tables.length === 0) {
    return (
      <QualityPageShell title={pageTitle} extra={backButton}>
        <Alert className="flex flex-wrap items-center justify-between gap-3">
          <span>当前项目暂无已发布的模型，请先在维度建模中完成发布后再创建质量监控。</span>
          <Link
            to="/data-quality/tables"
            className="text-sm text-[var(--yak-color-primary)] hover:underline"
          >
            查看已发布模型
          </Link>
        </Alert>
      </QualityPageShell>
    );
  }
  return (
    <MonitorEditorForm
      key={monitor?.id ?? `new:${initialTableId}`}
      initialDraft={initialDraft}
      monitorId={monitor?.id}
      expectedRevision={monitor?.revision}
      tables={tables}
      fields={fields}
      selectedTable={selectedTable}
      tableLoading={Boolean(selectedTableId) && tableQuery.isPending}
      tableError={Boolean(selectedTableId) && tableQuery.isError}
      onRetryTable={() => void tableQuery.refetch()}
      onTableSelected={setSelectedTableId}
    />
  );
}

export function DataQualityMonitorEditorPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [search] = useSearchParams();
  const scope = useQualityScope();
  const hasId = id !== undefined;
  const parsedMonitorId = hasId ? Number(id) : undefined;
  const validMonitorId =
    parsedMonitorId !== undefined && Number.isSafeInteger(parsedMonitorId) && parsedMonitorId > 0;
  const monitorQuery = useQuery({
    queryKey: qualityKeys.monitor(scope, validMonitorId ? parsedMonitorId : "new"),
    queryFn: ({ signal }) => getQualityMonitor(parsedMonitorId as number, signal),
    enabled: Boolean(scope && validMonitorId),
  });
  const parseTableId = search.get("dimensionTableId")?.trim() ?? "";

  if (hasId && !validMonitorId) {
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

  if (validMonitorId) {
    if (monitorQuery.isError) {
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
    if (monitorQuery.isPending || !monitorQuery.data) {
      return (
        <QualityPageShell title="编辑质量监控">
          <div className="space-y-3">
            <Skeleton className="h-24 rounded-md" />
            <Skeleton className="h-48 rounded-md" />
          </div>
        </QualityPageShell>
      );
    }
    if (monitorQuery.data.enabled) {
      return (
        <QualityPageShell title="编辑质量监控">
          <Alert className="flex flex-wrap items-center justify-between gap-3">
            <span>监控已启用，需要先停用后才能修改配置。</span>
            <Link
              to={`/data-quality/monitors/${monitorQuery.data.id}`}
              className="text-sm text-[var(--yak-color-primary)] hover:underline"
            >
              返回监控详情
            </Link>
          </Alert>
          <div className="mt-3">
            <Button
              size="sm"
              variant="secondary"
              onClick={() => navigate(`/data-quality/monitors/${monitorQuery.data.id}`)}
            >
              返回
            </Button>
          </div>
        </QualityPageShell>
      );
    }
    return (
      <EditorContent
        monitor={monitorQuery.data}
        initialTableId={monitorQuery.data.dimensionTableId}
      />
    );
  }

  return <EditorContent initialTableId={parseTableId} />;
}
