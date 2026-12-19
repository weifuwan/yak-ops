package org.apache.flink.cdc.connectors.jdbc.options;

import org.apache.flink.cdc.common.configuration.ConfigOption;
import org.apache.flink.cdc.common.configuration.ConfigOptions;
import org.apache.flink.cdc.common.configuration.Configuration;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/** Configurations for JDBC sink. */
public class JdbcSinkOptions {
    public static final ConfigOption<String> CONN_URL =
            ConfigOptions.key("url")
                    .stringType()
                    .noDefaultValue()
                    .withDescription("JDBC connection URL for sink database.");

    public static final ConfigOption<String> USERNAME =
            ConfigOptions.key("username")
                    .stringType()
                    .noDefaultValue()
                    .withDescription(
                            "Name of the database to use when connecting to the database server.");

    public static final ConfigOption<String> PASSWORD =
            ConfigOptions.key("password")
                    .stringType()
                    .noDefaultValue()
                    .withDescription("Password to use when connecting to the database server.");
    public static final ConfigOption<String> DRIVER_CLASS_NAME =
            ConfigOptions.key("driver-class-name")
                    .stringType()
                    .defaultValue("com.mysql.cj.jdbc.Driver")
                    .withDescription("JDBC driver class name.");

    public static final ConfigOption<String> SERVER_TIME_ZONE =
            ConfigOptions.key("server-time-zone")
                    .stringType()
                    .noDefaultValue()
                    .withDescription(
                            "The session time zone in database server. If not set, then "
                                    + "ZoneId.systemDefault() is used to determine the server time zone.");

    public static final ConfigOption<Duration> CONNECT_TIMEOUT =
            ConfigOptions.key("connect.timeout")
                    .durationType()
                    .defaultValue(Duration.ofSeconds(30))
                    .withBounds(250, null)
                    .withDescription(
                            "Maximum time to wait for a connection from the JDBC pool. Minimum is 250ms.");

    public static final ConfigOption<Integer> CONNECTION_POOL_SIZE =
            ConfigOptions.key("connection.pool.size")
                    .intType()
                    .defaultValue(20)
                    .withBounds(1, null)
                    .withDescription(
                            "Maximum connections in the Catalog pool. Each Sink subtask shares "
                                    + "one separate DML connection across tables.");

    public static final ConfigOption<Integer> CONNECT_MAX_RETRIES =
            ConfigOptions.key("connect.max-retries")
                    .intType()
                    .defaultValue(3)
                    .withBounds(0, null)
                    .withDescription(
                            "Number of additional connection attempts after the initial attempt.");

    public static final ConfigOption<Long> WRITE_BATCH_INTERVAL_MS =
            ConfigOptions.key("write.batch.interval.ms")
                    .longType()
                    .defaultValue(1000L)
                    .withBounds(0, null)
                    .withDescription(
                            "Maximum time between Subtask-level flushes. Set to 0 to disable interval flushing.");

    public static final ConfigOption<Integer> WRITE_MAX_OPEN_TABLES =
            ConfigOptions.key("write.max-open-tables")
                    .intType()
                    .defaultValue(32)
                    .withBounds(1, null)
                    .withDescription(
                            "Maximum cached table writers per Sink subtask, independent of pool size. "
                                    + "Least recently used writers are flushed and closed first.");

    public static final ConfigOption<Integer> WRITE_BATCH_SIZE =
            ConfigOptions.key("write.batch.size")
                    .intType()
                    .defaultValue(5000)
                    .withBounds(0, null)
                    .withDescription(
                            "Maximum records in a writing batch. Set to 0 to disable size-based flushing; "
                                    + "tables without primary keys are flushed per record.");

    public static final ConfigOption<Integer> WRITE_MAX_RETRIES =
            ConfigOptions.key("write.max.retries")
                    .intType()
                    .defaultValue(3)
                    .withBounds(0, null)
                    .withDescription(
                            "Number of additional batch execution attempts after the initial attempt.");

    public static final ConfigOption<String> DEFAULT_VALUE_FAILURE_POLICY =
            ConfigOptions.key("default-value.failure-policy")
                    .stringType()
                    .noDefaultValue()
                    .withDescription(
                            "Deprecated. Accepted for existing pipelines and ignored by the sink.");

    public static final String JDBC_PROPERTIES_PROP_PREFIX = "jdbc.properties.";

    public static Map<String, String> getPropertiesByPrefix(
            Configuration tableOptions, String prefix) {
        final Map<String, String> props = new HashMap<>();

        for (Map.Entry<String, String> entry : tableOptions.toMap().entrySet()) {
            if (entry.getKey().startsWith(prefix)) {
                String subKey = entry.getKey().substring(prefix.length());
                props.put(subKey, entry.getValue());
            }
        }
        return props;
    }
}
