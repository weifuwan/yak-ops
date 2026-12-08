package org.apache.flink.cdc.connectors.doris.sink;

import io.yak.ops.common.logging.TaskLogRegistry;

import org.apache.doris.flink.cfg.DorisExecutionOptions;
import org.apache.doris.flink.cfg.DorisOptions;
import org.apache.doris.flink.cfg.DorisReadOptions;
import org.apache.doris.flink.sink.batch.DorisBatchSink;
import org.apache.doris.flink.sink.writer.serializer.DorisRecordSerializer;
import org.apache.flink.api.connector.sink2.InitContext;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.api.connector.sink2.WriterInitContext;

import java.io.IOException;

/** Registers the Flink job classloader before Doris creates its asynchronous Stream Load workers. */
public final class TaskLogAwareDorisBatchSink<IN> extends DorisBatchSink<IN> {

    public TaskLogAwareDorisBatchSink(
            DorisOptions dorisOptions,
            DorisReadOptions readOptions,
            DorisExecutionOptions executionOptions,
            DorisRecordSerializer<IN> serializer) {
        super(dorisOptions, readOptions, executionOptions, serializer);
    }

    @Override
    public SinkWriter<IN> createWriter(InitContext context) throws IOException {
        registerJobClassLoader(
                Thread.currentThread().getContextClassLoader(), context);
        return super.createWriter(context);
    }

    @Override
    public SinkWriter<IN> createWriter(WriterInitContext context) throws IOException {
        registerJobClassLoader(
                context.getUserCodeClassLoader().asClassLoader(), context);
        return super.createWriter(context);
    }

    private static void registerJobClassLoader(ClassLoader classLoader, InitContext context) {
        if (context == null || context.getJobInfo() == null || context.getJobInfo().getJobId() == null) {
            return;
        }
        String jobId = context.getJobInfo().getJobId().toHexString();
        TaskLogRegistry.registerClassLoader(classLoader, jobId);
        TaskLogRegistry.registerClassLoader(Thread.currentThread().getContextClassLoader(), jobId);
    }
}
