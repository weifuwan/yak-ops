package io.yak.ops.metadata.connector;

import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.metadata.Namespace;

/** Runtime binding for operations on a single, authorized source. */
public interface CatalogOperations {

    Namespace root();

    DataSourceAccess access();
}
