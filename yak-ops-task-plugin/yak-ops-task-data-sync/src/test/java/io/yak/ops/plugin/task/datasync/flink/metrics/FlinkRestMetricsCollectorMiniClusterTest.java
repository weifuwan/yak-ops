package io.yak.ops.plugin.task.datasync.flink.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import io.yak.ops.common.metrics.DataSyncTaskMetrics;
import io.yak.ops.common.logging.TaskLogRegistry;
import io.yak.ops.extract.master.transportor.DataSyncReportAck;
import io.yak.ops.extract.master.transportor.DataSyncReportRequest;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.execution.ExecutionCoordinator;
import io.yak.ops.plugin.task.datasync.execution.ExecutionHandle;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.execution.ExecutionState;
import io.yak.ops.plugin.task.datasync.execution.MiniClusterExecutionService;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.TableMetrics;
import io.yak.ops.plugin.task.datasync.report.ReportPublisher;

import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;
import org.apache.flink.cdc.connectors.jdbc.reader.JdbcSourceReaderMetrics;
import org.apache.flink.cdc.connectors.mysql.source.metrics.MySqlSourceReaderMetrics;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.streaming.api.functions.sink.RichSinkFunction;
import org.apache.flink.streaming.api.functions.source.RichParallelSourceFunction;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import io.debezium.data.Envelope;
import io.debezium.relational.TableId;

/**
 * Exercises the production MiniCluster execution service and production REST metrics collector
 * together, including the namespace/schema/table metric groups used by the CDC source and JDBC sink.
 */
class FlinkRestMetricsCollectorMiniClusterTest {

    private static final long SOURCE_HOLD_MILLIS = 10_000L;
    private static final long TIMEOUT_SECONDS = 30L;

    @Test
    void collectsSingleTableSourceAndSinkMetricsWhileRunningAndAfterFinished() throws Exception {
        MiniClusterExecutionService executionService =
                new MiniClusterExecutionService();
        FlinkRestMetricsCollector metricsCollector =
                new FlinkRestMetricsCollector();
        ExecutionHandle handle = executionService.submit(
                createPipeline(SOURCE_HOLD_MILLIS), "execution-mini-cluster-metrics", 1);

        try {
            ExecutionSnapshot runningSnapshot =
                    awaitAvailableSnapshot(metricsCollector, handle);
            assertEquals(ExecutionState.RUNNING, executionService.queryState(handle));
            assertMetrics(runningSnapshot);

            awaitState(executionService, handle, ExecutionState.FINISHED);

            ExecutionSnapshot finalSnapshot = metricsCollector.collect(handle);
            assertMetrics(finalSnapshot);
        } finally {
            executionService.release(handle);
        }
    }


