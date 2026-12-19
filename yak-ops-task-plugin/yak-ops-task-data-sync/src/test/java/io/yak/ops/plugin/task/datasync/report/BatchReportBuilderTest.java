package io.yak.ops.plugin.task.datasync.report;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import io.yak.ops.common.enums.DataSyncReportType;
import io.yak.ops.extract.master.transportor.DataSyncBatchReport;
import io.yak.ops.plugin.task.datasync.execution.ExecutionHandle;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.execution.ExecutionState;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.TableMetrics;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

class BatchReportBuilderTest {

    private final BatchReportBuilder builder = new BatchReportBuilder();

    @Test
    void reportsReadAndCommittedRowsForOfflineTable() {
        TableMapping mapping = mapping();
        ExecutionSnapshot snapshot = ExecutionSnapshot.builder()
                .tables(List.of(TableMetrics.builder()
                        .sourceTable(mapping.getSourceTable())
                        .sinkTable(mapping.getSinkTable())
                        .readRecords(2006L)
                        .snapshotRecords(2006L)
                        .committedRecords(2006L)
                        .metricsState("AVAILABLE")
                        .build()))
                .build();

        DataSyncBatchReport report = builder.build(
                List.of(mapping), snapshot, ExecutionState.FINISHED);

        assertEquals(Long.valueOf(2006L), report.getTables().get(0).getReadRows());
        assertEquals(Long.valueOf(2006L), report.getTables().get(0).getCommittedRows());
    }

    @Test
    void keepsCommittedRowsUnknownWhenCommitAndReadMetricsAreMissing() {
        TableMapping mapping = mapping();
        ExecutionSnapshot snapshot = ExecutionSnapshot.builder()
                .tables(List.of(TableMetrics.builder()
                        .sourceTable(mapping.getSourceTable())
                        .build()))
                .build();

        DataSyncBatchReport report = builder.build(
                List.of(mapping), snapshot, ExecutionState.RUNNING);

        assertNull(report.getTables().get(0).getCommittedRows());
    }

    @Test
    void reportsZeroCommittedRowsForFinishedTableWithNoReadRows() {
        TableMapping mapping = mapping();
        ExecutionSnapshot snapshot = ExecutionSnapshot.builder()
                .tables(List.of(TableMetrics.builder()
                        .sourceTable(mapping.getSourceTable())
                        .readRecords(0L)
                        .build()))
                .build();

        DataSyncBatchReport report = builder.build(
                List.of(mapping), snapshot, ExecutionState.FINISHED);

        assertEquals(Long.valueOf(0L), report.getTables().get(0).getCommittedRows());
    }

    @Test
    void reportConstructionFailureDoesNotEscapeIntoExecutionLifecycle() {
        ReportPublisher publisher = mock(ReportPublisher.class);
        ExecutionReporter reporter = new ExecutionReporter(publisher);
        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-report-failure")
                .taskInstanceId(42)
                .jobId("job-report-failure")
                .deploymentMode("LOCAL_MINICLUSTER")
                .submittedAt(100L)
                .tableMappings(Collections.emptyList())
                .build();
        ExecutionSnapshot snapshot = ExecutionSnapshot.builder()
                .metricsState("AVAILABLE")
                .collectedAt(200L)
                .tables(null)
                .build();

        assertDoesNotThrow(() -> reporter.publish(
                handle,
                1L,
                DataSyncReportType.SNAPSHOT,
                ExecutionMode.BATCH,
                ExecutionState.RUNNING,
                snapshot,
                null,
                null,
                null));

        verifyNoInteractions(publisher);
    }

    private static TableMapping mapping() {
        return TableMapping.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders")
                .build();
    }
}
