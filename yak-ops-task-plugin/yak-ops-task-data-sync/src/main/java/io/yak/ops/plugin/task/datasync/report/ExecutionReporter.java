package io.yak.ops.plugin.task.datasync.report;

import io.yak.ops.extract.master.transportor.DataSyncBatchReport;
import io.yak.ops.extract.master.transportor.DataSyncExecutionMetrics;
import io.yak.ops.extract.master.transportor.DataSyncExecutionSummary;
import io.yak.ops.extract.master.transportor.DataSyncRecoveryPointReport;
import io.yak.ops.extract.master.transportor.DataSyncReportAck;
import io.yak.ops.extract.master.transportor.DataSyncReportRequest;
import io.yak.ops.extract.master.transportor.DataSyncTableMetrics;
import io.yak.ops.plugin.task.datasync.execution.ExecutionHandle;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.execution.ExecutionState;
import io.yak.ops.plugin.task.datasync.execution.RecoveryPointSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;

import java.util.Collections;

import lombok.extern.slf4j.Slf4j;

/** Builds and publishes execution reports independently from the Flink lifecycle. */
@Slf4j
public final class ExecutionReporter {

    private final ReportPublisher reportPublisher;
    private final BatchReportBuilder batchReportBuilder = new BatchReportBuilder();

    public ExecutionReporter(ReportPublisher reportPublisher) {
        this.reportPublisher = reportPublisher;
    }

    public void publish(
            ExecutionHandle current,
            long sequence,
            String reportType,
            ExecutionMode executionMode,
            ExecutionState state,
            ExecutionSnapshot snapshot,
            RecoveryPointSnapshot recoveryPoint,
            String recoveredFromRecoveryPointId,
            ExecutionSummaryTracker summaryTracker) {
        try {
            publishReport(
                    current,
                    sequence,
                    reportType,
                    executionMode,
                    state,
                    snapshot,
                    recoveryPoint,
                    recoveredFromRecoveryPointId,
                    summaryTracker);
        } catch (RuntimeException exception) {
            log.warn("Failed to build CDC execution report, executionId={}, sequence={}, type={}; execution continues",
                    current == null ? null : current.getExecutionId(), sequence, reportType, exception);
        }
    }

