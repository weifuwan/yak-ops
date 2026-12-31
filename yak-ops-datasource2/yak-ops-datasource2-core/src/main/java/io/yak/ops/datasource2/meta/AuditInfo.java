package io.yak.ops.datasource2.meta;

import java.time.Instant;

import lombok.Builder;
import lombok.Value;

/**
 * Audit information for an entity.
 */
@Value
@Builder(toBuilder = true)
public class AuditInfo {

    /**
     * 创建人
     */
    String creator;

    /**
     * 创建时间
     */
    Instant createTime;

    /**
     * 最后修改人
     */
    String lastModifier;

    /**
     * 最后修改时间
     */
    Instant lastModifiedTime;

    /**
     * 创建审计信息
     *
     * @param creator 创建人
     * @return 审计信息
     */
    public static AuditInfo create(String creator) {
        Instant now = Instant.now();

        return AuditInfo.builder()
                .creator(creator)
                .createTime(now)
                .lastModifier(creator)
                .lastModifiedTime(now)
                .build();
    }

    /**
     * 更新审计信息
     *
     * @param modifier 修改人
     * @return 更新后的审计信息
     */
    public AuditInfo modifiedBy(String modifier) {
        return this.toBuilder()
                .lastModifier(modifier)
                .lastModifiedTime(Instant.now())
                .build();
    }
}