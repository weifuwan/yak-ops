package org.apache.flink.cdc.composer.flink;

import org.apache.flink.cdc.composer.PipelineExecution;
import org.apache.flink.client.deployment.executors.PipelineExecutorUtils;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.core.execution.JobClient;
import org.apache.flink.runtime.jobgraph.JobGraph;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;

import java.net.MalformedURLException;
import java.util.function.Consumer;

/**
 * A pipeline execution that run the defined pipeline via Flink's {@link
 * StreamExecutionEnvironment}.
 */
public class FlinkPipelineExecution implements PipelineExecution {

    private final StreamExecutionEnvironment env;
    private final String jobName;
    private final boolean isBlocking;

    public FlinkPipelineExecution(
            StreamExecutionEnvironment env, String jobName, boolean isBlocking) {
        this.env = env;
        this.jobName = jobName;
        this.isBlocking = isBlocking;
    }

    @Override
    public ExecutionInfo execute() throws Exception {
        return executeManaged(jobClient -> {});
    }

    /**
     * Give the embedding task a cancellation handle as soon as the job is submitted.
     * Waiting for the result preserves the task executor's RUNNING lifecycle.
     */
    public ExecutionInfo executeManaged(Consumer<JobClient> onSubmitted) throws Exception {
        JobClient jobClient = env.executeAsync(jobName);
        onSubmitted.accept(jobClient);
        if (isBlocking) {
            jobClient.getJobExecutionResult().get();
        }
        return new ExecutionInfo(jobClient.getJobID().toString(), jobName);
    }

    /**
     * Builds the translated pipeline using Flink's standard executor utility.
     *
     * <p>Unlike {@code StreamGraph.getJobGraph()}, this path also transfers
     * {@code pipeline.jars}, {@code pipeline.classpaths}, and savepoint settings from the
     * environment configuration to the resulting JobGraph. This is required when the JobGraph is
     * submitted directly to an embedded MiniCluster instead of through Flink's LocalExecutor.
     */
    public JobGraph getJobGraph() {
        try {
            Configuration configuration = (Configuration) env.getConfiguration();
            return PipelineExecutorUtils.getJobGraph(
                    env.getStreamGraph(),
                    configuration,
                    Thread.currentThread().getContextClassLoader());
        } catch (MalformedURLException exception) {
            throw new IllegalStateException(
                    "Failed to resolve Flink pipeline JAR and classpath dependencies", exception);
        }
    }

    public int getParallelism() {
        return env.getParallelism();
    }

    public String getJobName() {
        return jobName;
    }
}
