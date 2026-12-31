package io.yak.ops.datasource2.provider.mysql;

import io.yak.ops.datasource2.provider.jdbc.JdbcDataSource;
import io.yak.ops.datasource2.provider.jdbc.config.JdbcConfig;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MySQL 数据源实现。
 */
public class MySQLDataSource extends JdbcDataSource {

    /**
     * 普通单主机 MySQL JDBC URL。
     */
    private static final Pattern URL = Pattern.compile(
            "(jdbc:mysql://[A-Za-z0-9.-]+(?::[0-9]{1,5})?)"
                    + "(?:/([A-Za-z0-9_-]*))?");

    @Override
    public String shortName() {
        return "jdbc-mysql";
    }

    /**
     * 创建 MySQL 测试连接。
     */
    @Override
    protected Connection openTestConnection(
            JdbcConfig config) throws SQLException {

        // 1. 检查驱动类型
        if (!"com.mysql.cj.jdbc.Driver"
                .equals(config.getJdbcDriver())) {

            throw new IllegalArgumentException(
                    "请使用 MySQL Connector/J 驱动");
        }

        // 2. 解析 JDBC URL
        Matcher match = URL.matcher(config.getJdbcUrl());

        if (!match.matches()) {
            throw new IllegalArgumentException(
                    "仅支持不含参数的单主机 MySQL URL");
        }

        // 3. 处理数据库名称
        String db = match.group(2);
        String database = config.getJdbcDatabase();

        if (database != null) {

            if (!database.matches("[A-Za-z0-9_-]+")
                    || (db != null
                    && !db.isEmpty()
                    && !db.equals(database))) {

                throw new IllegalArgumentException(
                        "jdbc-database 非法或与 URL 冲突");
            }

            db = database;
        }

        String url = match.group(1)
                + "/"
                + (db == null ? "" : db);

        // 4. 构建连接参数
        String timeout = String.valueOf(
                config.getConnectTimeoutMs());

        Properties options = new Properties();

        options.setProperty("user", config.getUsername());
        options.setProperty("password", config.getPassword());

        // 建立连接超时
        options.setProperty("connectTimeout", timeout);

        // 网络读取超时
        options.setProperty("socketTimeout", timeout);

        // 5. 创建临时连接
        return new com.mysql.cj.jdbc.Driver()
                .connect(url, options);
    }
}