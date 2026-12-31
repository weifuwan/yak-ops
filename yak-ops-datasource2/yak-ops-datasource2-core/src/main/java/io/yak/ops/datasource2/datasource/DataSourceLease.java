package io.yak.ops.datasource2.datasource;

import io.yak.ops.datasource2.connector.DataSourceOperations;

/** Keeps the provider resources alive for the duration of one operation. */
interface DataSourceLease extends AutoCloseable {

    DataSourceOperations operations();

    @Override
    void close();
}
