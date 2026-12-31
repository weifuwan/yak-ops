package io.yak.ops.datasource2.provider.jdbc;

import io.yak.ops.datasource2.core.connector.BaseDataSource;
import io.yak.ops.datasource2.provider.jdbc.config.JdbcConfig;

import org.apache.commons.dbcp2.BasicDataSource;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.Properties;

/**
 * JDBC 数据源公共抽象类。
 */
public abstract class JdbcDataSource extends BaseDataSource {

    /**
     * JDBC 数据源共享的属性元数据。
     */
    private static final JdbcDataSourcePropertiesMetadata METADATA =
            new JdbcDataSourcePropertiesMetadata();

    /**
     * 获取 JDBC 数据源属性元数据。
     */
    @Override
    public JdbcDataSourcePropertiesMetadata propertiesMetadata() {
        return METADATA;
    }

    /**
     * 执行 JDBC 数据源连接测试。
     */
    @Override
    protected final void doTestConnection(
            Map<String, String> properties) {

        JdbcConfig config = new JdbcConfig(
                propertiesMetadata()
                        .transformProperties(properties));

        // JDBC isValid 的超时时间单位为秒
        int seconds = (int) (
                (config.getConnectTimeoutMs() + 999L) / 1000L);

        try (Connection connection = openTestConnection(config)) {

            if (connection == null
                    || !connection.isValid(seconds)) {

                throw new IllegalStateException(
                        "数据库连接不可用");
            }

        } catch (SQLException e) {

            throw new IllegalStateException(
                    "数据库连接测试失败，SQLState="
                            + e.getSQLState()
                            + "，错误码="
                            + e.getErrorCode());
        }
    }

    @Override
    protected final boolean verifyOnCreate(Map<String, String> properties) {
        return new JdbcConfig(propertiesMetadata().transformProperties(properties)).getVerifyOnCreate();
    }

    protected abstract Driver newDriver() throws SQLException;

    protected abstract String connectionUrl(JdbcConfig config);

    protected abstract Properties connectionOptions(JdbcConfig config);

    private Connection openTestConnection(JdbcConfig config) throws SQLException {
        Properties options = connectionOptions(config);
        options.setProperty("user", config.getUsername());
        options.setProperty("password", config.getPassword());
        return newDriver().connect(connectionUrl(config), options);
    }

    /** 与连接探测共享驱动、地址解析和超时配置，池由运行时独占。 */
    protected final BasicDataSource createPool(Map<String, String> properties) {
        JdbcConfig config = new JdbcConfig(propertiesMetadata().transformProperties(properties));
        BasicDataSource pool = new BasicDataSource();
        try {
            pool.setDriver(newDriver());
        } catch (SQLException e) {
            throw new IllegalStateException("初始化 JDBC 驱动失败，SQLState=" + e.getSQLState());
        }
        pool.setUrl(connectionUrl(config));
        pool.setUsername(config.getUsername());
        pool.setPassword(config.getPassword());
        connectionOptions(config).forEach((key, value) ->
                pool.addConnectionProperty((String) key, (String) value));
        pool.setMaxTotal(config.getPoolMaxSize());
        pool.setMaxIdle(config.getPoolMaxIdle());
        pool.setMinIdle(config.getPoolMinSize());
        pool.setInitialSize(config.getPoolMinSize());
        pool.setTimeBetweenEvictionRunsMillis(Duration.ofMinutes(1).toMillis());
        pool.setMaxWaitMillis(config.getMaxWaitMs());
        pool.setTestOnBorrow(config.getTestOnBorrow());
        return pool;
    }

    /**
     * 校验 JDBC 数据源配置。
     */
    @Override
    protected void validateConfiguration(
            Map<String, String> properties) {

        // 1. 提取 JDBC 配置
        JdbcConfig config = new JdbcConfig(
                propertiesMetadata()
                        .transformProperties(properties)
        );

        // 2. 校验基础连接参数
        connectionUrl(config);
        config.getUsername();
        config.getPassword();

        // 3. 校验连接池参数
        int min = config.getPoolMinSize();
        int max = config.getPoolMaxSize();

        int maxIdle = config.getPoolMaxIdle();
        config.getMaxWaitMs();
        config.getConnectTimeoutMs();
        config.getTestOnBorrow();
        config.getVerifyOnCreate();

        // 4. 校验配置项之间的关联关系
        if (min > max) {
            throw new IllegalArgumentException(
                    "jdbc.pool.min-size 不能大于 jdbc.pool.max-size"
            );
        }
        if (min > maxIdle) {
            throw new IllegalArgumentException("jdbc.pool.min-size 不能大于 jdbc.pool.max-idle");
        }
    }
}
