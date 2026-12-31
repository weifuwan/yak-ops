package io.yak.ops.datasource2.core.meta;

import lombok.Value;

/** 对外提供注册信息，不包含连接配置。 */
@Value
public class DataSourceInfo {

    long id;
    long projectCode;
    String name;
    String provider;
    String comment;
    boolean enabled;
    long version;
    AuditInfo auditInfo;

    public static DataSourceInfo from(DataSourceEntity entity) {
        return new DataSourceInfo(entity.getId(), entity.getProjectCode(), entity.getName(),
                entity.getProvider(), entity.getComment(), entity.isEnabled(), entity.getVersion(),
                entity.getAuditInfo());
    }
}
