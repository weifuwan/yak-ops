package io.yak.ops.plugin.task.datasync.metrics;

import io.yak.ops.extract.master.transportor.DataSyncSourceOffset;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Raw Flink observations before counter aggregation. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataSyncRawMetrics {

    @Builder.Default
    private Map<String, Long> counters = Collections.emptyMap();

    @Builder.Default
    private List<DataSyncSourceOffset> sourceOffsets = Collections.emptyList();

    public static DataSyncRawMetrics ofCounters(Map<String, Long> counters) {
        return DataSyncRawMetrics.builder().counters(counters).build();
    }
}
