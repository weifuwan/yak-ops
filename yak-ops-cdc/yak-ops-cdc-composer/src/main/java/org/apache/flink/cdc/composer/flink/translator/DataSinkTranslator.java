package org.apache.flink.cdc.composer.flink.translator;

import org.apache.flink.api.common.typeinfo.TypeInformation;
import org.apache.flink.api.connector.sink2.Sink;
import org.apache.flink.api.connector.sink2.TwoPhaseCommittingSink;
import org.apache.flink.cdc.common.annotation.Internal;
import org.apache.flink.cdc.common.annotation.VisibleForTesting;
import org.apache.flink.cdc.common.configuration.Configuration;
import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.common.factories.DataSinkFactory;
import org.apache.flink.cdc.common.factories.FactoryHelper;
import org.apache.flink.cdc.common.sink.DataSink;
import org.apache.flink.cdc.common.sink.EventSinkProvider;
import org.apache.flink.cdc.common.sink.FlinkSinkFunctionProvider;
import org.apache.flink.cdc.common.sink.FlinkSinkProvider;
import org.apache.flink.cdc.composer.definition.SinkDef;
import org.apache.flink.cdc.composer.flink.FlinkEnvironmentUtils;
import org.apache.flink.cdc.composer.utils.FactoryDiscoveryUtils;
import org.apache.flink.cdc.runtime.operators.sink.BatchDataSinkFunctionOperator;
import org.apache.flink.cdc.runtime.operators.sink.DataSinkFunctionOperator;
import org.apache.flink.cdc.runtime.operators.sink.DataSinkWriterOperatorFactory;
import org.apache.flink.runtime.jobgraph.OperatorID;
import org.apache.flink.streaming.api.connector.sink2.CommittableMessage;
import org.apache.flink.streaming.api.connector.sink2.CommittableMessageTypeInfo;
import org.apache.flink.streaming.api.connector.sink2.SupportsPreCommitTopology;
import org.apache.flink.streaming.api.connector.sink2.SupportsPreWriteTopology;
import org.apache.flink.streaming.api.connector.sink2.WithPostCommitTopology;
import org.apache.flink.streaming.api.connector.sink2.WithPreCommitTopology;
import org.apache.flink.streaming.api.connector.sink2.WithPreWriteTopology;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.streaming.api.functions.sink.SinkFunction;
import org.apache.flink.streaming.api.operators.StreamSink;
import org.apache.flink.streaming.api.transformations.LegacySinkTransformation;
import org.apache.flink.streaming.api.transformations.PhysicalTransformation;
import org.apache.flink.streaming.runtime.operators.sink.CommitterOperatorFactory;

import java.net.URL;
import java.util.List;

/** Translator used to build {@link DataSink} for given {@link DataStream}. */
@Internal
public class DataSinkTranslator {

    private static final String SINK_WRITER_PREFIX = "Sink Writer: ";
    private static final String SINK_COMMITTER_PREFIX = "Sink Committer: ";

    public DataSink createDataSink(
            SinkDef sinkDef, Configuration pipelineConfig, StreamExecutionEnvironment env) {
        DataSinkFactory sinkFactory =
                FactoryDiscoveryUtils.getFactoryByIdentifier(
                        sinkDef.getType(), DataSinkFactory.class);

        ClassLoader factoryClassLoader = sinkFactory.getClass().getClassLoader();
        List<URL> pluginJars = FactoryDiscoveryUtils.getJarPathsByIdentifier(sinkFactory);
        if (!pluginJars.isEmpty()) {
            FlinkEnvironmentUtils.addJar(env, pluginJars);
        }

        FactoryHelper.DefaultContext context =
                new FactoryHelper.DefaultContext(
                        sinkDef.getConfig(),
                        pipelineConfig,
                        factoryClassLoader,
                        env.getConfiguration());

        return FactoryDiscoveryUtils.withContextClassLoader(
                factoryClassLoader, () -> sinkFactory.createDataSink(context));
    }

    public void translate(
            SinkDef sinkDef,
            DataStream<Event> input,
            int parallelism,
            DataSink dataSink,
            OperatorID schemaOperatorID,
            OperatorUidGenerator operatorUidGenerator) {
        translate(
                sinkDef,
                input,
                parallelism,
                dataSink,
                false,
                schemaOperatorID,
                operatorUidGenerator);
    }

    public void translate(
            SinkDef sinkDef,
            DataStream<Event> input,
            int parallelism,
            DataSink dataSink,
            boolean isBatchMode,
            OperatorID schemaOperatorID,
            OperatorUidGenerator operatorUidGenerator) {
        FactoryDiscoveryUtils.withContextClassLoader(
                dataSink.getClass().getClassLoader(),
                () -> {
                    EventSinkProvider eventSinkProvider = dataSink.getEventSinkProvider();
                    String sinkName = generateSinkName(sinkDef);
                    if (eventSinkProvider instanceof FlinkSinkProvider) {
                        FlinkSinkProvider sinkProvider = (FlinkSinkProvider) eventSinkProvider;
                        Sink<Event> sink = sinkProvider.getSink();
                        sinkTo(
                                input,
                                parallelism,
                                sink,
                                sinkName,
                                isBatchMode,
                                schemaOperatorID,
                                operatorUidGenerator);
                    } else if (eventSinkProvider instanceof FlinkSinkFunctionProvider) {
                        FlinkSinkFunctionProvider sinkFunctionProvider =
                                (FlinkSinkFunctionProvider) eventSinkProvider;
                        SinkFunction<Event> sinkFunction = sinkFunctionProvider.getSinkFunction();
                        sinkTo(
                                input,
                                parallelism,
                                sinkFunction,
                                sinkName,
                                isBatchMode,
                                schemaOperatorID,
                                operatorUidGenerator);
                    }
                    return null;
                });
    }

