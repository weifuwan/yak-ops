package io.yak.ops.datasource2;

/**
 * A provider that identifies a concrete data source implementation.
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