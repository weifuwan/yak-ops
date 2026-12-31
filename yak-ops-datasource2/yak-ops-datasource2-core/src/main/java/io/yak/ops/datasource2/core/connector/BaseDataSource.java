package io.yak.ops.datasource2.core.connector;

import io.yak.ops.datasource2.api.DataSource;
import io.yak.ops.datasource2.api.DataSourceProvider;
import io.yak.ops.datasource2.core.meta.DataSourceEntity;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数据源公共抽象基类。
 *
 * <p>负责数据源实体绑定及公共属性访问。
 */
public abstract class BaseDataSource
        implements DataSource, DataSourceProvider, AutoCloseable {

    /**
     * 获取当前数据源支持的属性元数据。
     *
     * <p>该方法允许在数据源实体绑定之前调用，
     * 实现类不应依赖具体的数据源实例配置。
     *
     * @return 数据源属性元数据
     */
    public abstract PropertiesMetadata propertiesMetadata();

    /**
     * 当前数据源绑定的实体信息。
     */
    private DataSourceEntity entity;
    private DataSourceOperations operations;
    private boolean closed;

    protected abstract DataSourceOperations newOps();

    protected boolean verifyOnCreate(Map<String, String> properties) {
        return false;
    }

    /** 只有初始化成功的实例才能被后续请求复用。 */
    final synchronized DataSourceOperations ops() {
        if (closed) {
            throw new IllegalStateException("数据源已关闭");
        }
        if (operations == null) {
            Map<String, String> config = validateForCreate(entity().getProperties());
            DataSourceOperations candidate = newOps();
            try {
                candidate.initialize(config);
                operations = candidate;
            } catch (RuntimeException | Error failure) {
                try {
                    candidate.close();
                } catch (RuntimeException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
                throw failure;
            }
        }
        return operations;
    }

    @Override
    public final synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (operations != null) {
            DataSourceOperations current = operations;
            operations = null;
            current.close();
        }
    }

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
     * 校验创建数据源时提交的配置。
     *
     * @param properties 用户提交的数据源配置
     * @return 已通过校验的不可修改配置快照
     */
    final Map<String, String> validateForCreate(
            Map<String, String> properties) {

        Map<String, String> values = properties == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(
                new LinkedHashMap<>(properties));

        // 1. 通用属性校验
        PropertiesMetadataHelpers.validatePropertyForCreate(
                propertiesMetadata(),
                values
        );

        // 2. 插件专属配置校验
        validateConfiguration(values);

        return values;
    }

    /**
     * 执行数据源连接测试。
     *
     * <p>由具体的数据源插件实现。
     *
     * @param properties 已通过配置校验的数据源属性
     */
    protected abstract void doTestConnection(
            Map<String, String> properties);

    /**
     * 校验数据源插件特有的配置规则。
     *
     * <p>子类可以根据自身需求重写该方法。
     *
     * <p>该方法只负责配置合法性校验，
     * 不应建立数据库连接或初始化外部资源。
     *
     * @param properties 数据源配置
     */
    protected void validateConfiguration(
            Map<String, String> properties) {

        // 默认无需额外校验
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
