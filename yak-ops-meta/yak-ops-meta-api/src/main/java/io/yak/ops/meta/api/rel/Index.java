package io.yak.ops.meta.api.rel;

import lombok.Value;

/** 每个索引字段按 position 排序，同名记录构成联合索引。 */
@Value
public class Index {

    String name;
    String type;
    boolean unique;
    int position;
    String column;
}
