package io.yak.ops.datasource2.provider.jdbc;

import io.yak.ops.datasource2.core.connector.BaseDataSource;
import io.yak.ops.datasource2.provider.jdbc.config.JdbcConfig;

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