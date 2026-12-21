import {
  Alert,
  Badge,
  Button,
  CollapseSection,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Table,
  type TableColumns,
} from "@yak-ops/yak-ui";
import type { ReactNode } from "react";
import { RefreshCw } from "lucide-react";
import { Link } from "react-router-dom";

import { describeQualityRule, RULE_TYPE_LABELS } from "@/service/data-quality/presentation";
import type {
  DataQualityMonitor,
  DataQualityMonitorRule,
  DataQualityTaskParams,
} from "@/service/data-quality";

function SummaryItem({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid grid-cols-[108px_minmax(0,1fr)] gap-3 py-1.5 text-xs leading-5">
      <span className="text-[var(--yak-components-muted-text)]">{label}</span>
      <span className="min-w-0 break-words text-[var(--yak-components-panel-text)]">
        {children}
      </span>
    </div>
  );
}

export function DataQualityTaskWorkspace({
  params,
  monitors,
  selectedMonitorId,
  monitorsLoading,
  monitorsError,
  snapshotLoading,
  stale,
  readOnly,
  onRetryMonitors,
  onSelectMonitor,
  onRefreshSnapshot,
}: {
  params: DataQualityTaskParams | null;
  monitors: DataQualityMonitor[];
  selectedMonitorId: string;
  monitorsLoading: boolean;
  monitorsError: boolean;
  snapshotLoading: boolean;
  stale: boolean;
  readOnly: boolean;
  onRetryMonitors: () => void;
  onSelectMonitor: (monitorId: string) => void;
  onRefreshSnapshot: () => void;
}) {
  const selectedMonitor = monitors.find((item) => String(item.id) === selectedMonitorId);
  const currentMissing =
    Boolean(params?.monitorId) && !monitorsLoading && monitorsError === false && !selectedMonitor;
  const options = [...monitors];
  const syntheticMonitor =
    params?.monitorId && !selectedMonitor
      ? {
          id: params.monitorId,
          monitorName: params.monitorName || `监控 #${params.monitorId}`,
        }
      : null;
  const items: Record<string, string> = Object.fromEntries([
    ...(params?.monitorId && !selectedMonitor && syntheticMonitor
      ? [[String(syntheticMonitor.id), syntheticMonitor.monitorName] as const]
      : []),
    ...options.map(
      (monitor) =>
        [
          String(monitor.id),
          `${monitor.monitorName} · ${monitor.tableCnName || monitor.tableName}`,
        ] as const,
    ),
  ]);

  const ruleColumns: TableColumns<DataQualityMonitorRule> = [
    { key: "ruleName", title: "规则", dataIndex: "ruleName", minWidth: 160, ellipsis: true },
    {
      key: "ruleType",
      title: "类型",
      dataIndex: "ruleType",
      width: 110,
      render: (value) => RULE_TYPE_LABELS[value as keyof typeof RULE_TYPE_LABELS] ?? String(value),
    },
    {
      key: "columnName",
      title: "字段",
      dataIndex: "columnName",
      width: 140,
      render: (value) => (value ? String(value) : "—"),
    },
    {
      key: "condition",
      title: "条件",
      minWidth: 200,
      render: (_value, record) => (
        <span className="block truncate font-mono text-xs" title={describeQualityRule(record)}>
          {describeQualityRule(record)}
        </span>
      ),
    },
    {
      key: "enabled",
      title: "状态",
      width: 78,
      render: (_value, record) => (
        <Badge tone={record.enabled === false ? "neutral" : "success"}>
          {record.enabled === false ? "停用" : "启用"}
        </Badge>
      ),
    },
  ];
  const rules = params?.rules ?? [];
  const enabledRules = rules.filter((rule) => rule.enabled !== false).length;

  return (
    <div className="min-h-0 flex-1 overflow-y-auto bg-[var(--yak-components-panel-bg)] p-4">
      <div className="mx-auto max-w-[1120px] space-y-3 pb-4">
        <CollapseSection
          title="质量监控快照"
          defaultOpen
          triggerClassName="!h-8 rounded-sm px-3"
          contentClassName="space-y-3 pt-3"
        >
          <div className="grid grid-cols-[108px_minmax(0,1fr)] items-center gap-3">
            <span className="text-xs text-[var(--yak-components-field-label)]">质量监控</span>
            <div className="flex min-w-0 flex-wrap items-center gap-2">
              <div className="w-full max-w-[480px]">
                <Select<string>
                  size="small"
                  items={items}
                  value={selectedMonitorId || null}
                  disabled={readOnly || monitorsLoading || snapshotLoading}
                  onValueChange={(value) => {
                    if (value) onSelectMonitor(value);
                  }}
                >
                  <SelectTrigger variant="outlined" className="w-full">
                    <SelectValue
                      placeholder={monitorsLoading ? "正在加载质量监控..." : "选择启用的质量监控"}
                    />
                  </SelectTrigger>
                  <SelectContent
                    emptyContent={monitorsLoading ? "正在加载..." : "暂无已启用的质量监控"}
                  >
                    {params?.monitorId && !selectedMonitor ? (
                      <SelectItem value={String(params.monitorId)}>
                        <SelectItemText>
                          {params.monitorName || `监控 #${params.monitorId}`}
                        </SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ) : null}
                    {options.map((monitor) => (
                      <SelectItem key={monitor.id} value={String(monitor.id)}>
                        <SelectItemText>
                          {monitor.monitorName} · {monitor.tableCnName || monitor.tableName}
                        </SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              <Button
                type="button"
                size="sm"
                variant="secondary"
                isDisabled={readOnly || !params?.monitorId || snapshotLoading}
                isPending={snapshotLoading}
                onClick={onRefreshSnapshot}
              >
                <RefreshCw size={13} className={snapshotLoading ? "animate-spin" : undefined} />
                刷新快照
              </Button>
            </div>
          </div>

          {monitorsError ? (
            <Alert className="flex items-center justify-between gap-3">
              <span>质量监控列表加载失败</span>
              <Button size="sm" variant="secondary" onClick={onRetryMonitors}>
                重试
              </Button>
            </Alert>
          ) : null}

          {currentMissing ? (
            <Alert>
              当前节点引用的监控不可用或已停用，节点仍会按冻结快照执行。可选择其他启用的监控并刷新快照。
            </Alert>
          ) : null}

          {stale ? (
            <Alert className="flex flex-wrap items-center justify-between gap-2">
              <span>监控目标快照已过期，保存节点前可在质量监控中更新监控配置。</span>
              {params?.monitorId ? (
                <Link
                  to={`/data-quality/monitors/${params.monitorId}`}
                  target="_blank"
                  rel="noreferrer"
                  className="text-xs text-[var(--yak-color-primary)] hover:underline"
                >
                  查看监控
                </Link>
              ) : null}
            </Alert>
          ) : null}

          {params ? (
            <div className="rounded-md border border-[var(--yak-components-panel-border)] px-3 py-2">
              <SummaryItem label="监控名称">{params.monitorName || "—"}</SummaryItem>
              <SummaryItem label="物理目标">
                {params.datasourceName || `数据源 #${params.datasource}`}
                {" · "}
                {[params.database, params.table].filter(Boolean).join(".")}
              </SummaryItem>
              <SummaryItem label="发布快照">
                <span className="font-mono">{params.publishId || "—"}</span>
              </SummaryItem>
              <SummaryItem label="数据范围">
                <span className="font-mono">{params.whereClause || "—"}</span>
              </SummaryItem>
              <SummaryItem label="执行规则">
                {enabledRules} / {rules.length} 条启用
                {" · "}
                {params.ruleFailureAction === "STOP" ? "失败后停止后续规则" : "失败后继续后续规则"}
              </SummaryItem>
            </div>
          ) : (
            <div className="rounded-md border border-dashed border-[var(--yak-components-panel-border)] px-3 py-8 text-center text-xs text-[var(--yak-components-muted-text)]">
              选择质量监控后生成节点快照
            </div>
          )}
        </CollapseSection>

        {params ? (
          <CollapseSection
            title={`检查规则（${rules.length}）`}
            defaultOpen
            triggerClassName="!h-8 rounded-sm px-3"
            contentClassName="pt-3"
          >
            <Table<DataQualityMonitorRule>
              columns={ruleColumns}
              dataSource={rules}
              rowKey={(record) =>
                record.id ??
                `${record.ruleName}:${record.sortOrder ?? ""}:${record.columnName ?? ""}`
              }
              size="small"
              bordered
              pagination={false}
              emptyText="暂无检查规则"
            />
          </CollapseSection>
        ) : null}
      </div>
    </div>
  );
}
