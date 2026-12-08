package org.apache.flink.cdc.connectors.jdbc.sink.v2;

import org.apache.flink.api.connector.sink2.Sink;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.cdc.connectors.jdbc.connection.JdbcConnectionFactory;
import org.apache.flink.cdc.connectors.jdbc.internal.JdbcOutputFormatBuilder;
import org.apache.flink.cdc.connectors.jdbc.internal.converter.JdbcRowConverter;
import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.data.RowKind;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialect;
import org.apache.flink.cdc.connectors.jdbc.internal.writer.JdbcTableWriterRegistry;
import org.apache.flink.connector.jdbc.JdbcConnectionOptions;
import org.apache.flink.connector.jdbc.JdbcExecutionOptions;
import org.apache.flink.connector.jdbc.datasource.connections.JdbcConnectionProvider;
import org.apache.flink.connector.jdbc.datasource.connections.SimpleJdbcConnectionProvider;
import org.apache.flink.connector.jdbc.internal.JdbcOutputSerializer;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;
import org.apache.flink.util.concurrent.ExecutorThreadFactory;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.apache.flink.util.Preconditions.checkArgument;
import static org.apache.flink.util.Preconditions.checkNotNull;

/** Coordinates table-scoped JDBC writers and Subtask-level resources. */
public class JdbcWriter<IN> implements SinkWriter<IN> {
    private final JdbcExecutionOptions executionOptions;
    private final JdbcExecutionOptions tableExecutionOptions;
    private final JdbcConnectionOptions connectionOptions;
    private final JdbcConnectionProvider suppliedConnectionProvider;
    private final JdbcConnectionFactory connectionFactory;
    private final JdbcOutputSerializer<Object> outputSerializer;
    private final RecordSerializationSchema<IN> serializationSchema;
    private final JdbcDialect dialect;
    private final JdbcRowConverter rowConverter;
    private final MetricGroup metricGroup;
    private final Counter committedRecords;
    private final JdbcTableWriterRegistry<JdbcTableWriter> tableWriters;
    private final ScheduledExecutorService flushScheduler;
    private final ScheduledFuture<?> flushFuture;

    private volatile IOException scheduledFlushFailure;
    private boolean finished;
    private boolean tableWritersClosed;
    private boolean closed;

    public JdbcWriter(
            Sink.InitContext initContext,
            JdbcExecutionOptions executionOptions,
            JdbcConnectionOptions connectionOptions,
            JdbcConnectionProvider suppliedConnectionProvider,
            JdbcOutputSerializer<Object> outputSerializer,
            RecordSerializationSchema<IN> serializationSchema,
            JdbcDialect dialect,
            JdbcSinkConfig sinkConfig) {
        checkNotNull(initContext, "initContext must be defined");
        this.executionOptions = checkNotNull(executionOptions);
        checkArgument(
                connectionOptions != null || suppliedConnectionProvider != null,
                "JDBC connection options or provider must be defined");
        this.connectionOptions = connectionOptions;
        this.suppliedConnectionProvider = suppliedConnectionProvider;
        this.outputSerializer = checkNotNull(outputSerializer);
        this.serializationSchema = checkNotNull(serializationSchema);
        this.dialect = checkNotNull(dialect);
        checkNotNull(sinkConfig, "sinkConfig must be defined");

        this.metricGroup = initContext.metricGroup();
        this.committedRecords = metricGroup.counter("numCommittedRecords");
        this.rowConverter =
                checkNotNull(dialect.createRowConverter(), "JDBC row converter is required");
        this.connectionFactory =
                connectionOptions == null ? null : new JdbcConnectionFactory(sinkConfig);

        // Flink's output format creates one scheduler per instance when the interval is enabled.
        // Disable those timers and let this writer serialize all table flushes on one scheduler.
        this.tableExecutionOptions =
                JdbcExecutionOptions.builder()
                        .withBatchSize(executionOptions.getBatchSize())
                        .withBatchIntervalMs(0)
                        .withMaxRetries(executionOptions.getMaxRetries())
                        .build();

        int maxOpenTables =
                connectionOptions == null
                        ? 1
                        : Math.min(
                                sinkConfig.getWriteMaxOpenTables(),
                                sinkConfig.getConnectionPoolSize());
        this.tableWriters =
                new JdbcTableWriterRegistry<>(
                        maxOpenTables, this::createTableWriter, JdbcTableWriter::flush);

        if (executionOptions.getBatchIntervalMs() > 0 && executionOptions.getBatchSize() != 1) {
            this.flushScheduler =
                    Executors.newSingleThreadScheduledExecutor(
                            new ExecutorThreadFactory("jdbc-sink-writer-flush"));
            this.flushFuture =
                    flushScheduler.scheduleWithFixedDelay(
                            this::flushOnSchedule,
                            executionOptions.getBatchIntervalMs(),
                            executionOptions.getBatchIntervalMs(),
                            TimeUnit.MILLISECONDS);
        } else {
            this.flushScheduler = null;
            this.flushFuture = null;
        }
    }

