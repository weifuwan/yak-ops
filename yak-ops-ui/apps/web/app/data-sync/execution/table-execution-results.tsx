import { Table, type TableColumns } from "@yak-ops/yak-ui";

import type {
  DataSyncInstanceRecord,
  DataSyncMetricsSnapshot,
  DataSyncStageResult,
  DataSyncTableMapping,
} from "@/service/data-sync/types";
import {
  findMetricsTableReport,
  formatMetricCount,
  selectMetricsSnapshot,
} from "@/service/data-sync/report";
import { StageProgress, useObservationStale } from "./execution-stages";

const pathText = (table: { database?: string; schema?: string; table?: string }) =>
  [table.database, table.schema, table.table].filter(Boolean).join(".") || "—";
const countText = formatMetricCount;

type TableMetricValues = Pick<
  DataSyncMetricsSnapshot,
  | "readRecords"
  | "snapshotRecords"
  | "incrementalRecords"
  | "insertRecords"
  | "updateRecords"
  | "deleteRecords"
  | "committedRecords"
  | "ddlEvents"
>;

interface TableExecutionRow {
  id: string;
  source: string;
  target: string;
  schema?: DataSyncStageResult;
  full?: DataSyncStageResult;
  incremental?: DataSyncStageResult;
  metrics?: TableMetricValues;
}

const metricStatus: Record<string, string> = {
  PARTIAL: "部分指标缺失，缺失项可能沿用上次采集值",
  STALE: "采集未更新，显示上次采集值",
  UNAVAILABLE: "暂未采集到指标",
};

