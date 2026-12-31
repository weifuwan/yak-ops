package io.yak.ops.datasource2.jdbc.utils;

import java.time.Duration;

public interface JdbcConnectionTimeouts {

    Duration connectTimeout();

    Duration socketTimeout();
}
