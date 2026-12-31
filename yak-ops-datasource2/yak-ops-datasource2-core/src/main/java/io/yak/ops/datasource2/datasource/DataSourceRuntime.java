package io.yak.ops.datasource2.datasource;

import io.yak.ops.datasource2.DataSource;
import io.yak.ops.datasource2.connector.DataSourceOperations;

import java.util.concurrent.atomic.AtomicInteger;

/** The cache owns one reference. Each open session pins its version until it is returned. */
final class DataSourceRuntime implements DataSourceLease {

    private final DataSource source;
    private final DataSourceOperations operations;
    private final AtomicInteger references = new AtomicInteger(1);

    DataSourceRuntime(DataSource source, DataSourceOperations operations) {
        this.source = source;
        this.operations = operations;
    }

    String identity() {
        return source.projectCode() + "/" + source.id() + " v" + source.version();
    }

    boolean matches(DataSource candidate) {
        return source.version() == candidate.version() && source.provider().equals(candidate.provider());
    }

    /** Called only inside the cache's per-key compute operation. */
    DataSourceRuntime retain() {
        references.incrementAndGet();
        return this;
    }

    @Override
    public DataSourceOperations operations() {
        return operations;
    }

    @Override
    public void close() {
        if (references.decrementAndGet() == 0) {
            operations.close();
        }
    }
}
