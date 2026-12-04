package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.plugin.task.datasync.pipeline.TableMapping;

import java.util.Collections;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * Stable runtime metadata for one submitted Flink job.
 *
 * <p>Table mappings are attached once by the coordinator before monitoring starts.
 */
@Getter
@Builder
@AllArgsConstructor
public class ExecutionHandle {

    private final String executionId;

    private final int taskInstanceId;

    private final String jobId;

    private final String deploymentMode;

    private final String clusterId;

    private final String restEndpoint;

    private final long submittedAt;

    @Builder.Default
    private List<TableMapping> tableMappings = Collections.emptyList();

    public void setTableMappings(List<TableMapping> tableMappings) {
        this.tableMappings = tableMappings == null || tableMappings.isEmpty()
                ? Collections.emptyList()
                : List.copyOf(tableMappings);
    }
}
