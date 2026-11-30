package org.apache.flink.cdc.connectors.base.source.metrics;

import java.math.BigInteger;
import java.util.Map;

/** Resolver for connectors whose source position is a single non-negative integer. */
public class NumericSourceOffsetResolver implements SourceOffsetResolver {

    private final String offsetType;
    private final String positionKey;
    private final String unit;

    public NumericSourceOffsetResolver(String offsetType, String positionKey, String unit) {
        this.offsetType = offsetType;
        this.positionKey = positionKey;
        this.unit = unit;
    }

    @Override
    public SourceOffset resolve(Map<String, ?> sourcePartition, Map<String, ?> sourceOffset) {
        if (sourceOffset == null || sourceOffset.get(positionKey) == null) {
            return null;
        }
        try {
            BigInteger position = new BigInteger(sourceOffset.get(positionKey).toString());
            if (position.signum() < 0) {
                return null;
            }
            return new SourceOffset(
                    offsetType,
                    SourceOffset.partitionKey(sourcePartition),
                    offsetType + ": " + position,
                    position.toString(),
                    unit);
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
