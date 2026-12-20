package org.apache.flink.cdc.composer.flink;

import org.apache.flink.configuration.Configuration;
import org.apache.flink.configuration.PipelineOptions;
import org.apache.flink.runtime.jobgraph.JobGraph;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for dependencies attached to directly submitted MiniCluster JobGraphs. */
class FlinkPipelineExecutionTest {

    @Test
    void shouldAttachConfiguredPipelineJarsToJobGraph() {
        Configuration configuration = new Configuration();
        configuration.set(
                PipelineOptions.JARS,
                Arrays.asList(
                        "file:/opt/yak-ops/plugins/cdc/mysql/mysql-connector.jar",
                        "file:/opt/yak-ops/plugins/cdc/jdbc/jdbc-connector.jar"));

        StreamExecutionEnvironment environment =
                StreamExecutionEnvironment.getExecutionEnvironment(configuration);
        FlinkPipelineExecution execution =
                new FlinkPipelineExecution(environment, "pipeline-jars-regression", true);

        JobGraph jobGraph = execution.getJobGraph();

        assertEquals(2, jobGraph.getUserJars().size());
        assertTrue(
                jobGraph.getUserJars().stream()
                        .anyMatch(path -> path.toString().endsWith("/mysql-connector.jar")));
        assertTrue(
                jobGraph.getUserJars().stream()
                        .anyMatch(path -> path.toString().endsWith("/jdbc-connector.jar")));
    }
}
