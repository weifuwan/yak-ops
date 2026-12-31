package io.yak.ops.metadata.catalog.jdbc.converter;

import io.yak.ops.metadata.connector.DataTypeConverter;
import io.yak.ops.metadata.rel.types.Type;

public interface JdbcTypeConverter extends DataTypeConverter<String> {

    Type toType(String typeName, int jdbcType, int precision, int scale);
}
