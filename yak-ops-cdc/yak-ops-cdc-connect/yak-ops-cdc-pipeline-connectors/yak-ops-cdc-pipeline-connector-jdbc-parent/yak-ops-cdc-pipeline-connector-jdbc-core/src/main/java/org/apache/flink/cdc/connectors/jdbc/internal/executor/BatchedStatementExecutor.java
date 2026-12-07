package org.apache.flink.cdc.connectors.jdbc.internal.executor;

import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.data.RowKind;
import org.apache.flink.connector.jdbc.internal.executor.JdbcBatchStatementExecutor;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** Reduces changes by primary key before executing JDBC upserts and deletes. */
public class BatchedStatementExecutor implements JdbcBatchStatementExecutor<JdbcRowData> {

    private final JdbcBatchStatementExecutor<JdbcRowData> upsertExecutor;
    private final JdbcBatchStatementExecutor<JdbcRowData> deleteExecutor;
    private final Function<JdbcRowData, JdbcRowData> keyExtractor;
    private final Map<JdbcRowData, JdbcRowData> reduceBuffer = new HashMap<>();

    public BatchedStatementExecutor(
            JdbcBatchStatementExecutor<JdbcRowData> upsertExecutor,
            JdbcBatchStatementExecutor<JdbcRowData> deleteExecutor,
            Function<JdbcRowData, JdbcRowData> keyExtractor) {
        this.upsertExecutor = upsertExecutor;
        this.deleteExecutor = deleteExecutor;
        this.keyExtractor = keyExtractor;
    }

    @Override
    public void prepareStatements(Connection connection) throws SQLException {
        upsertExecutor.prepareStatements(connection);
        deleteExecutor.prepareStatements(connection);
    }

    @Override
    public void addToBatch(JdbcRowData record) {
        reduceBuffer.put(keyExtractor.apply(record), record);
    }

    @Override
    public void executeBatch() throws SQLException {
        if (reduceBuffer.isEmpty()) {
            return;
        }

        for (Map.Entry<JdbcRowData, JdbcRowData> entry : reduceBuffer.entrySet()) {
            JdbcRowData record = entry.getValue();
            switch (record.getRowKind()) {
                case INSERT:
                case UPDATE_AFTER:
                    upsertExecutor.addToBatch(record);
                    break;
                case DELETE:
                case UPDATE_BEFORE:
                    deleteExecutor.addToBatch(entry.getKey());
                    break;
                default:
                    throw new UnsupportedOperationException(
                            "Unsupported JDBC row kind: " + record.getRowKind());
            }
        }
        upsertExecutor.executeBatch();
        deleteExecutor.executeBatch();
        reduceBuffer.clear();
    }

    @Override
    public void closeStatements() throws SQLException {
        upsertExecutor.closeStatements();
        deleteExecutor.closeStatements();
    }
}
