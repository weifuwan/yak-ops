package io.yak.ops.datasource2.api;

/**
 * 数据源插件提供者。
 *
 * <p>通过 Java SPI 机制发现具体的数据源实现。
 */
public interface DataSourceProvider {

    /**
     * 返回数据源实现的唯一标识。
     *
     * <p>Examples: jdbc-mysql, jdbc-postgresql, kafka.
     *
     * @return 数据源实现标识
     */
    String shortName();
}
