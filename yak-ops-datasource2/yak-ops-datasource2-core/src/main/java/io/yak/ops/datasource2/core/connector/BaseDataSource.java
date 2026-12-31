package io.yak.ops.datasource2.core.connector;


import io.yak.ops.datasource2.api.DataSource;
import io.yak.ops.datasource2.api.DataSourceProvider;
import io.yak.ops.datasource2.core.meta.DataSourceEntity;

import java.util.Map;

/**
 * 数据源公共抽象基类。
 *
 * <p>负责数据源实体绑定及公共属性访问。
 */
public abstract class BaseDataSource
        implements DataSource, DataSourceProvider {

    /**
     * 当前数据源绑定的实体信息。
     */
    private DataSourceEntity entity;

    /**
     * 绑定数据源实体。
     *
     * @param source 数据源实体
     */
    final void bind(DataSourceEntity source) {

        if (entity != null) {
            throw new IllegalStateException(
                    "Data source already bound"
            );
        }

        if (!shortName().equalsIgnoreCase(source.getProvider())) {
            throw new IllegalArgumentException(
                    "Provider mismatch"
            );
        }

        this.entity = source;
    }

    /**
     * 获取当前绑定的数据源实体。
     *
     * @return 数据源实体
     */
    protected final DataSourceEntity entity() {

        if (entity == null) {
            throw new IllegalStateException(
                    "Data source not bound"
            );
        }

        return entity;
    }

    @Override
    public String name() {
        return entity().getName();
    }

    @Override
    public String provider() {
        return entity().getProvider();
    }

    @Override
    public String comment() {
        return entity().getComment();
    }

    @Override
    public Map<String, String> properties() {
        return entity().getProperties();
    }
}
