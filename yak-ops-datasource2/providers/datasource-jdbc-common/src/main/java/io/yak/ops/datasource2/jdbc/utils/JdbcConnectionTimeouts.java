package io.yak.ops.datasource2.jdbc.utils;

import java.time.Duration;

public final class JdbcConnectionTimeouts {

    private final Duration connectTimeout;
    private final Duration socketTimeout;

    public JdbcConnectionTimeouts(int connectMillis, int socketMillis) {
        this.connectTimeout = Duration.ofMillis(connectMillis);
        this.socketTimeout = Duration.ofMillis(socketMillis);
    }

    public Duration connectTimeout() {
        return connectTimeout;
    }

    public Duration socketTimeout() {
        return socketTimeout;
    }

    /** Probes must have a finite read timeout even when long-running queries do not. */
    public Duration probeTimeout() {
        return socketTimeout.isZero() || socketTimeout.compareTo(connectTimeout) > 0 ? connectTimeout : socketTimeout;
    }

    public int validationSeconds() {
        return (int) ((probeTimeout().toMillis() + 999L) / 1000L);
    }
}