    @VisibleForTesting
    void sinkTo(
            DataStream<Event> input,
            int parallelism,
            Sink<Event> sink,
            String sinkName,
            boolean isBatchMode,
            OperatorID schemaOperatorID,
            OperatorUidGenerator operatorUidGenerator) {
        DataStream<Event> stream = input;
        // Pre-write topology
        if (sink instanceof WithPreWriteTopology) {
            stream = ((WithPreWriteTopology<Event>) sink).addPreWriteTopology(stream);
        } else if (sink instanceof SupportsPreWriteTopology) {
            stream = ((SupportsPreWriteTopology<Event>) sink).addPreWriteTopology(stream);
        }

        if (sink instanceof TwoPhaseCommittingSink) {
            addCommittingTopology(
                    sink, stream, sinkName, isBatchMode, schemaOperatorID, operatorUidGenerator);
        } else {
            stream.transform(
                            SINK_WRITER_PREFIX + sinkName,
                            CommittableMessageTypeInfo.noOutput(),
                            new DataSinkWriterOperatorFactory<>(
                                    sink, isBatchMode, schemaOperatorID))
                    .uid(operatorUidGenerator.generateUid("sink-writer"))
                    .setParallelism(parallelism);
        }
    }

    private void sinkTo(
            DataStream<Event> input,
            int parallelism,
            SinkFunction<Event> sinkFunction,
            String sinkName,
            boolean isBatchMode,
            OperatorID schemaOperatorID,
            OperatorUidGenerator operatorUidGenerator) {
        StreamSink<Event> sinkOperator;
        if (isBatchMode) {
            sinkOperator = new BatchDataSinkFunctionOperator(sinkFunction);
        } else {
            sinkOperator = new DataSinkFunctionOperator(sinkFunction, schemaOperatorID);
        }
        final StreamExecutionEnvironment executionEnvironment = input.getExecutionEnvironment();
        PhysicalTransformation<Event> transformation =
                new LegacySinkTransformation<>(
                        input.getTransformation(),
                        SINK_WRITER_PREFIX + sinkName,
                        sinkOperator,
                        parallelism,
                        false);
        transformation.setUid(operatorUidGenerator.generateUid("sink-writer"));
        executionEnvironment.addOperator(transformation);
    }

    private <CommT> void addCommittingTopology(
            Sink<Event> sink,
            DataStream<Event> inputStream,
            String sinkName,
            boolean isBatchMode,
            OperatorID schemaOperatorID,
            OperatorUidGenerator operatorUidGenerator) {
        TwoPhaseCommittingSink<Event, CommT> committingSink =
                (TwoPhaseCommittingSink<Event, CommT>) sink;
        TypeInformation<CommittableMessage<CommT>> typeInformation =
                CommittableMessageTypeInfo.of(committingSink::getCommittableSerializer);
        DataStream<CommittableMessage<CommT>> written =
                inputStream
                        .transform(
                                SINK_WRITER_PREFIX + sinkName,
                                typeInformation,
                                new DataSinkWriterOperatorFactory<>(
                                        sink, isBatchMode, schemaOperatorID))
                        .uid(operatorUidGenerator.generateUid("sink-writer"));

        DataStream<CommittableMessage<CommT>> preCommitted = written;
        if (sink instanceof WithPreCommitTopology) {
            preCommitted =
                    ((WithPreCommitTopology<Event, CommT>) sink).addPreCommitTopology(written);
        } else if (sink instanceof SupportsPreCommitTopology) {
            preCommitted = ((SupportsPreCommitTopology) sink).addPreCommitTopology(written);
        }

        // TODO: Hard coding checkpoint
        boolean isCheckpointingEnabled = true;
        DataStream<CommittableMessage<CommT>> committed =
                preCommitted
                        .transform(
                                SINK_COMMITTER_PREFIX + sinkName,
                                typeInformation,
                                new CommitterOperatorFactory<>(
                                        committingSink, isBatchMode, isCheckpointingEnabled))
                        .uid(operatorUidGenerator.generateUid("sink-committer"));

        if (sink instanceof WithPostCommitTopology) {
            ((WithPostCommitTopology<Event, CommT>) sink).addPostCommitTopology(committed);
        }
    }

    private String generateSinkName(SinkDef sinkDef) {
        return sinkDef.getName()
                .orElse(String.format("Flink CDC Event Sink: %s", sinkDef.getType()));
    }
}
