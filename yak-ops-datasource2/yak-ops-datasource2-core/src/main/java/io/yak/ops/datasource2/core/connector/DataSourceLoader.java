package io.yak.ops.datasource2.core.connector;


import io.yak.ops.datasource2.api.DataSource;
import io.yak.ops.datasource2.api.DataSourceProvider;
import io.yak.ops.datasource2.core.meta.DataSourceEntity;

import java.util.ServiceLoader;

/**
 * 数据源加载器。
 *
 * <p>通过 Java SPI 发现数据源实现，
 * 并为具体的数据源实体创建独立实例。
 */
public final class DataSourceLoader {

    private DataSourceLoader() {
    }

    /**
     * 加载数据源。
     *
     * @param entity 数据源实体
     * @return 数据源实例
     */
    public static DataSource load(DataSourceEntity entity) {

        String provider = entity.getProvider();

        Class<? extends BaseDataSource> type = lookup(provider);

        try {

            BaseDataSource instance =
                    type.getConstructor().newInstance();

            instance.bind(entity);

            return instance;

        } catch (ReflectiveOperationException e) {

            throw new IllegalStateException(
                    "Cannot instantiate " + type.getName(),
                    e
            );
        }
    }

    /**
     * 根据 Provider 标识查找具体的数据源实现类。
     *
     * @param provider 数据源实现标识
     * @return 数据源实现类
     */
    private static Class<? extends BaseDataSource> lookup(
            String provider) {

        if (provider == null || provider.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Missing provider"
            );
        }

        Class<? extends BaseDataSource> match = null;

        for (DataSourceProvider candidate :
                ServiceLoader.load(DataSourceProvider.class)) {

            if (!provider.equalsIgnoreCase(candidate.shortName())) {
                continue;
            }

            if (match != null) {
                throw new IllegalStateException(
                        "Duplicate provider: " + provider
                );
            }

            if (!(candidate instanceof BaseDataSource)) {
                throw new IllegalStateException(
                        "Expected BaseDataSource: "
                                + candidate.getClass().getName()
                );
            }

            match = candidate.getClass()
                    .asSubclass(BaseDataSource.class);
        }

        if (match == null) {
            throw new IllegalArgumentException(
                    "Unknown provider: " + provider
            );
        }

        return match;
    }
}
