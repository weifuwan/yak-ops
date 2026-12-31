package io.yak.ops.metadata.catalog.jdbc;

import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.datasource2.session.SqlSession;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.connector.CatalogOperations;

/** SQL access is scoped by datasource2 and owned by the caller for one operation. */
public abstract class JdbcCatalogOperations implements CatalogOperations {

    private final Namespace root;
    private final DataSourceAccess access;

    protected JdbcCatalogOperations(Namespace root, DataSourceAccess access) {
        this.root = root;
        this.access = access;
    }

    @Override
    public final Namespace root() {
        return root;
    }

    @Override
    public final DataSourceAccess access() {
        return access;
    }

    protected final SqlSession openSession() {
        return access.openSession(root.projectCode(), root.dataSourceId(), SqlSession.class);
    }
}
