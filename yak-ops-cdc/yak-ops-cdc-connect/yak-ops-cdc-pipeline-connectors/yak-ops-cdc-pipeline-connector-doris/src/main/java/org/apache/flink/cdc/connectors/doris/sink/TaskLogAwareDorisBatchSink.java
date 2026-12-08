package org.apache.flink.cdc.connectors.doris.sink;

import io.yak.ops.common.logging.TaskLogRegistry;

import org.apache.doris.flink.cfg.DorisExecutionOptions;
import org.apache.doris.flink.cfg.DorisOptions;
import org.apache.doris.flink.cfg.DorisReadOptions;
import org.apache.doris.flink.sink.batch.DorisBatchSink;
import org.apache.doris.flink.sink.writer.serializer.DorisRecordSerializer;
import org.apache.flink.api.common.JobInfo;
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
                Thread.currentThread().getContextClassLoader(),
                context.getJobInfo());
        return new DorisBatchMetricsSinkWriter<>(super.createWriter(context), context.metricGroup());
    }

    @Override
    public SinkWriter<IN> createWriter(WriterInitContext context) throws IOException {
        registerJobClassLoader(
                context.getUserCodeClassLoader().asClassLoader(),
                context == null ? null : context.getJobInfo());
        return new DorisBatchMetricsSinkWriter<>(super.createWriter(context), context.metricGroup());
    }

    private static void registerJobClassLoader(ClassLoader classLoader, JobInfo jobInfo) {
        if (jobInfo == null || jobInfo.getJobId() == null) {
            return;
        }
        String jobId = jobInfo.getJobId().toHexString();
        TaskLogRegistry.registerClassLoader(classLoader, jobId);
        TaskLogRegistry.registerClassLoader(Thread.currentThread().getContextClassLoader(), jobId);
    }
}
