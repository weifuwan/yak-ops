package org.apache.flink.cdc.connectors.jdbc.reader;

import org.apache.flink.api.connector.source.SourceReaderContext;
import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.connectors.jdbc.enumerator.JdbcSplitFinishedEvent;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.split.JdbcSourceSplit;
import org.apache.flink.connector.base.source.reader.SingleThreadMultiplexSourceReaderBase;

import java.util.Map;

/** Flink source reader that delegates JDBC I/O to the connector-base split fetcher. */
public final class JdbcSourceReader
        extends SingleThreadMultiplexSourceReaderBase<
                JdbcRecord, Event, JdbcSourceSplit, JdbcSourceSplitState> {

    private final SourceReaderContext context;
    private final JdbcSourceReaderMetrics metrics;

    public JdbcSourceReader(JdbcSourceConfig config, SourceReaderContext context) {
        this(config, context, new JdbcSourceReaderMetrics(context.metricGroup()));
    }

    private JdbcSourceReader(
            JdbcSourceConfig config,
            SourceReaderContext context,
            JdbcSourceReaderMetrics metrics) {
        super(
                () -> new JdbcSplitReader(config),
                new JdbcRecordEmitter(metrics),
                context.getConfiguration(),
                context);
        this.context = context;
        this.metrics = metrics;
    }

    @Override
    public void start() {
        if (getNumberOfCurrentlyAssignedSplits() == 0) {
            context.sendSplitRequest();
        }
    }

    @Override
    protected void onSplitFinished(Map<String, JdbcSourceSplitState> finishedSplitIds) {
        finishedSplitIds.forEach(
                (splitId, state) ->
                        context.sendSourceEventToCoordinator(
                                new JdbcSplitFinishedEvent(
                                        splitId, state.toSourceSplit().getTableId())));
        if (getNumberOfCurrentlyAssignedSplits() == 0) {
            context.sendSplitRequest();
        }
    }

    @Override
    public void close() throws Exception {
        try {
            super.close();
        } finally {
            metrics.logSummary();
        }
    }

    @Override
    protected JdbcSourceSplitState initializedState(JdbcSourceSplit split) {
        return new JdbcSourceSplitState(split);
    }

    @Override
    protected JdbcSourceSplit toSplitType(String splitId, JdbcSourceSplitState splitState) {
        return splitState.toSourceSplit();
    }
}
