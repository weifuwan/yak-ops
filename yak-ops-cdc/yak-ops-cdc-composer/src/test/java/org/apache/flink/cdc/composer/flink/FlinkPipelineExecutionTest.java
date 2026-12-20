package org.apache.flink.cdc.composer.flink;

import org.apache.flink.configuration.Configuration;
import org.apache.flink.configuration.PipelineOptions;
import org.apache.flink.runtime.jobgraph.JobGraph;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;

import org.junit.jupiter.api.Test;

import java.net.URL;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for dependencies attached to directly submitted MiniCluster JobGraphs. */
class FlinkPipelineExecutionTest {

    @Test
    void shouldAttachConfiguredPipelineJarsToJobGraph() throws Exception {
        Configuration configuration = new Configuration();
        URL mysql = new URL("file:/opt/yak-ops/plugins/cdc/mysql/mysql-connector.jar");
        URL jdbc = new URL("file:/opt/yak-ops/plugins/cdc/jdbc/jdbc-connector.jar");
        configuration.set(PipelineOptions.JARS, List.of(mysql.toExternalForm()));
        configuration.set(PipelineOptions.CLASSPATHS, List.of("file:/opt/yak-ops/udfs/"));

        try (StreamExecutionEnvironment environment =
                StreamExecutionEnvironment.getExecutionEnvironment(configuration)) {
            FlinkEnvironmentUtils.addJar(environment, List.of(mysql, jdbc));
            FlinkEnvironmentUtils.addJar(environment, jdbc);
            environment.fromData(1).print();
            FlinkPipelineExecution execution =
                    new FlinkPipelineExecution(environment, "pipeline-jars-regression", true);

            JobGraph graph = execution.getJobGraph();

            assertEquals(2, graph.getUserJars().size());
            assertTrue(graph.getUserJars().get(0).toString().endsWith("/mysql-connector.jar"));
            assertTrue(graph.getUserJars().get(1).toString().endsWith("/jdbc-connector.jar"));
            assertEquals("file:/opt/yak-ops/udfs/", graph.getClasspaths().get(0).toString());
        }
    }
}
