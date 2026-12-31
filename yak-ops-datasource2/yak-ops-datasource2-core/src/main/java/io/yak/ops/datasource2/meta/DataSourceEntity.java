package io.yak.ops.datasource2.meta;

import io.yak.ops.datasource2.connector.DataSourceInfo;

/** Storage projection. Only the public source view crosses the API boundary. */
public interface DataSourceEntity extends DataSourceInfo {

    String description();
}
