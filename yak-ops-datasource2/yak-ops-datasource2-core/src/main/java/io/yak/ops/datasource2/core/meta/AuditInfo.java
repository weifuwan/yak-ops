package io.yak.ops.datasource2.core.meta;

import java.time.Instant;

import lombok.Value;

/**
 * 审计信息。
 */
@Value
public class AuditInfo {

    /**
     * 创建人。
     */
    String creator;

    /**
     * 创建时间。
     */
    Instant createTime;

    /**
     * 最后修改人。
     */
    String lastModifier;

    /**
     * 最后修改时间。
     */
    Instant lastModifiedTime;

    /**
     * 创建审计信息。
     */
    public static AuditInfo create(String creator) {

        Instant now = Instant.now();

        return new AuditInfo(
                creator,
                now,
                creator,
                now
        );
    }

    /**
     * 更新审计信息。
     */
    public AuditInfo modifiedBy(String modifier) {

        return new AuditInfo(
                creator,
                createTime,
                modifier,
                Instant.now()
        );
    }
}