package org.apache.flink.cdc.connectors.jdbc.sink.v2;

import org.apache.flink.api.connector.sink2.Sink;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialect;
import org.apache.flink.connector.jdbc.JdbcExecutionOptions;
import org.apache.flink.connector.jdbc.JdbcConnectionOptions;
import org.apache.flink.connector.jdbc.datasource.connections.JdbcConnectionProvider;
import org.apache.flink.connector.jdbc.internal.JdbcOutputSerializer;


import java.io.IOException;

/** JDBC Sink V2 implementation. */
public class JdbcSink<IN> implements Sink<IN> {

    private final JdbcConnectionProvider connectionProvider;
    private final JdbcConnectionOptions connectionOptions;

    private final JdbcExecutionOptions executionOptions;

    private final RecordSerializationSchema<IN> serializationSchema;

    private final JdbcDialect dialect;

    private final JdbcSinkConfig sinkConfig;

    public JdbcSink(
            JdbcExecutionOptions executionOptions,
            JdbcConnectionOptions connectionOptions,
            JdbcConnectionProvider connectionProvider,
            RecordSerializationSchema<IN> serializationSchema,
            JdbcDialect dialect,
            JdbcSinkConfig sinkConfig) {
        this.executionOptions = executionOptions;
        this.connectionProvider = connectionProvider;
        this.connectionOptions = connectionOptions;
        this.serializationSchema = serializationSchema;
        this.dialect = dialect;
        this.sinkConfig = sinkConfig;
    }

    @Override
    public SinkWriter<IN> createWriter(InitContext context) throws IOException {
        JdbcOutputSerializer<Object> outputSerializer =
                JdbcOutputSerializer.of(
                        context.createInputSerializer(), context.isObjectReuseEnabled());
        return new JdbcWriter<>(
                context,
                executionOptions,
                connectionOptions,
                connectionProvider,
                outputSerializer,
                serializationSchema,
                dialect,
                sinkConfig);
    }

}
