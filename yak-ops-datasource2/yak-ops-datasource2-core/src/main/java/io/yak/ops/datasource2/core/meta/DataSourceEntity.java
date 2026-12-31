package io.yak.ops.datasource2.core.meta;

import lombok.Builder;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 数据源实体。
 */
@Builder
public final class DataSourceEntity {

    /**
     * 数据源唯一标识。
     */
    private final Long id;

    /**
     * 所属项目编码。
     */
    private final Long projectCode;

    /**
     * 数据源名称。
     */
    private final String name;

    /**
     * 数据源描述。
     */
    private final String comment;

    /**
     * 数据源实现标识。
     */
    private final String provider;

    /**
     * 数据源配置属性。
     */
    private final Map<String, String> properties;

    /**
     * 审计信息。
     */
    private final AuditInfo auditInfo;

    public DataSourceEntity(
            Long id,
            Long projectCode,
            String name,
            String comment,
            String provider,
            Map<String, String> properties,
            AuditInfo auditInfo) {

        this.id = id;
        this.projectCode = projectCode;
        this.name = name;
        this.comment = comment;
        this.provider = provider;
        this.properties = Collections.unmodifiableMap(
                new HashMap<>(properties)
        );
        this.auditInfo = auditInfo;
    }

    public Long getId() {
        return id;
    }

    public Long getProjectCode() {
        return projectCode;
    }

    public String getName() {
        return name;
    }

    public String getComment() {
        return comment;
    }

    public String getProvider() {
        return provider;
    }

    public Map<String, String> getProperties() {
        return properties;
    }

    public AuditInfo getAuditInfo() {
        return auditInfo;
    }
}
