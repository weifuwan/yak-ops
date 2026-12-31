package io.yak.ops.datasource2.api;

import java.util.Map;

/**
 * 数据源公共访问接口。
 */
public interface DataSource {

    /**
     * 获取数据源名称。
     *
     * @return 数据源名称
     */
    String name();

    /**
     * 获取数据源实现标识。
     *
     * @return 数据源实现标识
     */
    String provider();

    /**
     * 获取数据源描述。
     *
     * @return 数据源描述
     */
    String comment();

    /**
     * 获取数据源配置属性。
     *
     * @return 只读的数据源配置属性
     */
    Map<String, String> properties();
}
