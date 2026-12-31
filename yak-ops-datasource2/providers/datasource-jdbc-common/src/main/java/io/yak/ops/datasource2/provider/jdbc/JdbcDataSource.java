package io.yak.ops.datasource2.provider.jdbc;

import io.yak.ops.datasource2.core.connector.BaseDataSource;

/**
 * JDBC 数据源公共抽象类。
 *
 * <p>为所有 JDBC 类型的数据源提供公共能力。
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
}