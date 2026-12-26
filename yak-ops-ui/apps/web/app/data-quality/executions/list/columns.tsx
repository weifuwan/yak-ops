import { Badge, type TableColumns } from "@yak-ops/yak-ui";
import { Link } from "react-router-dom";
import type { DataQualityRunRecord, DataQualityExecution } from "@/service/data-quality";
import { TagBadges } from "../../components/quality-tags";
import {
  DISPOSITION_LABELS,
  dispositionTone,
  executionStatusLabel,
  executionStatusTone,
  formatDate,
  formatDateTime,
  HANDLE_STATUS_LABELS,
  handleStatusTone,
  QUALITY_DIMENSION_LABELS,
  resultLabel,
  resultTone,
  RULE_SCOPE_LABELS,
  TRIGGER_TYPE_LABELS_APP,
} from "../../presentation";

export const ruleColumns: TableColumns<DataQualityRunRecord> = [
  {
    key: "ruleName",
    title: "ID / 规则名称",
    minWidth: 210,
    render: (_value, record) => (
      <div className="min-w-0">
        <div className="text-xs text-[var(--yak-components-muted-text)]">{record.ruleId}</div>
        <Link
          to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}?ruleId=${record.ruleId ?? ""}`}
          className="block truncate text-xs font-medium text-[var(--yak-color-primary)] hover:underline"
        >
          {record.ruleName}
        </Link>
      </div>
    ),
  },
  {
    key: "dimension",
    title: "维度",
    width: 84,
    render: (_value, record) =>
      record.qualityDimensionLabel ??
      (record.qualityDimension ? QUALITY_DIMENSION_LABELS[record.qualityDimension] : ""),
  },
  {
    key: "tags",
    title: "标签",
    minWidth: 115,
    render: (_value, record) => <TagBadges tags={record.tags} />,
  },
  {
    key: "checkResult",
    title: "校验状态",
    width: 104,
    render: (_value, record) => (
      <Badge tone={resultTone(record.checkResult)}>{resultLabel(record.checkResult)}</Badge>
    ),
  },
  {
    key: "disposition",
    title: "问题处置",
    width: 104,
    render: (_value, record) => (
      <Badge tone={dispositionTone(record.issueDisposition)}>
        {DISPOSITION_LABELS[record.issueDisposition ?? "NONE"]}
      </Badge>
    ),
  },
  {
    key: "handleStatus",
    title: "处理状态",
    width: 100,
    render: (_value, record) =>
      record.handleStatus && record.handleStatus !== "NONE" ? (
        <Badge tone={handleStatusTone(record.handleStatus)}>
          {HANDLE_STATUS_LABELS[record.handleStatus] ?? record.handleStatus}
        </Badge>
      ) : (
        "—"
      ),
  },
  {
    key: "finishedAt",
    title: "结束时间",
    width: 170,
    render: (_value, record) => formatDateTime(record.finishedAt),
  },
  {
    key: "startedAt",
    title: "开始时间",
    width: 160,
    render: (_value, record) => formatDateTime(record.startedAt),
  },
  {
    key: "businessDate",
    title: "业务日期",
    width: 112,
    render: (_value, record) => formatDate(record.businessDate),
  },
  {
    key: "table",
    title: "表名",
    minWidth: 200,
    render: (_value, record) => (
      <div className="min-w-0">
        <div className="truncate text-xs">{record.tableName || "—"}</div>
        <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
          {[record.datasourceName, record.databaseName].filter(Boolean).join(" / ") || "—"}
        </div>
      </div>
    ),
  },
  {
    key: "scope",
    title: "关联范围",
    width: 88,
    render: (_value, record) => (record.ruleScope ? RULE_SCOPE_LABELS[record.ruleScope] : "—"),
  },
  { key: "template", title: "规则模板", dataIndex: "templateName", width: 140, ellipsis: true },
  {
    key: "actions",
    fixed: "right",
    title: "操作",
    width: 130,
    render: (_value, record) => (
      <div className="flex items-center gap-0.5">
        <Link
          to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}?ruleId=${record.ruleId ?? ""}`}
          className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
        >
          详情
        </Link>
        {record.ruleId && record.dimensionTableId ? (
          <Link
            to={`/data-quality/tables/${encodeURIComponent(record.dimensionTableId ?? "")}?tab=rules`}
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
          >
            规则
          </Link>
        ) : null}
      </div>
    ),
  },
];

export const monitorColumns: TableColumns<DataQualityExecution> = [
  {
    key: "monitor",
    title: "ID / 质量监控",
    minWidth: 200,
    render: (_value, record) => (
      <div className="min-w-0">
        <div className="text-xs text-[var(--yak-components-muted-text)]">{record.executionNo}</div>
        <Link
          to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}`}
          className="block truncate text-xs font-medium text-[var(--yak-color-primary)] hover:underline"
        >
          {record.monitorName}
        </Link>
      </div>
    ),
  },
  {
    key: "table",
    title: "表名",
    minWidth: 190,
    render: (_value, record) => (
      <div className="min-w-0">
        <div className="truncate text-xs">{record.tableName}</div>
        <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
          {record.datasourceName || "—"}
        </div>
      </div>
    ),
  },
  {
    key: "triggerType",
    title: "触发方式",
    width: 110,
    render: (_value, record) => TRIGGER_TYPE_LABELS_APP[record.triggerType],
  },
  {
    key: "tags",
    title: "标签",
    minWidth: 150,
    render: (_value, record) => <TagBadges tags={record.tags} />,
  },
  {
    key: "checkResult",
    title: "校验结果",
    width: 100,
    render: (_value, record) => (
      <Badge tone={resultTone(record.checkResult)}>{resultLabel(record.checkResult)}</Badge>
    ),
  },
  {
    key: "executionStatus",
    title: "执行状态",
    width: 96,
    render: (_value, record) => (
      <Badge tone={executionStatusTone(record.executionStatus)}>
        {executionStatusLabel(record.executionStatus)}
      </Badge>
    ),
  },
  {
    key: "rules",
    title: "通过 / 总规则",
    width: 110,
    render: (_value, record) => `${record.passedRules} / ${record.totalRules}`,
  },
  {
    key: "handleStatus",
    title: "问题处理",
    width: 120,
    render: (_value, record) => {
      const problemRules =
        (record.redRules ?? 0) + (record.orangeRules ?? 0) + (record.checkFailedRules ?? 0);
      if (problemRules === 0) return "—";
      if ((record.unhandledRules ?? 0) > 0) {
        return <Badge tone="danger">未处理 {record.unhandledRules}</Badge>;
      }
      return <Badge tone="success">已处理</Badge>;
    },
  },
  {
    key: "businessDate",
    title: "业务日期",
    width: 100,
    render: (_value, record) => formatDate(record.businessDate),
  },
  {
    key: "startedAt",
    title: "开始时间",
    width: 170,
    render: (_value, record) => formatDateTime(record.startedAt ?? record.queuedAt),
  },
  {
    key: "actions",
    fixed: "right",
    title: "操作",
    width: 80,
    render: (_value, record) => (
      <Link
        to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}`}
        className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
      >
        详情
      </Link>
    ),
  },
];