export function TableExecutionResults({
  record,
  duration,
}: {
  record: DataSyncInstanceRecord;
  duration: string;
}) {
  const realtime = record.syncType === "REALTIME";
  const metricsReport = realtime ? record.metricsReport : undefined;
  const metricSnapshot = realtime ? selectMetricsSnapshot(metricsReport) : undefined;
  const snapshot = record.definitionSnapshot;
  const databaseMetrics = realtime && record.scope === "DATABASE" && Boolean(metricsReport);
  const status = record.metricsReportError
    ? metricsReport
      ? "指标刷新失败，显示上次获取的数据"
      : "指标获取失败"
    : metricsReport && metricStatus[metricsReport.metricsState];
  const mappings: DataSyncTableMapping[] = [];
  if (!databaseMetrics && snapshot) {
    if (snapshot.tableMappings?.length) mappings.push(...snapshot.tableMappings);
    else mappings.push({ source: snapshot.source, target: snapshot.target, writeMode: "UPSERT" });
  }
  const report = record.executionReport;
  const stale = useObservationStale(record.status, report?.observedAt);
  const showStageColumns = realtime && !metricsReport;
  const hasIncremental =
    showStageColumns && report
      ? report.version === 1
        ? report.tables.some((table) => table.step === "INCREMENTAL")
        : report.stages.some((stage) => stage.step === "INCREMENTAL")
      : false;
  const hasFull =
    showStageColumns && report
      ? report.version === 1
        ? report.tables.some((table) => table.step === "FULL")
        : report.stages.some((stage) => stage.step === "FULL")
      : false;
  const hasSchema = Boolean(
    showStageColumns && report && report.version === 3 && record.steps.includes("SCHEMA"),
  );

  const rows: TableExecutionRow[] = mappings.map((mapping, index) => {
    const stageTable =
      report && report.version !== 1
        ? report.tables.find((table) => table.mappingIndex === index)
        : undefined;
    const schema = stageTable?.stages.find((stage) => stage.step === "SCHEMA");
    let full = stageTable?.stages.find((stage) => stage.step === "FULL");
    let incremental = stageTable?.stages.find((stage) => stage.step === "INCREMENTAL");

    if (report?.version === 1) {
      const table = report.tables.find((item) => item.mappingIndex === index);
      if (table?.step === "INCREMENTAL") incremental = table;
      else full = table;
    }

    const matchedMetrics =
      findMetricsTableReport(metricsReport?.tables, mapping) ??
      (mappings.length === 1 && metricsReport?.tables.length === 1
        ? metricsReport.tables[0]
        : undefined);

    return {
      id: String(index),
      source: pathText(mapping.source),
      target: pathText(mapping.target),
      schema,
      full,
      incremental,
      metrics: realtime
        ? (matchedMetrics ?? (mappings.length === 1 ? metricSnapshot : undefined))
        : undefined,
    };
  });

  if (mappings.length === 0) {
    for (const metrics of metricsReport?.tables ?? []) {
      rows.push({
        id: JSON.stringify([metrics.sourceTable, metrics.sinkTable]),
        source: metrics.sourceTable || "—",
        target: metrics.sinkTable || "—",
        metrics,
      });
    }
    rows.sort((a, b) => a.source.localeCompare(b.source) || a.target.localeCompare(b.target));
  }

  const showCdcMetrics = realtime && Boolean(metricsReport);
  const columns: TableColumns<TableExecutionRow> = [
    {
      key: "source",
      title: "来源表",
      minWidth: 180,
      render: (_value, row) => <span className="break-all">{row.source}</span>,
    },
    {
      key: "target",
      title: "去向表",
      minWidth: 180,
      render: (_value, row) => <span className="break-all">{row.target}</span>,
    },
    ...(hasSchema
      ? [
          {
            key: "schema",
            title: "结构迁移",
            width: 150,
            render: (_value: unknown, row: TableExecutionRow) => (
              <div
                title={
                  row.schema?.action === "VERIFIED"
                    ? "已有结构校验通过"
                    : row.schema?.action === "PREPARED"
                      ? "目标结构已准备并校验"
                      : undefined
                }
              >
                <StageProgress
                  stage={row.schema}
                  status={record.status}
                  stale={stale}
                  label={row.source + " 结构迁移"}
                />
              </div>
            ),
          },
        ]
      : []),
    ...(hasFull
      ? [
          {
            key: "full",
            title: "全量进度",
            width: 150,
            render: (_value: unknown, row: TableExecutionRow) => (
              <StageProgress
                stage={row.full}
                status={record.status}
                stale={stale}
                label={row.source + " 全量进度"}
              />
            ),
          },
        ]
      : []),
    ...(hasIncremental
      ? [
          {
            key: "incremental",
            title: "增量状态",
            width: 150,
            render: (_value: unknown, row: TableExecutionRow) => (
              <StageProgress
                stage={row.incremental}
                status={record.status}
                stale={stale}
                label={row.source + " 增量状态"}
              />
            ),
          },
        ]
      : []),
    {
      key: "readRecords",
      title: realtime ? (metricsReport ? "总读取" : "全量读取") : "读取条数",
      width: 90,
      align: "right",
      render: (_value, row) =>
        countText(
          row.metrics
            ? row.metrics.readRecords
            : realtime
              ? row.full?.readRows
              : (row.incremental || row.full)?.readRows,
        ),
    },
  ];

  if (showCdcMetrics) {
    columns.push(
      {
        key: "snapshotRecords",
        title: "全量读取",
        width: 90,
        align: "right",
        render: (_value, row) =>
          countText(row.metrics ? row.metrics.snapshotRecords : row.full?.readRows),
      },
      {
        key: "incrementalRecords",
        title: "增量读取",
        width: 90,
        align: "right",
        render: (_value, row) =>
          countText(row.metrics ? row.metrics.incrementalRecords : row.incremental?.readRows),
      },
      {
        key: "insertRecords",
        title: "INSERT",
        width: 75,
        align: "right",
        render: (_value, row) => countText(row.metrics?.insertRecords),
      },
      {
        key: "updateRecords",
        title: "UPDATE",
        width: 75,
        align: "right",
        render: (_value, row) => countText(row.metrics?.updateRecords),
      },
      {
        key: "deleteRecords",
        title: "DELETE",
        width: 75,
        align: "right",
        render: (_value, row) => countText(row.metrics?.deleteRecords),
      },
    );
  }

  columns.push({
    key: "committedRecords",
    title: realtime ? "已提交条数" : "写入条数",
    width: 90,
    align: "right",
    render: (_value, row) => (
      <span
        title={realtime ? "统计目标端成功提交的记录数。" : "统计目标端成功 Flush 后的写入记录数。"}
      >
        {countText(
          row.metrics
            ? row.metrics.committedRecords
            : realtime
              ? row.full?.committedRows
              : (row.incremental || row.full)?.committedRows,
        )}
      </span>
    ),
  });

  const hasFailure = rows.some(
    (row) => row.schema?.failureCode || row.full?.failureCode || row.incremental?.failureCode,
  );
  if (hasFailure) {
    columns.push({
      key: "failure",
      title: "失败原因",
      minWidth: 120,
      render: (_value, row) => {
        const failure =
          row.schema?.failureCode || row.incremental?.failureCode || row.full?.failureCode;
        if (failure === "SCHEMA_PREPARATION_FAILED") return "目标结构准备失败";
        if (failure === "READ_FAILED") return "来源读取失败";
        if (failure === "WRITE_FAILED") return "目标写入失败";
        return "—";
      },
    });
  }

  if (showCdcMetrics) {
    columns.push({
      key: "ddlEvents",
      title: "DDL",
      width: 70,
      align: "right",
      render: (_value, row) => countText(row.metrics?.ddlEvents),
    });
  }

  if (realtime) {
    columns.push(
      {
        key: "startTime",
        title: "实例开始时间",
        width: 160,
        render: () => record.startTime || "—",
      },
      {
        key: "finishTime",
        title: "实例完成时间",
        width: 160,
        render: () => record.finishTime || "—",
      },
      {
        key: "duration",
        title: "耗时",
        width: 80,
        render: () => duration,
      },
    );
  }

  return (
    <>
      {status && (
        <div role="status" className="mb-2 text-xs text-muted-foreground">
          {status}
        </div>
      )}
      <Table
        columns={columns}
        dataSource={rows}
        rowKey="id"
        size="small"
        scroll={{
          x:
            (showCdcMetrics ? 1600 : realtime ? 1180 : 560) +
            (hasFailure ? 120 : 0) +
            (hasSchema ? 150 : 0) +
            (hasFull ? 150 : 0) +
            (hasIncremental ? 150 : 0),
        }}
        pagination={
          databaseMetrics && rows.length > 20 ? { pageSize: 20, showSizeChanger: false } : false
        }
        emptyText="暂无表级执行数据"
      />
    </>
  );
}
