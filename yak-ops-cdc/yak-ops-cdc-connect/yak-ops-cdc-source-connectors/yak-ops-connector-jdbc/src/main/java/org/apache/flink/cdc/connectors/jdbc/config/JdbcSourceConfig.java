package org.apache.flink.cdc.connectors.jdbc.config;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable configuration for the bounded JDBC source. */
public final class JdbcSourceConfig implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final IntOption FETCH_SIZE = new IntOption("scan.fetch-size", 1000, 1, 100000);
    public static final IntOption BATCH_SIZE = new IntOption("scan.batch-size", 1024, 1, 100000);
    public static final IntOption SPLIT_SIZE = new IntOption("scan.split-size", 100000, 1, 10000000);
    public static final IntOption QUERY_TIMEOUT = new IntOption("scan.query-timeout", 0, 0, 86400);

    /** Shared with the pipeline adapter without depending on Flink CDC. */
    public static final class IntOption {
        public final String key;
        public final int defaultValue;
        public final int min;
        public final int max;

        private IntOption(String key, int defaultValue, int min, int max) {
            this.key = key;
            this.defaultValue = defaultValue;
            this.min = min;
            this.max = max;
        }

        private void validate(int value) {
            if (value < min || value > max) {
                throw new IllegalArgumentException(key + " must be between " + min + " and " + max);
            }
        }
    }

    private final String url;
    private final String driverName;
    private final String username;
    private final String password;
    private final List<String> tables;
    private final int fetchSize;
    private final int batchSize;
    private final int splitSize;
    private final int queryTimeoutSeconds;
    private final int parallelism;

    public JdbcSourceConfig(
            String url,
            String driverName,
            String username,
            String password,
            List<String> tables,
            int fetchSize,
            int splitSize,
            int parallelism) {
        this(url, driverName, username, password, tables, fetchSize, BATCH_SIZE.defaultValue,
                splitSize, QUERY_TIMEOUT.defaultValue, parallelism);
    }

    public JdbcSourceConfig(
            String url,
            String driverName,
            String username,
            String password,
            List<String> tables,
            int fetchSize,
            int batchSize,
            int splitSize,
            int queryTimeoutSeconds,
            int parallelism) {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("JDBC url must not be empty");
        }
        if (driverName == null || driverName.trim().isEmpty()) {
            throw new IllegalArgumentException("JDBC driver-name must not be empty");
        }
        if (tables == null || tables.isEmpty()) {
            throw new IllegalArgumentException("JDBC source requires at least one table");
        }
        FETCH_SIZE.validate(fetchSize);
        BATCH_SIZE.validate(batchSize);
        SPLIT_SIZE.validate(splitSize);
        QUERY_TIMEOUT.validate(queryTimeoutSeconds);
        if (parallelism < 1 || parallelism > 128) {
            throw new IllegalArgumentException("pipeline.parallelism must be between 1 and 128");
        }
        this.url = url.trim();
        this.driverName = driverName.trim();
        this.username = username == null ? "" : username;
        this.password = password == null ? "" : password;
        this.tables = Collections.unmodifiableList(new ArrayList<>(tables));
        this.fetchSize = fetchSize;
        this.batchSize = batchSize;
        this.splitSize = splitSize;
        this.queryTimeoutSeconds = queryTimeoutSeconds;
        this.parallelism = parallelism;
    }

    public String getUrl() {
        return url;
    }

    public String getDriverName() {
        return driverName;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public List<String> getTables() {
        return tables;
    }

    public int getFetchSize() {
        return fetchSize;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public int getSplitSize() {
        return splitSize;
    }

    public int getQueryTimeoutSeconds() {
        return queryTimeoutSeconds;
    }

    public int getParallelism() {
        return parallelism;
    }
}
