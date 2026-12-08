package io.yak.ops.plugin.task.datasync.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.extract.master.transportor.DataSyncReportAck;
import io.yak.ops.extract.master.transportor.DataSyncReportRequest;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;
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

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull(), any()))
                .thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.FINISHED);
        when(metricsCollector.collect(handle)).thenReturn(snapshot);
        when(metricsCollector.collectFinalBatch(handle)).thenReturn(snapshot);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        TableMapping mapping = TableMapping.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .build();
        doThrow(new IllegalStateException("temporary release failure"))
                .doNothing().when(executionService).release(handle);
        coordinator.execute(
                pipeline, Collections.singletonList(mapping), null, null, ExecutionMode.BATCH);
        assertEquals(1, handle.getTableMappings().size());
        assertEquals("source_db.orders", handle.getTableMappings().get(0).getSourceTable());
        assertEquals("target_db.orders_target", handle.getTableMappings().get(0).getSinkTable());

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher, times(1)).publish(reports.capture());
        DataSyncReportRequest finalReport = reports.getAllValues().get(0);
        assertEquals("FINAL", finalReport.getReportType());
        assertEquals("FINISHED", finalReport.getExecutionState());
        assertEquals(1L, finalReport.getSequence());
        assertEquals(100L, finalReport.getSubmittedAt());

        InOrder order = inOrder(reportPublisher, executionService);
        order.verify(reportPublisher).publish(any());
        order.verify(executionService, times(2)).release(handle);
        verify(metricsCollector).collectFinalBatch(handle);
    }

    @Test
    void rejectsSavepointRequestsWhenExecutionIsNotActive() {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);
        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context,
                executionService,
                mock(ExecutionMetricsCollector.class),
                mock(ReportPublisher.class));

        IllegalStateException savepointError =
                assertThrows(IllegalStateException.class, coordinator::triggerSavepoint);
        IllegalStateException stopError =
                assertThrows(IllegalStateException.class, coordinator::stopWithSavepoint);

        assertEquals("CDC execution is not active", savepointError.getMessage());
        assertEquals("CDC execution is not active", stopError.getMessage());
        verify(executionService, never()).triggerSavepoint(any());
        verify(executionService, never()).stopWithSavepoint(any());
    }

    @Test
    void rejectsCheckpointRestoreForBatchExecutionBeforeSubmittingAJob() {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);
        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);

        assertThrows(IllegalArgumentException.class, () -> coordinator.execute(
                pipeline,
                Collections.emptyList(),
                "file:///checkpoints/chk-12",
                "execution-1:checkpoint:12",
                ExecutionMode.BATCH));

        verify(executionService, never()).submit(
                any(), any(), org.mockito.ArgumentMatchers.eq(42), any(), any());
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

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull(), any()))
                .thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.FINISHED);
        when(metricsCollector.collect(handle)).thenReturn(snapshot);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        coordinator.execute(
                pipeline, Collections.singletonList(mapping), null, null, ExecutionMode.STREAMING);

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher, times(1)).publish(reports.capture());
        DataSyncReportRequest finalReport = reports.getAllValues().get(0);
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
                org.mockito.ArgumentMatchers.eq("file:///checkpoints/chk-12"), any())).thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.FINISHED);
        when(executionService.getLatestCompletedCheckpoint(handle)).thenReturn(checkpoint);
        when(metricsCollector.collect(handle)).thenReturn(snapshot);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        coordinator.execute(pipeline, Collections.emptyList(),
                "file:///checkpoints/chk-12", "source-execution:checkpoint:12", ExecutionMode.STREAMING);

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher, times(1)).publish(reports.capture());
        DataSyncReportRequest finalReport = reports.getAllValues().get(0);
        assertEquals("source-execution:checkpoint:12", finalReport.getRecoveredFromRecoveryPointId());
        assertEquals("source-execution:checkpoint:12", finalReport.getRecoveryPoint().getRecoveryPointId());
        assertEquals("file:///checkpoints/chk-12", finalReport.getRecoveryPoint().getRestorePath());
        verify(executionService).submit(any(), any(),
                org.mockito.ArgumentMatchers.eq(42),
                org.mockito.ArgumentMatchers.eq("file:///checkpoints/chk-12"), any());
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

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull(), any()))
                .thenReturn(handle);
        when(executionService.queryState(handle))
                .thenReturn(ExecutionState.RUNNING, ExecutionState.FINISHED);
        when(metricsCollector.collect(handle)).thenReturn(available);
        when(metricsCollector.collectFinalBatch(handle)).thenReturn(unavailable);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        coordinator.execute(pipeline, Collections.emptyList(), null, null, ExecutionMode.BATCH);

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


    @Test
    void preservesLastCommittedRowsWhenBatchMetricSampleIsPartial() throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);

        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);

        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-partial-batch")
                .taskInstanceId(42)
                .jobId("job-partial-batch")
                .deploymentMode("LOCAL_MINICLUSTER")
                .submittedAt(100L)
                .build();
        TableMetrics availableTable = TableMetrics.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .metricsState("AVAILABLE")
                .readRecords(10L)
                .committedRecords(8L)
                .build();
        ExecutionSnapshot available = ExecutionSnapshot.builder()
                .readRecords(10L)
                .snapshotRecords(10L)
                .committedRecords(8L)
                .metricsState("AVAILABLE")
                .collectedAt(200L)
                .tables(Collections.singletonList(availableTable))
                .build();
        TableMetrics partialTable = TableMetrics.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .metricsState("PARTIAL")
                .readRecords(12L)
                .build();
        ExecutionSnapshot partial = ExecutionSnapshot.builder()
                .readRecords(12L)
                .snapshotRecords(12L)
                .metricsState("PARTIAL")
                .collectedAt(300L)
                .tables(Collections.singletonList(partialTable))
                .build();

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull(), any()))
                .thenReturn(handle);
        when(executionService.queryState(handle))
                .thenReturn(ExecutionState.RUNNING, ExecutionState.FINISHED);
        when(metricsCollector.collect(handle)).thenReturn(available);
        when(metricsCollector.collectFinalBatch(handle)).thenReturn(partial);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        coordinator.execute(pipeline, Collections.emptyList(), null, null, ExecutionMode.BATCH);

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher, times(2)).publish(reports.capture());
        DataSyncReportRequest finalReport = reports.getAllValues().get(1);

        assertEquals("PARTIAL", finalReport.getMetricsState());
        assertEquals(12L, finalReport.getSummary().getReadRecords());
        assertEquals(8L, finalReport.getSummary().getCommittedRecords());
        assertEquals(12L, finalReport.getTables().get(0).getReadRecords());
        assertEquals(8L, finalReport.getTables().get(0).getCommittedRecords());
        assertEquals("PARTIAL", finalReport.getTables().get(0).getMetricsState());
    }

    @Test
    void unexpectedExternalCancellationIsNotConfirmedAsUserCancellation() throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);
        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);
        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-external-cancel")
                .taskInstanceId(42)
                .jobId("job-external-cancel")
                .deploymentMode("LOCAL_MINICLUSTER")
                .submittedAt(100L)
                .build();

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull(), any()))
                .thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.CANCELED);
        when(metricsCollector.collectFinalBatch(handle)).thenReturn(ExecutionSnapshot.builder()
                .metricsState("AVAILABLE").collectedAt(200L).build());
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);

        assertThrows(IllegalStateException.class, () -> coordinator.execute(
                pipeline, Collections.emptyList(), null, null, ExecutionMode.BATCH));
        assertFalse(coordinator.isCancellationConfirmed());

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher).publish(reports.capture());
        assertEquals("FINAL", reports.getValue().getReportType());
        assertEquals("CANCELED", reports.getValue().getExecutionState());
        verify(executionService).release(handle);
    }

    @Test
    void confirmsCancellationOnlyAfterRequestedCancelReachesFlink() throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);
        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);
        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-requested-cancel")
                .taskInstanceId(42)
                .jobId("job-requested-cancel")
                .deploymentMode("LOCAL_MINICLUSTER")
                .submittedAt(100L)
                .build();

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull(), any()))
                .thenAnswer(invocation -> {
                    coordinator.cancel();
                    return handle;
                });
        when(executionService.queryState(handle)).thenReturn(ExecutionState.CANCELED);
        when(metricsCollector.collectFinalBatch(handle)).thenReturn(ExecutionSnapshot.builder()
                .metricsState("AVAILABLE").collectedAt(200L).build());
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        coordinator.execute(pipeline, Collections.emptyList(), null, null, ExecutionMode.BATCH);

        assertTrue(coordinator.isCancellationConfirmed());
        verify(executionService).cancel(handle);
        verify(executionService).release(handle);
    }

    @Test
    void coordinatorCannotBeExecutedMoreThanOnce() throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);
        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);
        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-single-use")
                .taskInstanceId(42)
                .jobId("job-single-use")
                .deploymentMode("LOCAL_MINICLUSTER")
                .submittedAt(100L)
                .build();

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull(), any()))
                .thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.FINISHED);
        when(metricsCollector.collectFinalBatch(handle)).thenReturn(ExecutionSnapshot.builder()
                .metricsState("AVAILABLE").collectedAt(200L).build());
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        coordinator.execute(pipeline, Collections.emptyList(), null, null, ExecutionMode.BATCH);

        assertThrows(IllegalStateException.class, () -> coordinator.execute(
                pipeline, Collections.emptyList(), null, null, ExecutionMode.BATCH));
        verify(executionService).submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull(), any());
    }


    @Test
    void usesFinalExecutionCountersWithoutRestRetrying() throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);

        ExecutionService executionService = mock(ExecutionService.class);
        ExecutionMetricsCollector metricsCollector = mock(ExecutionMetricsCollector.class);
        ReportPublisher reportPublisher = mock(ReportPublisher.class);
        FlinkPipelineExecution pipeline = mock(FlinkPipelineExecution.class);

        ExecutionHandle handle = ExecutionHandle.builder()
                .executionId("execution-final-batch-retry")
                .taskInstanceId(42)
                .jobId("job-final-batch-retry")
                .deploymentMode("LOCAL_MINICLUSTER")
                .submittedAt(100L)
                .build();
        TableMapping mapping = TableMapping.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .build();

        TableMetrics partialTable = TableMetrics.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .metricsState("PARTIAL")
                .readRecords(0L)
                .committedRecords(0L)
                .build();
        ExecutionSnapshot partial = ExecutionSnapshot.builder()
                .readRecords(0L)
                .committedRecords(0L)
                .metricsState("PARTIAL")
                .collectedAt(200L)
                .tables(Collections.singletonList(partialTable))
                .build();
        TableMetrics availableTable = TableMetrics.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .metricsState("AVAILABLE")
                .readRecords(2_006L)
                .committedRecords(2_006L)
                .build();
        ExecutionSnapshot available = ExecutionSnapshot.builder()
                .readRecords(2_006L)
                .snapshotRecords(2_006L)
                .committedRecords(2_006L)
                .metricsState("AVAILABLE")
                .collectedAt(400L)
                .tables(Collections.singletonList(availableTable))
                .build();

        when(executionService.submit(any(), any(), org.mockito.ArgumentMatchers.eq(42), isNull(), any()))
                .thenReturn(handle);
        when(executionService.queryState(handle)).thenReturn(ExecutionState.FINISHED);
        when(metricsCollector.collectFinalBatch(handle)).thenReturn(available);
        when(reportPublisher.publish(any()))
                .thenReturn(DataSyncReportAck.accepted("ACCEPTED", 1L));

        ExecutionCoordinator coordinator = new ExecutionCoordinator(
                context, executionService, metricsCollector, reportPublisher);
        coordinator.execute(
                pipeline, Collections.singletonList(mapping), null, null, ExecutionMode.BATCH);

        ArgumentCaptor<DataSyncReportRequest> reports =
                ArgumentCaptor.forClass(DataSyncReportRequest.class);
        verify(reportPublisher, times(1)).publish(reports.capture());
        DataSyncReportRequest finalReport = reports.getValue();

        assertEquals("FINAL", finalReport.getReportType());
        assertEquals("AVAILABLE", finalReport.getMetricsState());
        assertEquals(2_006L, finalReport.getSummary().getReadRecords());
        assertEquals(2_006L, finalReport.getSummary().getCommittedRecords());
        assertEquals(2_006L, finalReport.getTables().get(0).getReadRecords());
        assertEquals(2_006L, finalReport.getTables().get(0).getCommittedRecords());
        verify(metricsCollector).collectFinalBatch(handle);
        verify(executionService).release(handle);
    }
}
