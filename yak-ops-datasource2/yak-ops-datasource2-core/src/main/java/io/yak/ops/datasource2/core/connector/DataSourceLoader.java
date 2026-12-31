package io.yak.ops.datasource2.core.connector;

import io.yak.ops.datasource2.api.DataSource;
import io.yak.ops.datasource2.api.DataSourceProvider;
import io.yak.ops.datasource2.core.meta.DataSourceEntity;

import java.util.Map;
import java.util.ServiceLoader;

/**
 * 数据源加载器。
 *
 * <p>通过 Java SPI 发现数据源实现，
 * 并为具体的数据源实体创建独立实例。
 */
public final class DataSourceLoader {

    /**
     * 根据 Provider 获取数据源属性元数据。
     *
     * <p>无需绑定数据源实体。
     *
     * @param provider 数据源实现标识
     * @return 数据源属性元数据
     */
    public static PropertiesMetadata propertiesMetadata(
            String provider) {

        return instantiate(provider).propertiesMetadata();
    }

    private DataSourceLoader() {
    }

    /**
     * 根据 Provider 创建未绑定的数据源实例。
     *
     * @param provider 数据源实现标识
     * @return 未绑定的数据源实例
     */
    private static BaseDataSource instantiate(String provider) {

        Class<? extends BaseDataSource> type = lookup(provider);

        try {

            return type.getConstructor().newInstance();

        } catch (ReflectiveOperationException e) {

            throw new IllegalStateException(
                    "Cannot instantiate " + type.getName(),
                    e
            );
        }
    }

    /**
     * 测试数据源连接。
     *
     * @param provider 数据源实现标识
     * @param properties 数据源配置
     */
    public static void testConnection(
            String provider,
            Map<String, String> properties) {

        // 1. 实例化数据源插件
        BaseDataSource instance = instantiate(provider);

        // 2. 执行配置校验
        Map<String, String> checked =
                instance.validateForCreate(properties);

        // 3. 执行连接测试
        instance.doTestConnection(checked);
    }

    /**
     * 校验创建数据源时提交的配置。
     *
     * @param provider 数据源实现标识
     * @param properties 数据源配置
     */
    public static void validateForCreate(
            String provider,
            Map<String, String> properties) {

        instantiate(provider).validateForCreate(properties);
    }

    /**
     * 加载并绑定数据源实例。
     *
     * @param entity 数据源实体
     * @return 数据源实例
     */
    public static DataSource load(DataSourceEntity entity) {
        return loadRuntime(entity);
    }

    static BaseDataSource loadRuntime(DataSourceEntity entity) {

        BaseDataSource instance =
                instantiate(entity.getProvider());

        instance.bind(entity);

        return instance;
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
