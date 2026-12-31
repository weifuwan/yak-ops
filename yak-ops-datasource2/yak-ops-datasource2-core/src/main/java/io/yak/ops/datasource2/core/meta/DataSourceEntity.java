package io.yak.ops.datasource2.core.meta;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import lombok.Builder;
import lombok.Getter;

/**
 * 数据源实体。
 */
@Getter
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

    private final boolean enabled;
    private final long version;

    public DataSourceEntity(Long id, Long projectCode, String name, String comment, String provider,
                            Map<String, String> properties, AuditInfo auditInfo) {
        this(id, projectCode, name, comment, provider, properties, auditInfo, true, 1L);
    }

    @Builder(toBuilder = true)
    public DataSourceEntity(
            Long id,
            Long projectCode,
            String name,
            String comment,
            String provider,
            Map<String, String> properties,
            AuditInfo auditInfo, Boolean enabled, Long version) {

        this.id = id;
        this.projectCode = projectCode;
        this.name = name;
        this.comment = comment;
        this.provider = provider;
        this.properties = properties == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new HashMap<>(properties));
        this.auditInfo = auditInfo;
        this.enabled = enabled == null || enabled;
        this.version = version == null ? 1L : version;
    }
}
