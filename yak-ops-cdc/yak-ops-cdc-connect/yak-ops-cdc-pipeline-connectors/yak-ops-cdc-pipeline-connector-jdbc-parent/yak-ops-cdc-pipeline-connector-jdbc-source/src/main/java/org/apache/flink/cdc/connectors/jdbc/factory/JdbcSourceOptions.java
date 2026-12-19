package org.apache.flink.cdc.connectors.jdbc.factory;

import org.apache.flink.cdc.common.configuration.ConfigOption;
import org.apache.flink.cdc.common.configuration.ConfigOptions;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;

/** Configuration options for the bounded JDBC source. */
public final class JdbcSourceOptions {

    private JdbcSourceOptions() {}

    public static final ConfigOption<String> URL =
            ConfigOptions.key("url").stringType().noDefaultValue();
    public static final ConfigOption<String> DRIVER_NAME =
            ConfigOptions.key("driver-name").stringType().noDefaultValue();
    public static final ConfigOption<String> USERNAME =
            ConfigOptions.key("username").stringType().defaultValue("");
    public static final ConfigOption<String> PASSWORD =
            ConfigOptions.key("password").stringType().defaultValue("");
    public static final ConfigOption<String> TABLES =
            ConfigOptions.key("tables").stringType().noDefaultValue();
    public static final ConfigOption<Integer> FETCH_SIZE = option(JdbcSourceConfig.FETCH_SIZE);
    public static final ConfigOption<Integer> BATCH_SIZE = option(JdbcSourceConfig.BATCH_SIZE);
    public static final ConfigOption<Integer> SPLIT_SIZE = option(JdbcSourceConfig.SPLIT_SIZE);
    public static final ConfigOption<Integer> QUERY_TIMEOUT = option(JdbcSourceConfig.QUERY_TIMEOUT);

    private static ConfigOption<Integer> option(JdbcSourceConfig.IntOption option) {
        return ConfigOptions.key(option.key).intType().defaultValue(option.defaultValue)
                .withBounds(option.min, (long) option.max);
    }
}
