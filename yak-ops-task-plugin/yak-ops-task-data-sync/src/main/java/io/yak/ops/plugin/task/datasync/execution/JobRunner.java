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
        // keeps connector implementations and their private dependencies in the job class loader.
        flinkConfig.setString("classloader.resolve-order", "child-first");
        // Flink's stock parent-first pattern contains the broad org.apache.flink. prefix. That
        // would force CDC connector implementations under org.apache.flink.cdc.connectors and
        // org.apache.flink.connector.jdbc to be loaded from the application classpath. Replace it
        // with the shared Flink/CDC API packages so connector implementation packages stay job-local.
        flinkConfig.setString(
                "classloader.parent-first-patterns.default",
                String.join(
                        ";",
                        "java.",
                        "scala.",
                        "org.apache.flink.api.",
                        "org.apache.flink.annotation.",
                        "org.apache.flink.configuration.",
                        "org.apache.flink.connector.base.",
                        "org.apache.flink.core.",
                        "org.apache.flink.metrics.",
                        "org.apache.flink.runtime.",
                        "org.apache.flink.shaded.",
                        "org.apache.flink.streaming.",
                        "org.apache.flink.table.",
                        "org.apache.flink.types.",
                        "org.apache.flink.util.",
                        "org.apache.flink.cdc.common.",
                        "org.apache.flink.cdc.composer.",
                        "org.apache.flink.cdc.runtime.",
                        "com.esotericsoftware.kryo",
                        "org.apache.hadoop.",
                        "javax.annotation.",
                        "org.xml",
                        "javax.xml",
                        "org.apache.xerces",
                        "org.w3c",
                        "org.rocksdb.",
                        "org.slf4j",
                        "org.apache.log4j",
                        "org.apache.logging",
                        "org.apache.commons.logging",
                        "ch.qos.logback"));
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
