package io.yak.ops.metadata.catalog.jdbc.converter;

import io.yak.ops.metadata.rel.types.Type;

@FunctionalInterface
public interface JdbcColumnDefaultValueConverter {

    String convert(Type type, String expression);
}
