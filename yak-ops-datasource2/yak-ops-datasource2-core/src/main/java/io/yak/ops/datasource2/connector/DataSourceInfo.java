package io.yak.ops.datasource2.connector;

import io.yak.ops.datasource2.DataSource;

import java.util.Map;

/** Provider initialization context. Secret values are resolved separately. */
public interface DataSourceInfo {

    DataSource source();

    Map<String, String> properties();

    Map<String, String> credentialReferences();
}
