import { Badge, Table, type TableColumns } from "@yak-ops/yak-ui";
import { Link } from "react-router-dom";
import type {
  DataQualityOverview,
  DataQualityExecution,
  DataQualityOverviewConfigGap,
  DataQualityOverviewProblemOwner,
  DataQualityOverviewProblemTable,
} from "@/service/data-quality";
import type { QualityListPath } from "../published-sources";
import { formatRate } from "../components/quality-metrics";
import { DashboardPanel } from "./overview-charts";
import {
  executionStatusLabel,
  executionStatusTone,
  formatDateTime,
  resultLabel,
  resultTone,
  TRIGGER_TYPE_LABELS_APP,
} from "../presentation";

const linkStyle = "text-xs text-[var(--yak-color-primary)] hover:underline";
const topProblemTableColumns: TableColumns<DataQualityOverviewProblemTable> = [
  {
    key: "table",
    title: "数据表",
    minWidth: 154,
    render: (_value, record) =>
      !record.dimensionTableId ? (
        record.tableName || "—"
      ) : (
        <div className="min-w-0">
          <Link
            to={`/data-quality/tables/${encodeURIComponent(record.dimensionTableId ?? "")}?tab=rules`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.tableName || record.dimensionTableId}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {[record.tableCnName, record.datasourceName, record.databaseName]
              .filter(Boolean)
              .join(" / ") || "—"}
          </div>
        </div>
      ),
  },
  {
    key: "problemRuleCount",
    title: "问题规则数",
    width: 102,
    align: "right",
    render: (_value, record) => String(record.problemRuleCount ?? 0),
  },
  {
    key: "strongProblemRuleCount",
    title: "强规则问题数",
    width: 112,
    align: "right",
    render: (_value, record) => String(record.strongProblemRuleCount ?? 0),
  },
];

const topProblemOwnerColumns: TableColumns<DataQualityOverviewProblemOwner> = [
  { key: "rank", title: "排名", width: 58, render: (_, __, index) => index + 1 },
  { key: "ownerName", title: "责任人", dataIndex: "ownerName", minWidth: 90, ellipsis: true },
  {
    key: "problemRuleCount",
    title: "问题规则数",
    width: 102,
    align: "right",
    render: (_value, record) => String(record.problemRuleCount ?? 0),
  },
  {
    key: "blockRuleCount",
    title: "阻塞规则数",
    width: 102,
    align: "right",
    render: (_value, record) => String(record.blockRuleCount ?? 0),
  },
  {
    key: "checkedRuleCount",
    title: "已检测规则数",
    width: 112,
    align: "right",
    render: (_value, record) => String(record.checkedRuleCount ?? 0),
  },
  {
    key: "problemTableCount",
    title: "问题表数",
    width: 100,
    align: "right",
    render: (_value, record) => String(record.problemTableCount ?? 0),
  },
];

const configGapColumns: TableColumns<DataQualityOverviewConfigGap> = [
  {
    key: "table",
    title: "数据表",
    minWidth: 220,
    render: (_value, record) =>
      !record.dimensionTableId ? (
        record.tableName || "—"
      ) : (
        <div className="min-w-0">
          <Link
            to={`/data-quality/tables/${encodeURIComponent(record.dimensionTableId ?? "")}?tab=rules`}
            className="block truncate text-[13px] font-medium text-[var(--yak-color-primary)] hover:underline"
          >
            {record.tableName || record.dimensionTableId}
          </Link>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            {[record.datasourceName, record.databaseName].filter(Boolean).join(" / ") || "—"}
          </div>
        </div>
      ),
  },
  {
    key: "owner",
    title: "责任人",
    dataIndex: "tableOwner",
    width: 112,
    ellipsis: true,
    render: (value) => (value ? String(value) : "—"),
  },
  {
    key: "rules",
    title: "启用 / 总规则",
    width: 112,
    render: (_value, record) => `${record.enabledRuleCount ?? 0} / ${record.ruleCount ?? 0}`,
  },
  {
    key: "monitorMissing",
    title: "监控配置",
    width: 102,
    render: (_value, record) =>
      record.monitorMissing ? <Badge tone="warning">未配置监控</Badge> : "—",
  },
  {
    key: "alertMissing",
    title: "告警订阅",
    width: 102,
    render: (_value, record) =>
      (record.alertMissingMonitorCount ?? 0) > 0 ? (
        <Badge tone="warning">缺失 {record.alertMissingMonitorCount}</Badge>
      ) : (
        "—"
      ),
  },
  {
    key: "actions",
    title: "操作",
    fixed: "right",
    width: 108,
    render: (_, row) =>
      row.dimensionTableId ? (
        <Link
          className={linkStyle}
          to={`/data-quality/tables/${encodeURIComponent(row.dimensionTableId)}?tab=${row.monitorMissing || row.alertMissingMonitorCount ? "monitors" : "rules"}`}
        >
          查看详情
        </Link>
      ) : (
        "—"
      ),
  },
];

