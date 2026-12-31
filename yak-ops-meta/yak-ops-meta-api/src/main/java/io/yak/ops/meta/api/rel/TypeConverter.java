package io.yak.ops.meta.api.rel;

/** 将源端声明映射为统一类型，不执行目标端类型降级。 */
public interface TypeConverter {

    Type convert(String dataType, String nativeType, Integer precision, Integer scale, Long length);
}