    @Test
    void publishesIndependentFinalMetricsForRepeatedFastFinishingBatchJobs() throws Exception {
        MiniClusterExecutionService executionService = new MiniClusterExecutionService();
        FlinkRestMetricsCollector metricsCollector = new FlinkRestMetricsCollector();
        TableMapping mapping = TableMapping.builder()
                .sourceTable("source_db.orders")
                .sinkTable("db.orders")
                .build();

        for (int run = 0; run < 2; run++) {
            TaskExecutionContext context = new TaskExecutionContext();
            context.setTaskInstanceId(42);
            List<DataSyncReportRequest> reports = new CopyOnWriteArrayList<>();
            ReportPublisher reportPublisher = request -> {
                reports.add(request);
                return DataSyncReportAck.accepted("ACCEPTED", request.getSequence());
            };
            ExecutionCoordinator coordinator = new ExecutionCoordinator(
                    context, executionService, metricsCollector, reportPublisher);

            coordinator.execute(
                    createJdbcMetricsPipeline(2_006L),
                    Collections.singletonList(mapping),
                    null,
                    null,
                    ExecutionMode.BATCH);

            DataSyncReportRequest finalReport = reports.stream()
                    .filter(report -> "FINAL".equals(report.getReportType()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(finalReport);
            assertEquals("FINISHED", finalReport.getExecutionState());
            assertEquals("AVAILABLE", finalReport.getMetricsState());
            assertEquals(2_006L, finalReport.getSummary().getReadRecords());
            assertEquals(2_006L, finalReport.getSummary().getSnapshotRecords());
            assertEquals(2_006L, finalReport.getSummary().getCommittedRecords());
            assertEquals(1, finalReport.getTables().size());
            assertEquals("source_db.orders", finalReport.getTables().get(0).getSourceTable());
            assertEquals("db.orders", finalReport.getTables().get(0).getSinkTable());
            assertEquals(2_006L, finalReport.getTables().get(0).getReadRecords());
            assertEquals(2_006L, finalReport.getTables().get(0).getCommittedRecords());
        }
    }

    private static FlinkPipelineExecution createJdbcMetricsPipeline(long recordCount) {
        StreamExecutionEnvironment environment =
                StreamExecutionEnvironment.createLocalEnvironment(1, new Configuration());
        environment.setParallelism(1);
        environment.disableOperatorChaining();
        environment.addSource(new JdbcMetricsSource(recordCount))
                .name("jdbc-batch-metrics-source")
                .setParallelism(1)
                .addSink(new TableMetricsSink())
                .name("data-sync-metrics-sink")
                .setParallelism(1);
        return new FlinkPipelineExecution(environment, "jdbc-batch-metrics-integration", true);
    }

    private static FlinkPipelineExecution createPipeline(long sourceHoldMillis) {
        return createPipeline(sourceHoldMillis, 7L);
    }

    private static FlinkPipelineExecution createPipeline(long sourceHoldMillis, long recordCount) {
        StreamExecutionEnvironment environment =
                StreamExecutionEnvironment.createLocalEnvironment(1, new Configuration());
        environment.setParallelism(1);
        environment.disableOperatorChaining();
        environment.addSource(new TableMetricsSource(sourceHoldMillis, recordCount))
                .name("data-sync-metrics-source")
                .setParallelism(1)
                .addSink(new TableMetricsSink())
                .name("data-sync-metrics-sink")
                .setParallelism(1);
        return new FlinkPipelineExecution(environment, "data-sync-metrics-integration", true);
    }

    private static ExecutionSnapshot awaitAvailableSnapshot(
                                                                    FlinkRestMetricsCollector metricsCollector,
                                                                    ExecutionHandle handle) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        Exception lastException = null;
        ExecutionSnapshot lastSnapshot = null;
        while (System.nanoTime() < deadline) {
            try {
                lastSnapshot = metricsCollector.collect(handle);
                if ("AVAILABLE".equals(lastSnapshot.getMetricsState())
                        && !lastSnapshot.getTables().isEmpty()) {
                    return lastSnapshot;
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw exception;
            } catch (Exception exception) {
                lastException = exception;
            }
            Thread.sleep(250L);
        }
        AssertionError failure = new AssertionError(
                "Timed out waiting for production Flink REST metrics; last metrics state="
                        + (lastSnapshot == null ? "<no snapshot>" : lastSnapshot.getMetricsState()));
        if (lastException != null) {
            failure.initCause(lastException);
        }
        throw failure;
    }

    private static void awaitState(
                                   MiniClusterExecutionService executionService,
                                   ExecutionHandle handle,
                                   ExecutionState expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        ExecutionState actual = executionService.queryState(handle);
        while (actual != expected && System.nanoTime() < deadline) {
            Thread.sleep(100L);
            actual = executionService.queryState(handle);
        }
        assertEquals(expected, actual);
    }

    private static void assertMetrics(ExecutionSnapshot snapshot) {
        assertNotNull(snapshot);
        assertEquals("AVAILABLE", snapshot.getMetricsState());
        assertEquals(7L, snapshot.getReadRecords());
        assertEquals(3L, snapshot.getSnapshotRecords());
        assertEquals(4L, snapshot.getIncrementalRecords());
        assertEquals(2L, snapshot.getInsertRecords());
        assertEquals(1L, snapshot.getUpdateRecords());
        assertEquals(1L, snapshot.getDeleteRecords());
        assertEquals(7L, snapshot.getCommittedRecords());

        assertEquals(1, snapshot.getTables().size());
        TableMetrics table = snapshot.getTables().get(0);
        assertEquals("db.orders", table.getSourceTable());
        assertEquals("db.orders", table.getSinkTable());
        assertEquals("AVAILABLE", table.getMetricsState());
        assertEquals(7L, table.getReadRecords());
        assertEquals(3L, table.getSnapshotRecords());
        assertEquals(4L, table.getIncrementalRecords());
        assertEquals(2L, table.getInsertRecords());
        assertEquals(1L, table.getUpdateRecords());
        assertEquals(1L, table.getDeleteRecords());
        assertEquals(7L, table.getCommittedRecords());
    }

    /** Exercises the production bounded JDBC reader counters without an external database. */
    private static final class JdbcMetricsSource extends RichParallelSourceFunction<Long> {

        private final long recordCount;
        private volatile boolean running = true;

        private JdbcMetricsSource(long recordCount) {
            this.recordCount = recordCount;
        }

        @Override
        public void run(SourceContext<Long> context) {
            JdbcSourceReaderMetrics metrics =
                    new JdbcSourceReaderMetrics(getRuntimeContext().getMetricGroup());
            org.apache.flink.cdc.common.event.TableId table =
                    org.apache.flink.cdc.common.event.TableId.tableId("source_db", "orders");
            metrics.registerTable(table);
            for (long record = 0; record < recordCount && running; record++) {
                synchronized (context.getCheckpointLock()) {
                    context.collect(record);
                    metrics.recordRead(table);
                }
            }
            metrics.logSummary();
        }

        @Override
        public void cancel() {
            running = false;
        }
    }

    private static final class TableMetricsSource extends RichParallelSourceFunction<Long> {

        private final long holdMillis;
        private final long recordCount;
        private volatile boolean running = true;

        private TableMetricsSource(long holdMillis, long recordCount) {
            this.holdMillis = holdMillis;
            this.recordCount = recordCount;
        }

        @Override
        public void run(SourceContext<Long> context) throws Exception {
            MetricGroup root = getRuntimeContext().getMetricGroup();
            MySqlSourceReaderMetrics sourceMetrics = new MySqlSourceReaderMetrics(root);
            sourceMetrics.registerMetrics();
            TableId tableId = new TableId("db", null, "orders");

            for (long record = 0; record < recordCount && running; record++) {
                synchronized (context.getCheckpointLock()) {
                    context.collect(record);
                    if (record < 3L) {
                        sourceMetrics.recordDataChange(tableId, Envelope.Operation.READ);
                    } else if (record < 5L) {
                        sourceMetrics.recordDataChange(tableId, Envelope.Operation.CREATE);
                    } else if (record == 5L) {
                        sourceMetrics.recordDataChange(tableId, Envelope.Operation.UPDATE);
                    } else {
                        sourceMetrics.recordDataChange(tableId, Envelope.Operation.DELETE);
                    }
                }
            }

            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(holdMillis);
            while (running && System.nanoTime() < deadline) {
                Thread.sleep(50L);
            }
        }

        @Override
        public void cancel() {
            running = false;
        }
    }

    private static final class TableMetricsSink extends RichSinkFunction<Long> {

        private transient Counter committedRecords;
        private transient Counter tableCommittedRecords;
        private transient LongAdder executionCommittedCounter;
        private transient LongAdder executionTableCommittedCounter;

        @Override
        public void invoke(Long value, Context context) {
            if (committedRecords == null) {
                MetricGroup root = getRuntimeContext().getMetricGroup();
                committedRecords = root.counter("numCommittedRecords");
                tableCommittedRecords = root.addGroup("namespace", "")
                        .addGroup("schema", "db")
                        .addGroup("table", "orders")
                        .counter("numCommittedRecords");
                Map<String, String> variables = root.getAllVariables();
                DataSyncTaskMetrics executionMetrics = DataSyncExecutionMetricsRegistry.registerSink(
                        TaskLogRegistry.jobIdFromMetricVariables(variables), variables);
                executionCommittedCounter = executionMetrics.counter("numCommittedRecords");
                executionTableCommittedCounter = executionMetrics.tableCounter(
                        "numCommittedRecords", "", "db", "orders");
            }
            committedRecords.inc();
            tableCommittedRecords.inc();
            executionCommittedCounter.increment();
            executionTableCommittedCounter.increment();
        }
    }
}
