package io.yak.ops.plugin.task.datasync.flink.metrics;

import io.yak.ops.extract.master.transportor.DataSyncSourceOffset;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Raw Flink observations before execution snapshot assembly. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
final class RawFlinkMetrics {

    @Builder.Default
    private Map<String, Long> counters = Collections.emptyMap();

    @Builder.Default
    private List<DataSyncSourceOffset> sourceOffsets = Collections.emptyList();

    public static RawFlinkMetrics ofCounters(Map<String, Long> counters) {
        return RawFlinkMetrics.builder().counters(counters).build();
    }
}