const recentColumns: TableColumns<DataQualityExecution> = [
  {
    key: "monitorName",
    title: "质量监控",
    minWidth: 170,
    render: (_value, record) => (
      <Link
        to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}`}
        className="font-medium text-[var(--yak-color-primary)] hover:underline"
      >
        {record.monitorName}
      </Link>
    ),
  },
  {
    key: "table",
    title: "数据表",
    minWidth: 180,
    render: (_value, record) => (
      <div className="min-w-0">
        <div className="truncate text-xs">{record.tableName}</div>
        <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
          {record.tableCnName || record.datasourceName || "—"}
        </div>
      </div>
    ),
  },
  {
    key: "checkResult",
    title: "校验结果",
    width: 102,
    render: (_value, record) => (
      <Badge tone={resultTone(record.checkResult)}>{resultLabel(record.checkResult)}</Badge>
    ),
  },
  {
    key: "executionStatus",
    title: "执行状态",
    width: 100,
    render: (_value, record) => (
      <Badge tone={executionStatusTone(record.executionStatus)}>
        {executionStatusLabel(record.executionStatus)}
      </Badge>
    ),
  },
  {
    key: "triggerType",
    title: "触发方式",
    width: 112,
    render: (_value, record) => TRIGGER_TYPE_LABELS_APP[record.triggerType],
  },
  {
    key: "startedAt",
    title: "运行时间",
    width: 170,
    render: (_value, record) => formatDateTime(record.startedAt ?? record.queuedAt),
  },
];

export function OverviewTables({
  data,
  listPath,
}: {
  data: DataQualityOverview;
  listPath: QualityListPath;
}) {
  const config = [
    {
      label: "规则配置覆盖率",
      value: formatRate(
        data.publishedTableCount ? data.configuredTableCount / data.publishedTableCount : null,
      ),
      to: listPath("tables"),
    },
    {
      label: "未配置规则表数",
      value: data.unconfiguredTableCount,
      to: listPath("tables", "unconfiguredOnly=true"),
    },
    {
      label: "未启用规则表数",
      value: data.unenabledRuleTableCount,
      to: listPath("tables", "unenabledRuleOnly=true"),
    },
    {
      label: "未配置监控表数",
      value: data.monitorMissingTableCount,
      to: listPath("tables", "monitorMissingOnly=true"),
    },
    {
      label: "缺少告警接收人的监控数",
      value: data.alertMissingMonitorCount,
      to: listPath("monitors"),
    },
  ];
  return (
    <>
      <div className="grid gap-4 @min-[1120px]:grid-cols-2">
        <DashboardPanel
          title="TOP 质量问题表"
          extra={
            <Link to={listPath("executions", "view=rule&problemOnly=true")} className={linkStyle}>
              查看问题规则
            </Link>
          }
        >
          <Table
            columns={topProblemTableColumns}
            dataSource={data.topProblemTables}
            rowKey={(row) => row.dimensionTableId ?? row.tableName ?? ""}
            size="small"
            pagination={false}
            scroll={{ y: 284 }}
            emptyText="暂无问题表"
          />
        </DashboardPanel>
        <DashboardPanel title="TOP 质量问题负责人">
          <Table
            columns={topProblemOwnerColumns}
            dataSource={data.topProblemOwners}
            rowKey="ownerName"
            size="small"
            pagination={false}
            scroll={{ y: 284 }}
            emptyText="暂无问题负责人"
          />
        </DashboardPanel>
      </div>
      <DashboardPanel
        title="质量配置分析"
        extra={
          <Link to={listPath("tables")} className={linkStyle}>
            按表配置
          </Link>
        }
      >
        <div className="mb-3 grid grid-cols-2 divide-[var(--yak-color-border)] border border-[var(--yak-color-border)] @min-[840px]:grid-cols-5 @min-[840px]:divide-x">
          {config.map(({ label, value, to }) => (
            <Link
              key={label}
              to={to}
              className="border-t-2 border-transparent px-3 py-3 first:border-[var(--yak-color-primary)] hover:bg-[var(--yak-color-surface)]"
            >
              <div className="text-xs text-[var(--yak-color-text-secondary)]">{label}</div>
              <div className="mt-2 text-2xl font-semibold tabular-nums">{value}</div>
            </Link>
          ))}
        </div>
        <Table
          columns={configGapColumns}
          dataSource={data.configGaps}
          rowKey="dimensionTableId"
          size="small"
          pagination={false}
          scroll={{ y: 300 }}
          emptyText={data.publishedTableCount ? "暂无待完善的配置" : "暂无已发布的模型表"}
        />
      </DashboardPanel>
      <DashboardPanel
        title="最近运行"
        extra={
          <Link to={listPath("executions", "view=monitor")} className={linkStyle}>
            全部运行记录
          </Link>
        }
      >
        <Table
          columns={recentColumns}
          dataSource={data.recentExecutions}
          rowKey="id"
          size="small"
          pagination={false}
          scroll={{ y: 300 }}
          emptyText="暂无运行记录"
        />
      </DashboardPanel>
    </>
  );
}
