package io.yak.ops.datasource2.jdbc.config;

import io.yak.ops.datasource2.jdbc.utils.JdbcConnectionTimeouts;

public interface JdbcConfig {

    String jdbcUrl();

    String driverClassName();

    JdbcConnectionTimeouts timeouts();
}
