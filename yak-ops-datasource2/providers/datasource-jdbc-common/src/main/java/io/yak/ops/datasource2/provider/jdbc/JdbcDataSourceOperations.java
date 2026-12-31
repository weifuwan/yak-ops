package io.yak.ops.datasource2.provider.jdbc;

import io.yak.ops.datasource2.core.connector.DataSourceOperations;
import io.yak.ops.datasource2.provider.jdbc.operation.JdbcDatabaseOperations;
import io.yak.ops.datasource2.provider.jdbc.operation.JdbcDialect;
import io.yak.ops.datasource2.provider.jdbc.operation.JdbcTableOperations;
import io.yak.ops.meta.api.Capability;
import io.yak.ops.meta.api.CatalogEditor;
import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.Namespace;
import io.yak.ops.meta.api.Schema;
import io.yak.ops.meta.api.SupportsSchemas;
import io.yak.ops.meta.api.rel.Table;
import io.yak.ops.meta.api.rel.TableCatalog;
import io.yak.ops.meta.api.rel.TableChange;
import io.yak.ops.meta.api.rel.TableDefinition;

import org.apache.commons.dbcp2.BasicDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** 每次操作独立借还连接。池只在数据源退出使用后关闭。 */
public final class JdbcDataSourceOperations implements DataSourceOperations, SupportsSchemas, TableCatalog, CatalogEditor {

    private final Function<Map<String, String>, BasicDataSource> poolFactory;
    private final JdbcDatabaseOperations databases;
    private final JdbcTableOperations tables;
    private final JdbcDialect dialect;
    private BasicDataSource pool;

    public JdbcDataSourceOperations(Function<Map<String, String>, BasicDataSource> poolFactory,
                                    JdbcDatabaseOperations databases, JdbcTableOperations tables,
                                    JdbcDialect dialect) {
        this.dialect = dialect;
        this.poolFactory = poolFactory;
        this.databases = databases;
        this.tables = tables;
    }

    @Override
    public void initialize(Map<String, String> properties) {
        if (pool != null) {
            throw new IllegalStateException("连接池已初始化");
        }
        pool = poolFactory.apply(properties);
    }

    @Override
    public List<NameIdentifier> listSchemas(Namespace catalog) {
        return query(connection -> databases.listSchemas(connection, catalog));
    }

    @Override
    public Schema loadSchema(NameIdentifier schema) {
        return query(connection -> databases.loadSchema(connection, schema));
    }

    @Override
    public List<NameIdentifier> listTables(Namespace schema) {
        return query(connection -> {
            List<NameIdentifier> identifiers = tables.listTables(connection, schema);
            if (identifiers.isEmpty()) {
                // 空库与不存在或不可见的库在 TABLES 中都没有记录。
                databases.loadSchema(connection, schema.asIdentifier());
            }
            return identifiers;
        });
    }

    @Override
    public Table loadTable(NameIdentifier table) {
        return query(connection -> tables.loadTable(connection, table));
    }

    @Override
    public Set<Capability> capabilities() {
        return dialect.capabilities();
    }

    @Override
    public void createSchema(NameIdentifier schema) {
        query(connection -> {
            dialect.createSchema(connection, schema);
            return null;
        });
    }

    @Override
    public void dropSchema(NameIdentifier schema) {
        query(connection -> {
            dialect.dropSchema(connection, schema);
            return null;
        });
    }

    @Override
    public void createTable(NameIdentifier table, TableDefinition definition) {
        query(connection -> {
            dialect.createTable(connection, table, definition);
            return null;
        });
    }

    @Override
    public void alterTable(NameIdentifier table, TableChange change) {
        query(connection -> {
            dialect.alterTable(connection, table, change);
            return null;
        });
    }

    @Override
    public void dropTable(NameIdentifier table) {
        query(connection -> {
            dialect.dropTable(connection, table);
            return null;
        });
    }

    private <T> T query(Query<T> query) {
        try (Connection connection = pool.getConnection()) {
            return query.read(connection);
        } catch (SQLException e) {
            String state = e.getSQLState();
            String message = "元数据操作失败，SQLState=" + state + "，错误码=" + e.getErrorCode();
            if ((state != null && state.startsWith("28")) || e.getErrorCode() == 1044
                    || e.getErrorCode() == 1142 || e.getErrorCode() == 1227) {
                throw new SecurityException(message);
            }
            throw new IllegalStateException(message);
        }
    }

    @Override
    public void close() {
        if (pool != null) {
            BasicDataSource current = pool;
            pool = null;
            try {
                current.close();
            } catch (SQLException e) {
                throw new IllegalStateException("关闭连接池失败，SQLState=" + e.getSQLState());
            }
        }
    }

    @FunctionalInterface
    private interface Query<T> {
        T read(Connection connection) throws SQLException;
    }
}
