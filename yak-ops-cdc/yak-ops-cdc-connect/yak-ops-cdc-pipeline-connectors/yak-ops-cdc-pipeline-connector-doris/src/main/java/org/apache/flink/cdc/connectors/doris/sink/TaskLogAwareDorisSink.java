package org.apache.flink.cdc.connectors.doris.sink;

import io.yak.ops.common.logging.TaskLogRegistry;

import org.apache.doris.flink.cfg.DorisExecutionOptions;
import org.apache.doris.flink.cfg.DorisOptions;
import org.apache.doris.flink.cfg.DorisReadOptions;
import org.apache.doris.flink.sink.DorisSink;
import org.apache.doris.flink.sink.writer.DorisAbstractWriter;
import org.apache.doris.flink.sink.writer.DorisWriterState;
import org.apache.doris.flink.sink.writer.serializer.DorisRecordSerializer;
import org.apache.flink.api.connector.sink2.InitContext;

import java.io.IOException;
import java.util.Collection;

/** Registers the Flink job classloader before Doris creates its asynchronous Stream Load workers. */
public final class TaskLogAwareDorisSink<IN> extends DorisSink<IN> {

    public TaskLogAwareDorisSink(
            DorisOptions dorisOptions,
            DorisReadOptions readOptions,
            DorisExecutionOptions executionOptions,
            DorisRecordSerializer<IN> serializer) {
        super(dorisOptions, readOptions, executionOptions, serializer);
    }

    @Override
    public DorisAbstractWriter createWriter(InitContext context) throws IOException {
        registerJobClassLoader(context);
        return super.createWriter(context);
    }

    @Override
    public DorisAbstractWriter restoreWriter(
            InitContext context, Collection<DorisWriterState> recoveredState) throws IOException {
        registerJobClassLoader(context);
        return super.restoreWriter(context, recoveredState);
    }

    private static void registerJobClassLoader(InitContext context) {
        if (context == null || context.getJobInfo() == null || context.getJobInfo().getJobId() == null) {
            return;
        }
        TaskLogRegistry.registerClassLoader(
                Thread.currentThread().getContextClassLoader(),
                context.getJobInfo().getJobId().toHexString());
    }
}
