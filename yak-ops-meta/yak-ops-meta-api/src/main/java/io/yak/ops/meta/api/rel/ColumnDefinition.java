package io.yak.ops.meta.api.rel;

import java.math.BigDecimal;

import lombok.Builder;
import lombok.Value;

/** 写入类型使用统一枚举，禁止拼入源端返回的类型声明或默认表达式。 */
@Value
@Builder
public class ColumnDefinition {

    String name;
    Type.Kind kind;
    Integer size;
    Integer scale;
    boolean nullable;
    BigDecimal numericDefault;
    String stringDefault;
}
