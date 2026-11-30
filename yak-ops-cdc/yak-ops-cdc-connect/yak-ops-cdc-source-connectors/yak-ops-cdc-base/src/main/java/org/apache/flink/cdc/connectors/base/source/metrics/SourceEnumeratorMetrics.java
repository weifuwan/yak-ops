package org.apache.flink.cdc.connectors.base.source.metrics;

import org.apache.flink.metrics.Gauge;

import io.debezium.relational.TableId;

import java.util.Collection;

/** Contract for source-enumerator phase and snapshot-split metrics. */
public interface SourceEnumeratorMetrics {

    int UNDEFINED = 0;

    String IS_SNAPSHOTTING = "isSnapshotting";
    String IS_STREAM_READING = "isStreamReading";
    String NUM_TABLES_SNAPSHOTTED = "numTablesSnapshotted";
    String NUM_TABLES_REMAINING = "numTablesRemaining";
    String NUM_SNAPSHOT_SPLITS_PROCESSED = "numSnapshotSplitsProcessed";
    String NUM_SNAPSHOT_SPLITS_REMAINING = "numSnapshotSplitsRemaining";
    String NUM_SNAPSHOT_SPLITS_FINISHED = "numSnapshotSplitsFinished";
    String SNAPSHOT_START_TIME = "snapshotStartTime";
    String SNAPSHOT_END_TIME = "snapshotEndTime";
    String NAMESPACE_GROUP_KEY = "namespace";
    String SCHEMA_GROUP_KEY = "schema";
    String TABLE_GROUP_KEY = "table";

    void enterSnapshotPhase();
    void exitSnapshotPhase();
    void enterStreamReading();
    void exitStreamReading();

    void registerMetrics(
            Gauge<Integer> numTablesSnapshotted,
            Gauge<Integer> numSnapshotSplitsProcessed,
            Gauge<Integer> numSnapshotSplitsRemaining);

    void addNewTables(int numNewTables);
    void startSnapshotTables(int numSnapshottedTables);
    TableMetrics getTableMetrics(TableId tableId);

    /** Metrics maintained for one captured table. Split identifiers are opaque to the metrics layer. */
    interface TableMetrics {
        void addNewSplit(String splitId);
        void addNewSplits(Collection<String> splitIds);
        void removeRemainingSplit(String splitId);
        void addProcessedSplit(String splitId);
        void removeProcessedSplit(String splitId);
        void reprocessSplit(String splitId);
        void finishProcessSplit(String splitId);
        void tryToMarkSnapshotEndTime();
        void addFinishedSplits(Collection<String> splitIds);
        void addFinishedSplit(String splitId);
        void removeFinishedSplit(String splitId);
    }
}
