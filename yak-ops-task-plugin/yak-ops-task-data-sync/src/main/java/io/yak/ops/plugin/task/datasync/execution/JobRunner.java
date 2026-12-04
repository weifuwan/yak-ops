package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineBuilder;

import org.apache.flink.cdc.cli.parser.YamlPipelineDefinitionParser;
import org.apache.flink.cdc.common.configuration.Configuration;
import org.apache.flink.cdc.composer.definition.PipelineDef;
import org.apache.flink.cdc.composer.flink.FlinkPipelineComposer;
import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;

import java.util.Collections;
import java.util.concurrent.ExecutionException;

import lombok.extern.slf4j.Slf4j;

/** Builds and submits one DATA_SYNC pipeline execution. */
@Slf4j
public final class JobRunner {

    private final TaskExecutionContext context;
    private final PipelineBuilder pipelineBuilder = new PipelineBuilder();
    private final ExecutionCoordinator coordinator;

    public JobRunner(TaskExecutionContext context) {
        this(context, new ExecutionCoordinator(context));
    }

    public JobRunner(TaskExecutionContext context, ExecutionCoordinator coordinator) {
        this.context = context;
        this.coordinator = coordinator;
    }

    public void execute(DataSyncParameters parameters) throws Exception {
        execute(parameters, null, null);
    }

    public void execute(DataSyncParameters parameters, String restorePath) throws Exception {
        execute(parameters, restorePath, null);
    }

    public void execute(
            DataSyncParameters parameters,
            String restorePath,
            String recoveryPointId) throws Exception {
        if (coordinator.isCancelRequested()) {
            return;
        }

        ExecutionMode executionMode = ExecutionMode.fromRuntimeMode(
                parameters.getDefinition().path("pipeline").path("execution.runtime-mode").asText());
        String pipelineDefinition = pipelineBuilder.build(context, parameters);
        PipelineDef pipeline = new YamlPipelineDefinitionParser().parse(
                pipelineDefinition, new Configuration());
        if (coordinator.isCancelRequested()) {
            return;
        }

        org.apache.flink.configuration.Configuration flinkConfig =
                new org.apache.flink.configuration.Configuration();
        YamlPipelineDefinitionParser.getFlinkConfigFromPipelineDef(pipelineDefinition)
                .forEach(flinkConfig::setString);
        // The embedded MiniCluster must keep its REST endpoint bound to the local host.
        flinkConfig.setString("rest.bind-address", "127.0.0.1");
        // Connector JARs are attached to this job through pipeline.jars. Child-first resolution
        // keeps plugin-private dependencies ahead of the application classpath; Flink's configured
        // parent-first patterns continue to share the Flink and CDC runtime APIs.
        flinkConfig.setString("classloader.resolve-order", "child-first");
        FlinkPipelineComposer composer =
                FlinkPipelineComposer.ofMiniCluster(flinkConfig, Collections.emptyList());
        FlinkPipelineExecution execution = (FlinkPipelineExecution) composer.compose(pipeline);

        coordinator.execute(
                execution, parameters.getTableMappings(), restorePath, recoveryPointId, executionMode);
        log.info("DATA_SYNC completed, taskInstanceId={}, cancelled={}",
                context.getTaskInstanceId(), coordinator.isCancellationConfirmed());
    }

    public String triggerSavepoint() throws Exception {
        return coordinator.triggerSavepoint();
    }

    public String stopWithSavepoint() throws Exception {
        return coordinator.stopWithSavepoint();
    }

    public void cancel() throws InterruptedException, ExecutionException {
        coordinator.cancel();
    }

    public boolean isCancelRequested() {
        return coordinator.isCancelRequested();
    }

    public boolean isCancellationConfirmed() {
        return coordinator.isCancellationConfirmed();
    }
}
