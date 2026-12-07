package io.yak.ops.plugin.task.datasync.pipeline.common;

import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;

import java.io.File;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Applies checkpoint and bounded restart settings for the selected Flink execution mode. */
public final class FlinkRuntimeConfigConfigurer {

private static final Pattern RESTART_DELAY_PATTERN =
            Pattern.compile("^(\\d+)(ms|s|min|m|h|d)$", Pattern.CASE_INSENSITIVE);

    public void configure(ObjectNode pipeline, ExecutionMode executionMode) {
        if (executionMode.isStreaming()) {
            configureCheckpointing(pipeline);
        } else {
            clearCheckpointing(pipeline);
        }
    }

        private static void clearCheckpointing(ObjectNode pipeline) {
            JsonNode configured = pipeline.get("flink-conf");
            if (configured == null || configured.isNull()) {
                return;
            }
            if (!configured.isObject()) {
                throw new IllegalArgumentException("pipeline.flink-conf must be an object");
            }
            ObjectNode flinkConf = (ObjectNode) configured;
            List<String> checkpointKeys = new ArrayList<>();
            flinkConf.fieldNames().forEachRemaining(key -> {
                if (key.startsWith("execution.checkpointing.")
                        || key.startsWith("restart-strategy.")
                        || "state.checkpoints.dir".equals(key)) {
                    checkpointKeys.add(key);
                }
            });
            flinkConf.remove(checkpointKeys);
            if (flinkConf.isEmpty()) {
                pipeline.remove("flink-conf");
            }
        }

        private static void configureCheckpointing(ObjectNode pipeline) {
            JsonNode configured = pipeline.get("flink-conf");
            ObjectNode flinkConf;
            if (configured == null || configured.isNull()) {
                flinkConf = pipeline.putObject("flink-conf");
            } else if (configured.isObject()) {
                flinkConf = (ObjectNode) configured;
            } else {
                throw new IllegalArgumentException("pipeline.flink-conf must be an object");
            }
    
            if (!flinkConf.has("execution.checkpointing.interval")) {
                throw new IllegalArgumentException(
                        "pipeline.flink-conf.execution.checkpointing.interval must be configured in the engine settings");
            }
            String interval = flinkConf.path("execution.checkpointing.interval").asText().replaceAll("\\s+", "");
            if (interval.isEmpty() || interval.matches("(?i)^0+(\\.0+)?(ms|s|m|min|h|d)?$")
                    || "PT0S".equalsIgnoreCase(interval)) {
                throw new IllegalArgumentException(
                        "pipeline.flink-conf.execution.checkpointing.interval must be a positive duration");
            }
            if (!flinkConf.has("execution.checkpointing.num-retained")) {
                throw new IllegalArgumentException(
                        "pipeline.flink-conf.execution.checkpointing.num-retained must be configured in the engine settings");
            }
            JsonNode retained = flinkConf.get("execution.checkpointing.num-retained");
            int retainedCount;
            try {
                retainedCount = retained.isNumber()
                        ? retained.asInt()
                        : Integer.parseInt(retained.asText());
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(
                        "pipeline.flink-conf.execution.checkpointing.num-retained must be an integer >= 3",
                        exception);
            }
            if (retainedCount < 3) {
                // Keep enough recovery points for the Master's retention window.
                flinkConf.put("execution.checkpointing.num-retained", 3);
            }
            String retention = flinkConf.path("execution.checkpointing.externalized-checkpoint-retention").asText();
            if (!"RETAIN_ON_CANCELLATION".equalsIgnoreCase(retention)) {
                throw new IllegalArgumentException(
                        "pipeline.flink-conf.execution.checkpointing.externalized-checkpoint-retention "
                                + "must be RETAIN_ON_CANCELLATION for recoverable DataSync tasks");
            }
            String storage = flinkConf.path("execution.checkpointing.storage").asText();
            if (!"filesystem".equalsIgnoreCase(storage)) {
                throw new IllegalArgumentException(
                        "pipeline.flink-conf.execution.checkpointing.storage must be filesystem");
            }
            if (!flinkConf.has("execution.checkpointing.dir")) {
                JsonNode legacyDirectory = flinkConf.get("state.checkpoints.dir");
                if (legacyDirectory != null && !legacyDirectory.isNull()
                        && !legacyDirectory.asText().trim().isEmpty()) {
                    flinkConf.set("execution.checkpointing.dir", legacyDirectory.deepCopy());
                } else {
                    flinkConf.put("execution.checkpointing.dir", checkpointDirectory());
                }
            }
            flinkConf.remove("state.checkpoints.dir");
            configureRestartStrategy(flinkConf);
        }

        private static void configureRestartStrategy(ObjectNode flinkConf) {
            // DataSync streaming jobs must never inherit Flink's unbounded default restart strategy.
            flinkConf.put("restart-strategy.type", "fixed-delay");
    
            String attemptsKey = "restart-strategy.fixed-delay.attempts";
            JsonNode configuredAttempts = flinkConf.get(attemptsKey);
            int attempts = 3;
            if (configuredAttempts != null && !configuredAttempts.isNull()) {
                try {
                    if (configuredAttempts.isIntegralNumber() && configuredAttempts.canConvertToInt()) {
                        attempts = configuredAttempts.intValue();
                    } else if (configuredAttempts.isTextual()) {
                        attempts = Integer.parseInt(configuredAttempts.asText().trim());
                    } else {
                        throw new NumberFormatException("unsupported value");
                    }
                } catch (NumberFormatException exception) {
                    throw new IllegalArgumentException(
                            attemptsKey + " must be an integer between 0 and 100", exception);
                }
            }
            if (attempts < 0 || attempts > 100) {
                throw new IllegalArgumentException(attemptsKey + " must be an integer between 0 and 100");
            }
            flinkConf.put(attemptsKey, attempts);
    
            String delayKey = "restart-strategy.fixed-delay.delay";
            JsonNode configuredDelay = flinkConf.get(delayKey);
            String delay = configuredDelay == null || configuredDelay.isNull()
                    ? "10s"
                    : configuredDelay.asText().trim();
            if (!isPositiveDuration(delay)) {
                throw new IllegalArgumentException(delayKey + " must be a positive duration, for example 10s");
            }
            flinkConf.put(delayKey, delay);
        }

        private static boolean isPositiveDuration(String value) {
            String normalized = value.replaceAll("\\s+", "");
            Matcher matcher = RESTART_DELAY_PATTERN.matcher(normalized);
            if (matcher.matches()) {
                try {
                    return Long.parseLong(matcher.group(1)) > 0;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
            try {
                return Duration.parse(normalized).compareTo(Duration.ZERO) > 0;
            } catch (DateTimeParseException ignored) {
                return false;
            }
        }

        private static String checkpointDirectory() {
            String configured = System.getProperty("yak.ops.data-sync.checkpoint-directory");
            if (configured == null || configured.trim().isEmpty()) {
                configured = System.getenv("YAK_OPS_DATA_SYNC_CHECKPOINT_DIRECTORY");
            }
            if (configured != null && !configured.trim().isEmpty()) {
                return configured.trim();
            }
            return new File(new File(System.getProperty("user.dir"), "data"),
                    "yak-ops/data-sync/checkpoints").toURI().toString();
        }
}
