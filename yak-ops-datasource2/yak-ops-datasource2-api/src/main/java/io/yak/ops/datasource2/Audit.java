package io.yak.ops.datasource2;

import java.time.Instant;

public interface Audit {

    String creator();

    Instant createdAt();

    Instant updatedAt();
}
