package org.apache.flink.cdc.connectors.base.source.metrics;

import org.apache.flink.metrics.groups.SplitEnumeratorMetricGroup;

/** Default CDC implementation of {@link SourceEnumeratorMetrics}. */
public class DefaultSourceEnumeratorMetrics extends AbstractSourceEnumeratorMetrics {

    public DefaultSourceEnumeratorMetrics(SplitEnumeratorMetricGroup metricGroup) {
        super(metricGroup);
    }
}
