package io.yak.ops.datasource2.provider.jdbc;

import io.yak.ops.datasource2.core.connector.BaseDataSource;
import io.yak.ops.datasource2.provider.jdbc.config.JdbcConfig;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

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

    /**
     * 创建用于连接测试的临时 JDBC 连接。
     *
     * <p>连接由父类统一负责关闭。
     *
     * @param config JDBC 配置
     * @return JDBC 连接
     * @throws SQLException 连接创建失败
     */
    protected abstract Connection openTestConnection(
            JdbcConfig config) throws SQLException;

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
        config.getJdbcUrl();
        config.getJdbcDriver();
        config.getJdbcDatabase();
        config.getUsername();
        config.getPassword();

        // 3. 校验连接池参数
        int min = config.getPoolMinSize();
        int max = config.getPoolMaxSize();

        config.getPoolMaxIdle();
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
    }
}