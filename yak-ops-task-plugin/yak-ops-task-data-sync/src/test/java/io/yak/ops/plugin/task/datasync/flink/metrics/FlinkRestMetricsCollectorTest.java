package io.yak.ops.plugin.task.datasync.flink.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.plugin.task.datasync.execution.ExecutionHandle;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.TableMetrics;
import org.apache.flink.cdc.connectors.base.source.metrics.SourceOffset;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

class FlinkRestMetricsCollectorTest {

    @Test
    void boundsEncodedRequestsAndRejectsAnOversizedId() throws Exception {
        String endpoint = "http://localhost/metrics";
        List<String> ids = IntStream.range(0, 1500)
                .mapToObj(i -> "source.namespace.db.schema.custom.table.订单 +&" + i + ".numSnapshotRecords")
                .toList();
        List<String> urls = MetricRequests.urls(endpoint, ids);
        assertTrue(urls.stream().allMatch(url -> url.length() <= MetricRequests.MAX_URL_BYTES));
        assertEquals(ids, urls.stream()
                .flatMap(url -> java.util.Arrays.stream(url.substring(endpoint.length() + 5).split(",")))
                .map(id -> URLDecoder.decode(id, StandardCharsets.UTF_8)).toList());
        assertEquals(2, MetricRequests.urls(endpoint, java.util.Collections.nCopies(
                MetricRequests.MAX_IDS + 1, "x")).size());
        assertThrows(IOException.class, () -> MetricRequests.urls(endpoint, List.of("x".repeat(4000))));
    }

