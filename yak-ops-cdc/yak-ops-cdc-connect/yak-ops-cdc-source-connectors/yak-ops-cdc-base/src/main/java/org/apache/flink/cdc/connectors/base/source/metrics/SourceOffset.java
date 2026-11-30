package org.apache.flink.cdc.connectors.base.source.metrics;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Collectors;

/** Database-neutral source position exposed as a Flink gauge. */
public final class SourceOffset {

    private final String type;
    private final String sourceKey;
    private final String displayValue;
    private final String positionValue;
    private final String unit;

    public SourceOffset(
            String type, String sourceKey, String displayValue, String positionValue, String unit) {
        this.type = type;
        this.sourceKey = sourceKey;
        this.displayValue = displayValue;
        this.positionValue = positionValue;
        this.unit = unit;
    }

    public String getType() {
        return type;
    }

    public String getSourceKey() {
        return sourceKey;
    }

    public String getDisplayValue() {
        return displayValue;
    }

    public String getPositionValue() {
        return positionValue;
    }

    public String getUnit() {
        return unit;
    }

    /** Compact, delimiter-safe value for Flink's string Gauge and REST metrics endpoint. */
    public String toMetricValue() {
        return encode(type) + "|" + encode(sourceKey) + "|" + encode(displayValue) + "|"
                + encode(positionValue) + "|" + encode(unit);
    }

    public static String partitionKey(Map<String, ?> sourcePartition) {
        if (sourcePartition == null || sourcePartition.isEmpty()) {
            return "default";
        }
        return sourcePartition.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + "=" + String.valueOf(entry.getValue()))
                .collect(Collectors.joining(","));
    }

    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
    }
}
