package io.yak.ops.plugin.task.datasync.flink.metrics;

import io.yak.ops.extract.master.transportor.DataSyncSourceOffset;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Raw Flink observations before execution snapshot assembly. */
final class RawFlinkMetrics {
    private final Map<String, Long> counters;
    private final List<DataSyncSourceOffset> sourceOffsets;
    private final int failedEndpoints;

    RawFlinkMetrics(Map<String, Long> counters, List<DataSyncSourceOffset> sourceOffsets, int failedEndpoints) {
        this.counters = counters == null ? Collections.<String, Long>emptyMap() : counters;
        this.sourceOffsets = sourceOffsets == null ? Collections.<DataSyncSourceOffset>emptyList() : sourceOffsets;
        this.failedEndpoints = failedEndpoints;
    }

    RawFlinkMetrics(Map<String, Long> counters, List<DataSyncSourceOffset> sourceOffsets) {
        this(counters, sourceOffsets, 0);
    }

    Map<String, Long> counters() { return counters; }
    List<DataSyncSourceOffset> sourceOffsets() { return sourceOffsets; }
    int failedEndpoints() { return failedEndpoints; }

    static RawFlinkMetrics ofCounters(Map<String, Long> counters) {
        return new RawFlinkMetrics(counters, Collections.<DataSyncSourceOffset>emptyList());
    }
}