    @Test
    void discardsIncompleteVertexAndRecoversAllTablesOnNextRound() throws Exception {
        AtomicBoolean fail = new AtomicBoolean(true);
        AtomicInteger requests = new AtomicInteger();
        String source = IntStream.range(0, 300)
                .mapToObj(i -> "{\"id\":\"source.namespace.db.schema..table.orders_" + i + ".numSnapshotRecords\"}")
                .collect(Collectors.joining(",", "[", "]"));
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getRawQuery();
            int status = 200;
            String body;
            if (path.equals("/jobs/test")) {
                body = "{\"vertices\":[{\"id\":\"source\",\"parallelism\":2},{\"id\":\"sink\"}]}";
            } else if (path.endsWith("/jm-operator-metrics")) {
                body = "[]";
            } else if (path.contains("/sink/")) {
                body = "[{\"id\":\"numCommittedRecords\",\"value\":\"20\"}]";
            } else if (query == null) {
                body = source;
            } else if (exchange.getRequestURI().toASCIIString().length() > 3500
                    || (path.contains("/subtasks/1/") && fail.get() && query.contains("orders_150."))) {
                status = 404;
                body = "{\"errors\":[\"bad-request\"]}";
            } else {
                requests.incrementAndGet();
                body = metricValues("source", path.contains("/subtasks/1/") ? 1 : 0, query.substring(4).split(","));
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (java.io.OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        try {
            ExecutionHandle handle = ExecutionHandle.builder().executionId("test-large").jobId("test")
                    .restEndpoint("http://127.0.0.1:" + server.getAddress().getPort()).build();
            FlinkRestMetricsCollector collector = new FlinkRestMetricsCollector();
            ExecutionSnapshot partial = collector.collect(handle);
            assertEquals("PARTIAL", partial.getMetricsState());
            assertNull(partial.getReadRecords());
            assertEquals(20L, partial.getCommittedRecords());
            assertTrue(requests.get() > 2);

            fail.set(false);
            ExecutionSnapshot recovered = collector.collect(handle);
            assertEquals("AVAILABLE", recovered.getMetricsState());
            assertEquals(9000L, recovered.getReadRecords());
            assertEquals(300, recovered.getTables().size());
            assertNull(recovered.getErrorMessage());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aggregatesCountersAcrossSubtasksInsteadOfOverwritingMetricIds() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body;
            if ("/jobs/job-1".equals(path)) {
                body = "{\"jid\":\"job-1\",\"name\":\"data-sync-test\",\"state\":\"RUNNING\","
                        + "\"vertices\":[{\"id\":\"source\",\"parallelism\":2},"
                        + "{\"id\":\"sink\",\"parallelism\":2}]}";
            } else if (path.endsWith("/jm-operator-metrics")) {
                String[] segments = path.split("/");
                String vertex = segments[4];
                String query = exchange.getRequestURI().getRawQuery();
                if (query == null) {
                    body = coordinatorMetricList(vertex);
                } else {
                    String requested = URLDecoder.decode(
                            query.substring("get=".length()), StandardCharsets.UTF_8.name());
                    body = coordinatorMetricValues(vertex, requested.split(","));
                }
            } else {
                String[] segments = path.split("/");
                String vertex = segments[4];
                int subtask = Integer.parseInt(segments[6]);
                String query = exchange.getRequestURI().getRawQuery();
                if (query == null) {
                    body = metricList(vertex);
                } else {
                    String requested = URLDecoder.decode(
                            query.substring("get=".length()), StandardCharsets.UTF_8.name());
                    body = metricValues(vertex, subtask, requested.split(","));
                }
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (java.io.OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
            ExecutionHandle handle = ExecutionHandle.builder()
                    .executionId("execution-1")
                    .jobId("job-1")
                    .restEndpoint(endpoint)
                    .build();

            ExecutionSnapshot snapshot =
                    new FlinkRestMetricsCollector().collect(handle);

            assertEquals(39L, snapshot.getReadRecords());
            assertEquals(20L, snapshot.getCommittedRecords());
            assertEquals("AVAILABLE", snapshot.getMetricsState());
            assertEquals(2, snapshot.getSourceOffsets().size());
            assertEquals("BINLOG", snapshot.getSourceOffsets().get(0).getOffsetType());
            assertEquals("binlog.000001:1000", snapshot.getSourceOffsets().get(0).getDisplayValue());
            assertTrue(snapshot.getSourceOffsets().get(0).getSourceKey().contains("source.subtask."));
            assertEquals(1, snapshot.getTables().size());
            TableMetrics table = snapshot.getTables().get(0);
            assertEquals("db.orders", table.getSourceTable());
            assertEquals("db.orders", table.getSinkTable());
            assertEquals(39L, table.getReadRecords());
            assertEquals(20L, table.getCommittedRecords());
            assertEquals("AVAILABLE", table.getMetricsState());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void collectsJobManagerPhaseSchemaAndSnapshotSplitMetrics() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body;
            if ("/jobs/job-1".equals(path)) {
                body = "{\"jid\":\"job-1\",\"name\":\"data-sync-test\",\"state\":\"RUNNING\","
                        + "\"vertices\":[{\"id\":\"source\",\"parallelism\":1},"
                        + "{\"id\":\"sink\",\"parallelism\":1}]}";
            } else if (path.endsWith("/jm-operator-metrics")) {
                String[] segments = path.split("/");
                String query = exchange.getRequestURI().getRawQuery();
                if (query == null) {
                    body = coordinatorMetricList(segments[4]);
                } else {
                    String requested = URLDecoder.decode(
                            query.substring("get=".length()), StandardCharsets.UTF_8.name());
                    body = coordinatorMetricValues(segments[4], requested.split(","));
                }
            } else {
                String[] segments = path.split("/");
                String vertex = segments[4];
                int subtask = Integer.parseInt(segments[6]);
                String query = exchange.getRequestURI().getRawQuery();
                if (query == null) {
                    body = metricList(vertex);
                } else {
                    String requested = URLDecoder.decode(
                            query.substring("get=".length()), StandardCharsets.UTF_8.name());
                    body = metricValues(vertex, subtask, requested.split(","));
                }
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (java.io.OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
            ExecutionHandle handle = ExecutionHandle.builder()
                    .executionId("execution-phase")
                    .jobId("job-1")
                    .restEndpoint(endpoint)
                    .build();

            ExecutionSnapshot snapshot =
                    new FlinkRestMetricsCollector().collect(handle);

            assertEquals(Boolean.TRUE, snapshot.getSnapshotting());
            assertEquals(Boolean.FALSE, snapshot.getStreamReading());
            assertEquals(1, snapshot.getSourceTablesTotal());
            assertEquals(1, snapshot.getSchemaTablesPrepared());
            assertTrue(snapshot.getSchemaPreparedTables().contains("target_db.orders_target"));
            assertEquals(1, snapshot.getTableSplits().size());
            assertEquals("db.orders", snapshot.getTableSplits().get(0).getTableIdentifier());
            assertEquals(10L, snapshot.getTableSplits().get(0).getPlannedSplits());
            assertEquals(2L, snapshot.getTableSplits().get(0).getCompletedSplits());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void keepsCoordinatorPhaseMetricsWhenSubtaskMetricsAreNotReady() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/jobs/job-1".equals(path)) {
                String body = "{\"jid\":\"job-1\",\"name\":\"data-sync-test\","
                        + "\"state\":\"RUNNING\",\"vertices\":["
                        + "{\"id\":\"source\",\"parallelism\":1},"
                        + "{\"id\":\"sink\",\"parallelism\":1}]}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (java.io.OutputStream output = exchange.getResponseBody()) {
                    output.write(bytes);
                }
                return;
            }

            String body;
            int status;
            if (path.endsWith("/jm-operator-metrics")) {
                String[] segments = path.split("/");
                String query = exchange.getRequestURI().getRawQuery();
                if (query == null) {
                    body = coordinatorMetricList(segments[4]);
                } else {
                    String requested = URLDecoder.decode(
                            query.substring("get=".length()), StandardCharsets.UTF_8.name());
                    body = coordinatorMetricValues(segments[4], requested.split(","));
                }
                status = 200;
            } else {
                body = "{\"errors\":[\"Task vertex is still initializing\"]}";
                status = 500;
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (java.io.OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
            ExecutionHandle handle = ExecutionHandle.builder()
                    .executionId("execution-initializing")
                    .jobId("job-1")
                    .restEndpoint(endpoint)
                    .build();

            ExecutionSnapshot snapshot =
                    new FlinkRestMetricsCollector().collect(handle);

            assertEquals(Boolean.TRUE, snapshot.getSnapshotting());
            assertEquals(1, snapshot.getSchemaTablesPrepared());
            assertTrue(snapshot.getSchemaPreparedTables().contains("target_db.orders_target"));
            assertEquals("PARTIAL", snapshot.getMetricsState());
        } finally {
            server.stop(0);
        }
    }


    @Test
    void includesVertexAndSubtaskWhenMetricEndpointsFail() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            boolean jobDetails = "/jobs/job-1".equals(path);
            String body = jobDetails
                    ? "{\"jid\":\"job-1\",\"vertices\":[{\"id\":\"source\",\"parallelism\":1}]}"
                    : "{\"errors\":[\"metrics are not ready\"]}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(jobDetails ? 200 : 503, bytes.length);
            try (java.io.OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
            ExecutionHandle handle = ExecutionHandle.builder()
                    .executionId("execution-metrics-unavailable")
                    .jobId("job-1")
                    .restEndpoint(endpoint)
                    .build();

            IOException exception = assertThrows(
                    IOException.class,
                    () -> new FlinkRestMetricsCollector().collect(handle));

            assertTrue(exception.getMessage().contains("jobId=job-1"));
            assertTrue(exception.getMessage().contains("vertexId=source"));
            assertTrue(exception.getMessage().contains("subtask=0"));
            assertTrue(exception.getCause().getMessage().contains("HTTP 503"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void includesRestErrorResponseBodyWhenRequestFails() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] bytes = "{\"errors\":[\"Job not found in dispatcher\"]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(404, bytes.length);
            try (java.io.OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
            ExecutionHandle handle = ExecutionHandle.builder()
                    .executionId("execution-404")
                    .jobId("missing-job")
                    .restEndpoint(endpoint)
                    .build();

            IOException exception = assertThrows(
                    IOException.class,
                    () -> new FlinkRestMetricsCollector().collect(handle));

            assertTrue(exception.getMessage().contains("HTTP 404"));
            assertTrue(exception.getMessage().contains("Job not found in dispatcher"));
        } finally {
            server.stop(0);
        }
    }

    private static String coordinatorMetricList(String vertex) {
        if (!"source".equals(vertex)) {
            return "[]";
        }
        return "[{\"id\":\"isSnapshotting\"},"
                + "{\"id\":\"isStreamReading\"},"
                + "{\"id\":\"numTablesSnapshotted\"},"
                + "{\"id\":\"numTablesRemaining\"},"
                + "{\"id\":\"numSchemaTablesPrepared\"},"
                + "{\"id\":\"source.namespace.db.schema..table.orders.numSnapshotSplitsProcessed\"},"
                + "{\"id\":\"source.namespace.db.schema..table.orders.numSnapshotSplitsRemaining\"},"
                + "{\"id\":\"source.namespace.db.schema..table.orders.numSnapshotSplitsFinished\"},"
                + "{\"id\":\"schema.namespace..schema.target_db.table.orders_target.schemaPrepared\"}]";
    }

    private static String coordinatorMetricValues(String vertex, String[] requested) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < requested.length; i++) {
            if (i > 0) {
                json.append(',');
            }
            String metricId = requested[i];
            long value = 0L;
            if ("source".equals(vertex)) {
                if ("isSnapshotting".equals(metricId) || metricId.endsWith(".isSnapshotting")) {
                    value = 1L;
                } else if ("numTablesRemaining".equals(metricId) || metricId.endsWith(".numTablesRemaining")) {
                    value = 1L;
                } else if ("numSchemaTablesPrepared".equals(metricId) || metricId.endsWith(".numSchemaTablesPrepared")) {
                    value = 1L;
                } else if (metricId.endsWith(".numSnapshotSplitsProcessed")) {
                    value = 4L;
                } else if (metricId.endsWith(".numSnapshotSplitsRemaining")) {
                    value = 6L;
                } else if (metricId.endsWith(".numSnapshotSplitsFinished")) {
                    value = 2L;
                } else if (metricId.endsWith(".schemaPrepared")) {
                    value = 1L;
                }
            }
            json.append("{\"id\":\"").append(metricId)
                    .append("\",\"value\":\"").append(value).append("\"}");
        }
        return json.append(']').toString();
    }

    private static String metricList(String vertex) {
        if ("source".equals(vertex)) {
            return "[{\"id\":\"numSnapshotRecords\"},"
                    + "{\"id\":\"numInsertDMLRecords\"},"
                    + "{\"id\":\"numUpdateDMLRecords\"},"
                    + "{\"id\":\"numDeleteDMLRecords\"},"
                    + "{\"id\":\"source.namespace.db.schema..table.orders.numSnapshotRecords\"},"
                    + "{\"id\":\"source.namespace.db.schema..table.orders.numInsertDMLRecords\"},"
                    + "{\"id\":\"source.namespace.db.schema..table.orders.numUpdateDMLRecords\"},"
                    + "{\"id\":\"source.namespace.db.schema..table.orders.numDeleteDMLRecords\"},"
                    + "{\"id\":\"yakOpsSourceOffset\"}]";
        }
        return "[{\"id\":\"numCommittedRecords\"},"
                + "{\"id\":\"sink.namespace..schema.db.table.orders.numCommittedRecords\"}]";
    }

    private static String metricValues(String vertex, int subtask, String[] requested) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < requested.length; i++) {
            if (i > 0) {
                json.append(',');
            }
            String metricName = requested[i].substring(requested[i].lastIndexOf('.') + 1);
            String value;
            if ("source".equals(vertex) && "yakOpsSourceOffset".equals(metricName)) {
                SourceOffset offset = new SourceOffset(
                        "BINLOG",
                        "server=mysql",
                        "binlog.000001:" + (1000 + subtask * 100),
                        String.valueOf(4_295_000_000L + subtask * 100L),
                        "BINLOG_COORDINATE");
                value = offset.toMetricValue();
            } else if ("source".equals(vertex)) {
                value = String.valueOf(sourceValue(metricName, subtask));
            } else {
                value = String.valueOf("numCommittedRecords".equals(metricName)
                        ? (subtask == 0 ? 8L : 12L)
                        : 0L);
            }
            json.append("{\"id\":\"").append(requested[i])
                    .append("\",\"value\":\"").append(value).append("\"}");
        }
        return json.append(']').toString();
    }

    private static long sourceValue(String metric, int subtask) {
        if ("numSnapshotRecords".equals(metric)) {
            return subtask == 0 ? 10L : 20L;
        }
        if ("numInsertDMLRecords".equals(metric)) {
            return subtask == 0 ? 2L : 3L;
        }
        if ("numUpdateDMLRecords".equals(metric)) {
            return subtask == 0 ? 1L : 2L;
        }
        if ("numDeleteDMLRecords".equals(metric)) {
            return subtask == 0 ? 0L : 1L;
        }
        return 0L;
    }
}
