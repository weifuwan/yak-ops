package io.yak.ops.datasource2.provider.jdbc;

import io.yak.ops.datasource2.provider.jdbc.config.JdbcConfig;
import io.yak.ops.datasource2.provider.jdbc.operation.JdbcDatabaseOperations;
import io.yak.ops.datasource2.provider.jdbc.operation.JdbcDialect;
import io.yak.ops.datasource2.provider.jdbc.operation.JdbcTableOperations;
import io.yak.ops.meta.api.rel.TypeConverter;

import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** MySQL 与 Doris FE 共用的 Connector/J 连接规则和元数据读取方式。 */
public abstract class MySQLCompatibleDataSource extends JdbcDataSource {

    private static final Pattern URL = Pattern.compile(
            "(jdbc:mysql://[A-Za-z0-9.-]+(?::[0-9]{1,5})?)(?:/([A-Za-z0-9_-]*))?");

    @Override
    protected final String connectionUrl(JdbcConfig config) {
        if (!"com.mysql.cj.jdbc.Driver".equals(config.getJdbcDriver())) {
            throw new IllegalArgumentException("请使用 MySQL Connector/J 驱动");
        }
        Matcher match = URL.matcher(config.getJdbcUrl());
        if (!match.matches()) {
            throw new IllegalArgumentException("仅支持不含参数的单主机 MySQL URL");
        }
        String db = match.group(2);
        String database = config.getJdbcDatabase();
        if (database != null) {
            if (!database.matches("[A-Za-z0-9_-]+")
                    || (db != null && !db.isEmpty() && !db.equals(database))) {
                throw new IllegalArgumentException("jdbc-database 非法或与 URL 冲突");
            }
            db = database;
        }
        return match.group(1) + "/" + (db == null ? "" : db);
    }

    @Override
    protected final Properties connectionOptions(JdbcConfig config) {
        String timeout = String.valueOf(config.getConnectTimeoutMs());
        Properties options = new Properties();
        options.setProperty("connectTimeout", timeout);
        options.setProperty("socketTimeout", timeout);
        return options;
    }

    protected abstract TypeConverter newTypeConverter();

    protected abstract JdbcDialect newDialect();

    @Override
    protected JdbcDataSourceOperations newOps() {
        JdbcDialect dialect = newDialect();
        return new JdbcDataSourceOperations(this::createPool, new JdbcDatabaseOperations(),
                new JdbcTableOperations(newTypeConverter(), dialect), dialect);
    }
}