    @Override
    public synchronized void write(IN event, Context context) throws IOException {
        ensureWritable();
        checkScheduledFlushFailure();
        for (JdbcRowData row : serializationSchema.serialize(event)) {
            TableId tableId = row.getTableId();
            if (row.getRowKind() == RowKind.SCHEMA_CHANGE) {
                flush(false);
                tableWriters.invalidate(tableId);
            } else {
                tableWriters.getOrCreate(tableId, row.getSchema()).write(row);
            }
        }
    }

    private JdbcTableWriter createTableWriter(TableId tableId, Schema schema)
            throws IOException {
        JdbcConnectionProvider provider =
                connectionFactory != null
                        ? connectionFactory.createConnectionProvider()
                        : suppliedConnectionProvider;
        JdbcOutputFormatBuilder builder =
                new JdbcOutputFormatBuilder(
                        tableExecutionOptions, provider, outputSerializer, dialect, rowConverter);
        return new JdbcTableWriter(tableId, schema, builder, metricGroup, committedRecords);
    }

    @Override
    public synchronized void flush(boolean endOfInput) throws IOException {
        if (closed) {
            return;
        }
        if (finished && !endOfInput) {
            throw new IOException("JDBC Sink writer has already reached end of input");
        }
        if (endOfInput) {
            finished = true;
            stopFlushScheduler();
        }

        IOException failure = null;
        try {
            checkScheduledFlushFailure();
            tableWriters.flushAll();
        } catch (IOException exception) {
            failure = exception;
        } finally {
            if (endOfInput && !tableWritersClosed) {
                try {
                    tableWriters.close();
                } catch (IOException closeFailure) {
                    if (failure == null) {
                        failure = closeFailure;
                    } else if (failure != closeFailure) {
                        failure.addSuppressed(closeFailure);
                    }
                } finally {
                    tableWritersClosed = true;
                }
            }
        }

        if (failure != null) {
            throw failure;
        }
    }

    private void flushOnSchedule() {
        synchronized (this) {
            if (closed || finished || scheduledFlushFailure != null) {
                return;
            }
            try {
                tableWriters.flushAll();
            } catch (Exception exception) {
                scheduledFlushFailure =
                        exception instanceof IOException
                                ? (IOException) exception
                                : new IOException("Scheduled JDBC flush failed", exception);
                if (flushFuture != null) {
                    flushFuture.cancel(false);
                }
            }
        }
    }

    private void checkScheduledFlushFailure() throws IOException {
        IOException failure = scheduledFlushFailure;
        if (failure != null) {
            throw new IOException("Scheduled JDBC flush failed", failure);
        }
    }

    private void ensureWritable() throws IOException {
        if (closed || finished) {
            throw new IOException("JDBC Sink writer is closed");
        }
    }

    private void stopFlushScheduler() {
        if (flushFuture != null) {
            flushFuture.cancel(false);
        }
        if (flushScheduler != null) {
            flushScheduler.shutdownNow();
        }
    }

    @Override
    public synchronized void close() throws Exception {
        if (closed) {
            return;
        }

        Exception failure = null;
        try {
            flush(true);
        } catch (Exception exception) {
            failure = exception;
        }

        if (connectionFactory != null) {
            try {
                connectionFactory.close();
            } catch (Exception closeFailure) {
                if (failure == null) {
                    failure = closeFailure;
                } else if (failure != closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
        }
        closed = true;

        if (failure != null) {
            throw failure;
        }
    }
}
