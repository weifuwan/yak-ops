package io.yak.ops.metadata.connector;

import io.yak.ops.metadata.rel.types.Type;

@FunctionalInterface
public interface DataTypeConverter<T> {

    Type toType(T nativeType);
}
