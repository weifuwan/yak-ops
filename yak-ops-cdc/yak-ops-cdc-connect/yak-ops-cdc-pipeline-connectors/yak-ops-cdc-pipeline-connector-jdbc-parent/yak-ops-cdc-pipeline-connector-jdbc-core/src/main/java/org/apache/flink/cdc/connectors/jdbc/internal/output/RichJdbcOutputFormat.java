package org.apache.flink.cdc.connectors.jdbc.internal.output;

import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.connector.jdbc.JdbcExecutionOptions;
import org.apache.flink.connector.jdbc.datasource.connections.JdbcConnectionProvider;
import org.apache.flink.connector.jdbc.internal.JdbcOutputFormat;
import org.apache.flink.connector.jdbc.internal.JdbcOutputSerializer;
import org.apache.flink.connector.jdbc.internal.executor.JdbcBatchStatementExecutor;

import javax.annotation.Nonnull;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;

/** Keeps table statements bound to the current writer connection across Flink JDBC retries. */
public class RichJdbcOutputFormat
        extends JdbcOutputFormat<Object, JdbcRowData, JdbcBatchStatementExecutor<JdbcRowData>> {

    private transient Connection statementConnection;
    private transient IOException flushFailure;
    private transient boolean closing;

    public RichJdbcOutputFormat(
            @Nonnull JdbcConnectionProvider connectionProvider,
            @Nonnull JdbcExecutionOptions executionOptions,
            @Nonnull
                    StatementExecutorFactory<JdbcBatchStatementExecutor<JdbcRowData>>
                            statementExecutorFactory) {
        super(connectionProvider, executionOptions, statementExecutorFactory);
    }

    @Override
    public void open(JdbcOutputSerializer<Object> serializer) throws IOException {
        super.open(serializer);
        statementConnection = connectionProvider.getConnection();
    }

    @Override
    public void updateExecutor(boolean reconnect) throws SQLException, ClassNotFoundException {
        super.updateExecutor(reconnect);
        statementConnection = connectionProvider.getConnection();
    }

    @Override
    public synchronized void flush() throws IOException {
        if (flushFailure != null) {
            // Flink close() flushes pending rows again. Only close statements after retries ran out.
            if (closing) {
                return;
            }
            throw new IOException("Previous JDBC flush failed", flushFailure);
        }
        try {
            super.flush();
        } catch (IOException failure) {
            flushFailure = failure;
            throw failure;
        }
    }

    @Override
    protected void attemptFlush() throws SQLException {
        // A retry on a different table may have replaced the shared connection since open().
        Connection current = connectionProvider.getConnection();
        if (current != statementConnection) {
            try {
                updateExecutor(current == null);
            } catch (ClassNotFoundException failure) {
                throw new SQLException("Unable to reopen JDBC statements", failure);
            }
        }
        super.attemptFlush();
    }

    /**
     * Flink JDBC 3.3.0 can exit {@code JdbcOutputFormat.close()} early when its final
     * batch flush fails, before reaching {@code closeConnection()}. Always release the
     * connection on that failure path, preserving the original exception and any
     * cleanup exception as suppressed.
     */
    @Override
    public synchronized void close() {
        closing = true;
        try {
            super.close();
        } catch (RuntimeException | Error failure) {
            try {
                connectionProvider.closeConnection();
            } catch (RuntimeException | Error closeFailure) {
                if (failure != closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            throw failure;
        } finally {
            closing = false;
            statementConnection = null;
        }
    }
}
