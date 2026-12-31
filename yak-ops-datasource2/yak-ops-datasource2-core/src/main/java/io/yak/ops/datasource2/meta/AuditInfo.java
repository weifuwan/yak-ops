package io.yak.ops.datasource2.meta;

import io.yak.ops.datasource2.Audit;

public interface AuditInfo extends Audit {

    String lastModifier();
}
