package io.yak.ops.plugin.task.datasync.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.extract.master.transportor.DataSyncReportAck;
import io.yak.ops.extract.master.transportor.DataSyncReportRequest;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.pipeline.TableMapping;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionMetricsCollector;
import io.yak.ops.plugin.task.datasync.metrics.TableMetrics;
import io.yak.ops.plugin.task.datasync.report.ReportPublisher;

import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;

import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class DataSyncExecutionCoordinatorTest {

    @Test
    void publishesFinalReportBeforeReleasingMiniCluster() throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);

        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);

        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-1")
                .taskInstanceId(42)
                .jobId("job-1")
                .deploymentMode("LOCAL_MINICLUSTER")
                .clusterId("cluster-1")
                .restEndpoint("http://127.0.0.1:8081")
                .submittedAt(100L)
                .build();
        ExecutionSnapshot snapshot = ExecutionSnapshot.builder()
                .readRecords(10L)
                .snapshotRecords(10L)
                .committedRecords(8L)
                .metricsState("AVAILABLE")
                .collectedAt(200L)
                .build();

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull()))
                .thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.FINISHED);
        when(metricsCollector.collect(handle)).thenReturn(snapshot);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        TableMapping mapping = TableMapping.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .build();
        coordinator.execute(pipeline, Collections.singletonList(mapping));
        assertEquals(1, handle.getTableMappings().size());
        assertEquals("source_db.orders", handle.getTableMappings().get(0).getSourceTable());
        assertEquals("target_db.orders_target", handle.getTableMappings().get(0).getSinkTable());

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher, times(2)).publish(reports.capture());
        DataSyncReportRequest finalReport = reports.getAllValues().get(1);
        assertEquals("FINAL", finalReport.getReportType());
        assertEquals("FINISHED", finalReport.getExecutionState());
        assertEquals(2L, finalReport.getSequence());
        assertEquals(100L, finalReport.getSubmittedAt());

        InOrder order = inOrder(reportPublisher, executionService);
        order.verify(reportPublisher, times(2)).publish(any());
        order.verify(executionService).release(handle);
        verify(metricsCollector, times(2)).collect(handle);
    }

    @Test
    void attachesThreeStageSummaryToRealtimeExecutionReports() throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);

        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);

        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-realtime")
                .taskInstanceId(42)
                .jobId("job-realtime")
                .deploymentMode("LOCAL_MINICLUSTER")
                .submittedAt(100L)
                .build();
        ExecutionSnapshot snapshot = ExecutionSnapshot.builder()
                .snapshotRecords(12L)
                .incrementalRecords(3L)
                .committedRecords(15L)
                .metricsState("AVAILABLE")
                .collectedAt(200L)
                .streamReading(true)
                .schemaTablesPrepared(1)
                .schemaPreparedTables(Collections.singletonList("target_db.orders_target"))
                .tables(Collections.singletonList(TableMetrics.builder()
                        .sourceTable("source_db.orders")
                        .sinkTable("target_db.orders_target")
                        .snapshotRecords(12L)
                        .incrementalRecords(3L)
                        .committedRecords(15L)
                        .build()))
                .build();
        TableMapping mapping = TableMapping.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .build();

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull()))
                .thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.FINISHED);
        when(metricsCollector.collect(handle)).thenReturn(snapshot);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        coordinator.execute(pipeline, Collections.singletonList(mapping), null, null, true);

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher, times(2)).publish(reports.capture());
        DataSyncReportRequest finalReport = reports.getAllValues().get(1);
        assertEquals(3, finalReport.getSummary().getExecutionSummary().getStages().size());
        assertEquals("STREAMING", finalReport.getSummary().getExecutionSummary().getPhase());
        assertEquals("FINISHED", finalReport.getSummary().getExecutionSummary().getStages().get(2).getStatus());
    }

    @Test
    void publishesCheckpointAndRecoveryLineageWithTheFinalReport() throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);

        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);

        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-restored")
                .taskInstanceId(42)
                .jobId("job-restored")
                .deploymentMode("LOCAL_MINICLUSTER")
                .submittedAt(100L)
                .build();
        ExecutionSnapshot snapshot = ExecutionSnapshot.builder()
                .metricsState("AVAILABLE")
                .collectedAt(200L)
                .build();
        RecoveryPointSnapshot checkpoint = RecoveryPointSnapshot.builder()
                .recoveryPointId("source-execution:checkpoint:12")
                .checkpointId("12")
                .recoveryType("CHECKPOINT")
                .restorePath("file:///checkpoints/chk-12")
                .completedAt(300L)
                .build();

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42),
                org.mockito.ArgumentMatchers.eq("file:///checkpoints/chk-12"))).thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.FINISHED);
        when(executionService.getLatestCompletedCheckpoint(handle)).thenReturn(checkpoint);
        when(metricsCollector.collect(handle)).thenReturn(snapshot);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        coordinator.execute(pipeline, "file:///checkpoints/chk-12", "source-execution:checkpoint:12");

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher, times(2)).publish(reports.capture());
        DataSyncReportRequest finalReport = reports.getAllValues().get(1);
        assertEquals("source-execution:checkpoint:12", finalReport.getRecoveredFromRecoveryPointId());
        assertEquals("source-execution:checkpoint:12", finalReport.getRecoveryPoint().getRecoveryPointId());
        assertEquals("file:///checkpoints/chk-12", finalReport.getRecoveryPoint().getRestorePath());
        verify(executionService).submit(any(), any(),
                org.mockito.ArgumentMatchers.eq(42),
                org.mockito.ArgumentMatchers.eq("file:///checkpoints/chk-12"));
    }

    @Test
    void marksReusedTableMetricsStaleAndPreservesTheirCollectionTime() throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);

        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);

        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-stale")
                .taskInstanceId(42)
                .jobId("job-stale")
                .deploymentMode("LOCAL_MINICLUSTER")
                .submittedAt(100L)
                .build();
        ExecutionSnapshot available = ExecutionSnapshot.builder()
                .readRecords(10L)
                .committedRecords(8L)
                .metricsState("AVAILABLE")
                .collectedAt(200L)
                .tables(Collections.singletonList(TableMetrics.builder()
                        .sourceTable("db.orders")
                        .sinkTable("db.orders")
                        .metricsState("AVAILABLE")
                        .readRecords(10L)
                        .committedRecords(8L)
                        .build()))
                .build();
        ExecutionSnapshot unavailable = ExecutionSnapshot.builder()
                .metricsState("UNAVAILABLE")
                .errorMessage("REST temporarily unavailable")
                .collectedAt(300L)
                .build();

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull()))
                .thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.FINISHED);
        when(metricsCollector.collect(handle)).thenReturn(available, unavailable);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        coordinator.execute(pipeline);

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher, times(2)).publish(reports.capture());
        DataSyncReportRequest finalReport = reports.getAllValues().get(1);

        assertEquals("STALE", finalReport.getMetricsState());
        assertEquals(200L, finalReport.getCollectedAt());
        assertEquals(1, finalReport.getTables().size());
        assertEquals("STALE", finalReport.getTables().get(0).getMetricsState());
        verify(executionService).release(handle);
    }
}