    private void publishReport(
            ExecutionHandle current,
            long sequence,
            String reportType,
            ExecutionMode executionMode,
            ExecutionState state,
            ExecutionSnapshot snapshot,
            RecoveryPointSnapshot recoveryPoint,
            String recoveredFromRecoveryPointId,
            ExecutionSummaryTracker summaryTracker) {
        DataSyncExecutionSummary executionSummary = null;
        if (summaryTracker != null) {
            try {
                executionSummary = summaryTracker.update(snapshot, state, recoveryPoint);
            } catch (RuntimeException exception) {
                // A stage summary is observability metadata; its failure must not interrupt metrics reporting.
                log.warn("Failed to build CDC execution stage summary, executionId={}, sequence={}, state={}, metricsState={}",
                        current.getExecutionId(), sequence, state,
                        snapshot == null ? null : snapshot.getMetricsState(), exception);
            }
        }
        DataSyncBatchReport batchReport = executionMode.isStreaming()
                ? null
                : batchReportBuilder.build(current.getTableMappings(), snapshot, state);
        DataSyncExecutionMetrics summary = DataSyncExecutionMetrics.builder()
                .readRecords(snapshot.getReadRecords())
                .snapshotRecords(snapshot.getSnapshotRecords())
                .incrementalRecords(snapshot.getIncrementalRecords())
                .insertRecords(snapshot.getInsertRecords())
                .updateRecords(snapshot.getUpdateRecords())
                .deleteRecords(snapshot.getDeleteRecords())
                .committedRecords(snapshot.getCommittedRecords())
                .ddlEvents(snapshot.getDdlEvents())
                .errorRecords(snapshot.getErrorRecords())
                .executionSummary(executionSummary)
                .batchReport(batchReport)
                .build();

        java.util.List<DataSyncTableMetrics> tables = snapshot.getTables().stream()
                .map(table -> DataSyncTableMetrics.builder()
                        .sourceTable(table.getSourceTable())
                        .sinkTable(table.getSinkTable())
                        .metricsState("STALE".equals(snapshot.getMetricsState())
                                ? "STALE"
                                : (table.getMetricsState() == null
                                        ? snapshot.getMetricsState()
                                        : table.getMetricsState()))
                        .readRecords(table.getReadRecords())
                        .snapshotRecords(table.getSnapshotRecords())
                        .incrementalRecords(table.getIncrementalRecords())
                        .insertRecords(table.getInsertRecords())
                        .updateRecords(table.getUpdateRecords())
                        .deleteRecords(table.getDeleteRecords())
                        .committedRecords(table.getCommittedRecords())
                        .ddlEvents(table.getDdlEvents())
                        .build())
                .collect(java.util.stream.Collectors.toList());

        DataSyncReportRequest request = DataSyncReportRequest.builder()
                .protocolVersion(1)
                .executionId(current.getExecutionId())
                .taskInstanceId(current.getTaskInstanceId())
                .jobId(current.getJobId())
                .deploymentMode(current.getDeploymentMode())
                .clusterId(current.getClusterId())
                .sequence(sequence)
                .submittedAt(current.getSubmittedAt())
                .reportType(reportType)
                .executionState(state.name())
                .metricsState(snapshot.getMetricsState())
                .collectedAt(snapshot.getCollectedAt())
                .metricsError(snapshot.getErrorMessage())
                .summary(summary)
                .tables(tables)
                .offsets("STALE".equals(snapshot.getMetricsState())
                        ? Collections.emptyList() : snapshot.getSourceOffsets())
                .recoveryPoint(recoveryPoint == null ? null : DataSyncRecoveryPointReport.builder()
                        .recoveryPointId(recoveryPoint.getRecoveryPointId())
                        .checkpointId(recoveryPoint.getCheckpointId())
                        .recoveryType(recoveryPoint.getRecoveryType())
                        .restorePath(recoveryPoint.getRestorePath())
                        .completedAt(recoveryPoint.getCompletedAt())
                        .build())
                .recoveredFromRecoveryPointId(recoveredFromRecoveryPointId)
                .build();
        log.info(
                "Publishing data sync execution report, taskInstanceId={}, executionId={}, jobId={}, sequence={}, reportType={}, executionState={}, metricsState={}, readRecords={}, snapshotRecords={}, incrementalRecords={}, committedRecords={}, tableCount={}, tables={}",
                request.getTaskInstanceId(),
                request.getExecutionId(),
                request.getJobId(),
                request.getSequence(),
                request.getReportType(),
                request.getExecutionState(),
                request.getMetricsState(),
                summary.getReadRecords(),
                summary.getSnapshotRecords(),
                summary.getIncrementalRecords(),
                summary.getCommittedRecords(),
                tables.size(),
                tables);
        try {
            DataSyncReportAck ack = reportPublisher.publish(request);
            if (ack == null) {
                log.warn("Master returned an empty CDC report acknowledgement, executionId={}, sequence={}",
                        current.getExecutionId(), sequence);
            } else if (!ack.isAccepted()) {
                log.warn("Master rejected CDC report, executionId={}, sequence={}, result={}, message={}",
                        current.getExecutionId(), sequence, ack.getResult(), ack.getMessage());
            } else {
                log.info(
                        "Master accepted data sync execution report, taskInstanceId={}, executionId={}, sequence={}, result={}, latestSequence={}",
                        current.getTaskInstanceId(),
                        current.getExecutionId(),
                        sequence,
                        ack.getResult(),
                        ack.getLatestSequence());
            }
        } catch (Exception exception) {
            log.warn("Failed to publish CDC metrics, executionId={}, sequence={}, type={}",
                    current.getExecutionId(), sequence, reportType, exception);
        }
    }
}
