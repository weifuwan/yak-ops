package io.yak.ops.plugin.task.datasync.flink.metrics;

import io.yak.ops.extract.master.transportor.DataSyncSourceOffset;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Raw Flink observations before execution snapshot assembly. */
record RawFlinkMetrics(Map<String, Long> counters, List<DataSyncSourceOffset> sourceOffsets, int failedEndpoints) {

    RawFlinkMetrics(Map<String, Long> counters, List<DataSyncSourceOffset> sourceOffsets) {
        this(counters, sourceOffsets, 0);
    }

    RawFlinkMetrics {
        counters = counters == null ? Collections.emptyMap() : counters;
        sourceOffsets = sourceOffsets == null ? Collections.emptyList() : sourceOffsets;
    }

    static RawFlinkMetrics ofCounters(Map<String, Long> counters) {
        return new RawFlinkMetrics(counters, Collections.emptyList());
    }
}
