package io.yak.ops.datasource2.core.meta;

import lombok.Value;

import java.time.Instant;

/**
 * 审计信息。
 */
@Value
public final class AuditInfo {

    /**
     * 创建人。
     */
    private final String creator;

    /**
     * 创建时间。
     */
    private final Instant createTime;

    /**
     * 最后修改人。
     */
    private final String lastModifier;

    /**
     * 最后修改时间。
     */
    private final Instant lastModifiedTime;

    public AuditInfo(
            String creator,
            Instant createTime,
            String lastModifier,
            Instant lastModifiedTime) {

        this.creator = creator;
        this.createTime = createTime;
        this.lastModifier = lastModifier;
        this.lastModifiedTime = lastModifiedTime;
    }

    /**
     * 创建审计信息。
     *
     * @param creator 创建人
     * @return 审计信息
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
     *
     * @param modifier 修改人
     * @return 更新后的审计信息
     */
    public AuditInfo modifiedBy(String modifier) {

        return new AuditInfo(
                creator,
                createTime,
                modifier,
                Instant.now()
        );
    }

    public String getCreator() {
        return creator;
    }

    public Instant getCreateTime() {
        return createTime;
    }

    public String getLastModifier() {
        return lastModifier;
    }

    public Instant getLastModifiedTime() {
        return lastModifiedTime;
    }
}
