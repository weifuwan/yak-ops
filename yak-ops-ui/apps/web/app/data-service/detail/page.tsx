import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Modal,
  PageHeader,
  SectionCard,
  Table,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { useEffect, useState, type ReactNode } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  getDataService,
  listDataServiceLogs,
  listDataServiceMaskPolicies,
  setDataServiceEnabled,
  type DataServiceInvocationRecord,
} from "@/service/data-service";

import { CopyButton } from "../components/copy-button";
import { FilterConfigSummary } from "../components/filter-summary";
import {
  authModeLabel,
  buildCurlCommand,
  buildRuntimeUrl,
  callerTypeLabel,
  formatCount,
  visibilityLabel,
} from "../shared";
import { useDataSources } from "../use-data-sources";
import { AccessPanel } from "./AccessPanel";
import { AlertPanel } from "./AlertPanel";
import { DocumentationPanel } from "./DocumentationPanel";
import { RuntimePanel } from "./RuntimePanel";
import { RuntimeTrendPanel } from "./RuntimeTrendPanel";
import { VersionsPanel } from "./VersionsPanel";

export function DataServiceDetailPage() {
  const params = useParams<{ id: string }>();
  const id = Number(params.id);
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const { names: dataSourceNames } = useDataSources(scope);
  const [pendingOffline, setPendingOffline] = useState(false);
  const [changingEnabled, setChangingEnabled] = useState(false);

  const apiQuery = useQuery({
    queryKey: ["data-service", scope, "api", id],
    queryFn: ({ signal }) => getDataService(id, signal),
    enabled: Boolean(scope && Number.isSafeInteger(id) && id > 0),
  });
  const logsQuery = useQuery({
    queryKey: ["data-service", scope, "logs", id],
    queryFn: ({ signal }) => listDataServiceLogs(id, { limit: 20 }, signal),
    enabled: Boolean(scope && Number.isSafeInteger(id) && id > 0),
  });
  const maskPoliciesQuery = useQuery({
    queryKey: ["data-service", scope, "mask-policies"],
    queryFn: ({ signal }) => listDataServiceMaskPolicies(signal),
    enabled: Boolean(scope),
  });

  const api = apiQuery.data;
  const { hash } = useLocation();
  useEffect(() => {
    if (api && (hash === "#ds-docs" || hash === "#ds-versions")) {
      document.getElementById(hash.slice(1))?.scrollIntoView({ block: "start" });
    }
  }, [api?.id, hash]);
  const changeEnabled = async (enabled: boolean) => {
    if (!api) return;
    setChangingEnabled(true);
    try {
      await setDataServiceEnabled(api.id, enabled);
      toast.success(enabled ? "API 已重新上线" : "API 已下线");
      await queryClient.invalidateQueries({ queryKey: ["data-service", scope] });
    } finally {
      setChangingEnabled(false);
    }
  };
  const sections = [
    { id: "ds-config", label: "服务配置" },
    { id: "ds-versions", label: "版本发布" },
    { id: "ds-docs", label: "接口文档" },
    { id: "ds-access", label: "访问控制" },
    { id: "ds-runtime", label: "运行监控" },
    { id: "ds-alerts", label: "告警" },
    { id: "ds-logs", label: "调用记录" },
  ];
  const runtimeUrl = api ? buildRuntimeUrl(api.runtimePath) : "";
  const curlCommand = api
    ? buildCurlCommand(runtimeUrl, api.parameterNames, api.authMode, api.paginationEnabled)
    : "";

  const logColumns: TableColumns<DataServiceInvocationRecord> = [
    { key: "time", title: "时间", width: 170, render: (_v, r) => r.createTime || "-" },
    {
      key: "caller",
      title: "调用方",
      width: 140,
      render: (_v, r) => callerTypeLabel(r.callerType, r.apiKeyName),
    },
    {
      key: "status",
      title: "结果",
      width: 90,
      render: (_v, r) => (
        <Badge tone={r.success ? "success" : "danger"}>{r.success ? "成功" : "失败"}</Badge>
      ),
    },
    {
      key: "duration",
      title: "耗时",
      width: 90,
      align: "right",
      render: (_v, r) => `${formatCount(r.durationMs)} ms`,
    },
    {
      key: "rows",
      title: "行数",
      width: 70,
      align: "right",
      render: (_v, r) => formatCount(r.rowCount),
    },
    {
      key: "params",
      title: "参数",
      minWidth: 220,
      render: (_v, r) => (
        <span className="block truncate font-mono text-xs">{r.paramsJson || "-"}</span>
      ),
    },
  ];

  if (apiQuery.isPending) {
    return <div className="p-6 text-sm text-black/50">加载中...</div>;
  }
  if (apiQuery.isError || !api) {
    return (
      <div className="flex flex-col gap-3 p-6">
        <div className="text-sm text-red-600">API 加载失败</div>
        <Button size="sm" variant="secondary" onClick={() => navigate("/data-service")}>
          返回列表
        </Button>
      </div>
    );
  }

  const dataSourceName = dataSourceNames.get(api.dataSourceId);
  const dataSourceLabel = dataSourceName
    ? `${dataSourceName}（#${api.dataSourceId}）`
    : `数据源 #${api.dataSourceId}`;

  return (
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader
        title={
          <span className="flex flex-wrap items-center gap-2">
            {api.name}
            <Badge tone={api.enabled ? "success" : api.publishedVersionNo ? "warning" : "neutral"}>
              {api.enabled ? "运行中" : api.publishedVersionNo ? "已下线" : "草稿未发布"}
            </Badge>
            {api.draftDirty ? <Badge tone="warning">有未发布修改</Badge> : null}
            <Badge tone="neutral">{authModeLabel(api.authMode)}</Badge>
            {api.visibility === "PRIVATE" ? (
              <Badge tone="warning">{visibilityLabel(api.visibility)}</Badge>
            ) : null}
          </span>
        }
        description={api.description || api.path}
        bordered
        className="px-6 max-md:px-4"
        extra={
          <>
            <Button size="sm" variant="secondary" onClick={() => navigate("/data-service")}>
              返回列表
            </Button>
            <CopyButton text={runtimeUrl} label="复制地址" successMessage="调用地址已复制" />
            {api.enabled ? (
              <Button size="sm" variant="secondary" onClick={() => setPendingOffline(true)}>
                下线
              </Button>
            ) : api.publishedVersionNo ? (
              <Button
                size="sm"
                variant="secondary"
                isPending={changingEnabled}
                onClick={() => void changeEnabled(true)}
              >
                重新上线
              </Button>
            ) : null}
            <Button
              size="sm"
              variant="secondary"
              isDisabled={api.enabled}
              title={api.enabled ? "请先下线后再编辑" : undefined}
              onClick={() => navigate(`/data-service/${api.id}/edit`)}
            >
              {api.enabled ? "下线后编辑" : "编辑"}
            </Button>
            <Link to={`/data-service/debug?apiId=${api.id}`}>
              <Button size="sm" variant="primary">
                API 测试
              </Button>
            </Link>
          </>
        }
      />
      <div className="sticky top-0 z-10 flex flex-wrap items-center gap-1 border-b border-black/5 bg-white/95 px-6 py-1.5 backdrop-blur max-md:px-4">
        {sections.map((section) => (
          <button
            key={section.id}
            type="button"
            className="cursor-pointer rounded px-2 py-1 text-xs text-black/55 transition-colors hover:bg-black/5 hover:text-black"
            onClick={() =>
              document
                .getElementById(section.id)
                ?.scrollIntoView({ behavior: "smooth", block: "start" })
            }
          >
            {section.label}
          </button>
        ))}
      </div>
      <div className="flex flex-col gap-4 p-6 max-md:p-4">
        <div id="ds-config" className="scroll-mt-16">
          <SectionCard title="服务配置">
            <div className="grid grid-cols-1 gap-3 text-xs md:grid-cols-2">
              <Field label="路径" value={api.path} mono />
              <Field
                label={api.draftDirty ? "调用地址（草稿路径）" : "外部调用地址"}
                value={<span className="break-all font-mono">{runtimeUrl}</span>}
                action={
                  <CopyButton
                    text={runtimeUrl}
                    isIconOnly
                    title="复制调用地址"
                    successMessage="调用地址已复制"
                  />
                }
              />
              <Field label="数据源" value={dataSourceLabel} />
              <Field label="鉴权模式" value={authModeLabel(api.authMode)} />
              <Field label="目录" value={api.directory || "未分组"} />
              <Field
                label="标签"
                value={
                  api.tags && api.tags.length > 0 ? (
                    <span className="flex flex-wrap gap-1">
                      {api.tags.map((tag) => (
                        <Badge key={tag} tone="neutral">
                          {tag}
                        </Badge>
                      ))}
                    </span>
                  ) : (
                    "-"
                  )
                }
              />
              <Field label="负责人" value={api.owner || "未指定"} />
              <Field
                label="可见范围"
                value={
                  <Badge tone={api.visibility === "PRIVATE" ? "warning" : "neutral"}>
                    {visibilityLabel(api.visibility)}
                  </Badge>
                }
              />
              <Field
                label="过滤器"
                value={
                  <FilterConfigSummary
                    config={api.filterConfig}
                    policies={maskPoliciesQuery.data}
                  />
                }
              />
              <Field label="最大返回行数" value={formatCount(api.maxRows)} />
              <Field label="超时时间" value={`${formatCount(api.timeoutSeconds)} 秒`} />
              <Field
                label="分页"
                value={
                  api.paginationEnabled ? "已开启（pageNum / pageSize / returnTotalNum）" : "未开启"
                }
              />
              <Field
                label="命名参数"
                value={api.parameterNames.length ? api.parameterNames.join(", ") : "-"}
                mono
              />
            </div>
            <pre className="mt-3 max-h-60 overflow-auto rounded bg-black/5 p-3 text-xs">
              {api.sql}
            </pre>
            <div className="mt-3 rounded border border-black/5 bg-black/[0.02] p-3">
              <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
                <span className="text-xs font-medium">cURL 调用示例</span>
                <CopyButton text={curlCommand} label="复制 cURL" successMessage="cURL 已复制" />
              </div>
              <pre className="overflow-auto whitespace-pre-wrap break-all text-xs">
                {curlCommand}
              </pre>
            </div>
          </SectionCard>
        </div>

        <div id="ds-versions" className="scroll-mt-16">
          <VersionsPanel api={api} scope={scope} maskPolicies={maskPoliciesQuery.data} />
        </div>
        <div id="ds-docs" className="scroll-mt-16">
          <DocumentationPanel apiId={api.id} scope={scope} maskPolicies={maskPoliciesQuery.data} />
        </div>
        <div id="ds-access" className="scroll-mt-16">
          <AccessPanel api={api} scope={scope} />
        </div>
        <div id="ds-runtime" className="scroll-mt-16">
          <RuntimePanel apiId={api.id} scope={scope} />
          <RuntimeTrendPanel apiId={api.id} scope={scope} />
        </div>
        <div id="ds-alerts" className="scroll-mt-16">
          <AlertPanel apiId={api.id} scope={scope} />
        </div>

        <div id="ds-logs" className="scroll-mt-16">
          <SectionCard title="最近调用">
            <div className="mb-2 flex justify-end">
              <Link to={`/data-service/logs?apiId=${api.id}`}>
                <Button size="sm" variant="secondary">
                  查看全部调用记录
                </Button>
              </Link>
            </div>
            <Table
              columns={logColumns}
              dataSource={logsQuery.data ?? []}
              rowKey="id"
              loading={logsQuery.isPending}
              bordered
              pagination={false}
              emptyText="暂无调用记录"
            />
          </SectionCard>
        </div>
      </div>
      <Modal
        open={pendingOffline}
        onClose={() => setPendingOffline(false)}
        title="下线 API"
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setPendingOffline(false)}>
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              isPending={changingEnabled}
              onClick={() => {
                setPendingOffline(false);
                void changeEnabled(false);
              }}
            >
              确认下线
            </Button>
          </div>
        }
      >
        <p className="text-sm">
          下线「{api.name}」后线上调用将立即中断，调用方会收到 404，历史调用记录不受影响。
        </p>
      </Modal>
    </div>
  );
}

function Field({
  label,
  value,
  mono,
  action,
}: {
  label: string;
  value: ReactNode;
  mono?: boolean;
  action?: ReactNode;
}) {
  return (
    <div className="flex gap-2">
      <span className="w-28 shrink-0 text-black/45">{label}</span>
      <span className={mono ? "min-w-0 flex-1 break-all font-mono" : "min-w-0 flex-1 break-all"}>
        {value}
      </span>
      {action ? <span className="shrink-0">{action}</span> : null}
    </div>
  );
}
