package io.yak.ops.datasource2.jdbc;

/** Whether the connection can be configured at the server level. */
public class JdbcDataSourceCapability {

    public boolean requiresDatabase() {
        return true;
    }
}
