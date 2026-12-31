package io.yak.ops.datasource2;

import io.yak.ops.datasource2.connector.DataSourceOperations;
import io.yak.ops.datasource2.exceptions.UnsupportedCapabilityException;

/** ServiceLoader shares a descriptor, never a configured runtime. */
public interface DataSourceProvider {

    String shortName();

    /** Create an uninitialized runtime owned by a single registration or temporary probe. */
    default DataSourceOperations newOps() {
        throw new UnsupportedCapabilityException("No connection runtime for provider: " + shortName());
    }
}
