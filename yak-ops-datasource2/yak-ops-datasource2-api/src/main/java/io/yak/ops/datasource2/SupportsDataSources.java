package io.yak.ops.datasource2;

import java.util.List;
import java.util.Map;

public interface SupportsDataSources {

    List<DataSource> listDataSources(long projectCode);

    void testConnection(long projectCode, String provider, Map<String, String> properties);

    void testConnection(long projectCode, long dataSourceId);

    DataSource createDataSource(long projectCode, String name, String provider, Map<String, String> properties);

    DataSource alterDataSource(long projectCode, long dataSourceId, DataSourceChange change);

    void dropDataSource(long projectCode, long dataSourceId);
}
