package io.yak.ops.datasource2.datasource;

import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.datasource2.DataSourceProvider;
import io.yak.ops.datasource2.SupportsDataSources;

public interface DataSourceDispatcher extends SupportsDataSources, DataSourceAccess {

    DataSourceProvider provider(String shortName);
}
