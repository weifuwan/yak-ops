package io.yak.ops.datasource2.core.connector;

import java.util.Map;

/** 一个已绑定数据源的运行时。具体插件按需实现库、表等能力接口。 */
public interface DataSourceOperations extends AutoCloseable {

    /** 配置已通过插件校验。初始化失败时也会调用 close。 */
    void initialize(Map<String, String> properties);

    @Override
    void close();
}
