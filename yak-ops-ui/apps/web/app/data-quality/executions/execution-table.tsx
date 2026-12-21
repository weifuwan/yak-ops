import { Badge, Table, type TableColumns } from "@yak-ops/yak-ui";
import { Link } from "react-router-dom";

import type { DataQualityExecution } from "@/service/data-quality";
import {
  executionStatusLabel,
  executionStatusTone,
  formatDateTime,
  formatDuration,
  resultLabel,
  resultTone,
  TRIGGER_TYPE_LABELS,
} from "../presentation";

const columns: TableColumns<DataQualityExecution> = [
  {
    key: "executionNo",
    title: "执行编号",
    dataIndex: "executionNo",
    width: 220,
    render: (value, record) => (
      <Link
        to={`/data-quality/executions/${encodeURIComponent(record.executionNo)}`}
        className="font-mono text-xs text-[var(--yak-color-primary)] hover:underline"
      >
        {String(value)}
      </Link>
    ),
  },
  {
    key: "monitor",
    title: "监控 / 目标表",
    minWidth: 240,
    render: (_value, record) => (
      <div className="min-w-0">
        <div className="truncate text-[13px] text-[var(--yak-components-panel-text)]">
          {record.monitorName}
        </div>
        <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
          {[record.databaseName, record.tableName].filter(Boolean).join(".")}
        </div>
      </div>
    ),
  },
  {
    key: "triggerType",
    title: "触发方式",
    dataIndex: "triggerType",
    width: 110,
    render: (value) =>
      TRIGGER_TYPE_LABELS[value as keyof typeof TRIGGER_TYPE_LABELS] ?? String(value),
  },
  {
    key: "executionStatus",
    title: "执行状态",
    dataIndex: "executionStatus",
    width: 100,
    render: (value) => (
      <Badge tone={executionStatusTone(value as string)}>
        {executionStatusLabel(value as string)}
      </Badge>
    ),
  },
  {
    key: "checkResult",
    title: "检查结果",
    dataIndex: "checkResult",
    width: 100,
    render: (value) => (
      <Badge tone={resultTone(value as string)}>{resultLabel(value as string)}</Badge>
    ),
  },
  {
    key: "rules",
    title: "规则",
    width: 110,
    render: (_value, record) =>
      record.totalRules > 0 ? `${record.passedRules}/${record.totalRules} 通过` : "—",
  },
  {
    key: "operatorName",
    title: "操作人",
    dataIndex: "operatorName",
    width: 120,
    ellipsis: true,
  },
  {
    key: "queuedAt",
    title: "排队时间",
    dataIndex: "queuedAt",
    width: 168,
    render: (value) => formatDateTime(value as string | number | null),
  },
  {
    key: "durationMs",
    title: "耗时",
    dataIndex: "durationMs",
    width: 96,
    render: (value) => formatDuration(value as number | null),
  },
];

export function DataQualityExecutionTable({
  records,
  loading,
  pageNo,
  pageSize,
  total,
  onPageChange,
  emptyText = "暂无执行记录",
}: {
  records: DataQualityExecution[];
  loading?: boolean;
  pageNo?: number;
  pageSize?: number;
  total?: number;
  onPageChange?: (pageNo: number) => void;
  emptyText?: string;
}) {
  return (
    <Table<DataQualityExecution>
      columns={columns}
      dataSource={records}
      rowKey="executionNo"
      loading={loading}
      size="small"
      bordered
      emptyText={emptyText}
      pagination={
        onPageChange && pageNo && pageSize && total !== undefined
          ? {
              current: pageNo,
              pageSize,
              total,
              showSizeChanger: false,
              onChange: (page) => onPageChange(page),
            }
          : false
      }
    />
  );
}
