package io.yak.ops.metadata.rel;

import io.yak.ops.metadata.NameIdentifier;

public interface TableChange {

    NameIdentifier table();

    enum Kind {
        RENAME,
        ADD_COLUMN,
        DROP_COLUMN,
        ALTER_COLUMN,
        UPDATE_COMMENT
    }

    Kind kind();
}
