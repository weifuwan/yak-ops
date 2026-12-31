package io.yak.ops.meta.api.rel;

import lombok.Value;

/** ordinalPosition 从 1 开始，默认值保留源端返回的表达式。 */
@Value
public class Column {

    String name;
    int ordinalPosition;
    Type type;
    boolean nullable;
    String defaultValue;
    String comment;
    String columnKey;
}
