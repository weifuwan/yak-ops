package org.apache.flink.cdc.connectors.base.source.metrics;

import java.util.Map;

/** Resolves a connector-native source position into the common metrics representation. */
public interface SourceOffsetResolver {

    SourceOffset resolve(Map<String, ?> sourcePartition, Map<String, ?> sourceOffset);
}
