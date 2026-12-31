package io.yak.ops.metadata.catalog.doris.converter;

import io.yak.ops.metadata.catalog.jdbc.converter.JdbcTypeConverter;
import io.yak.ops.metadata.rel.types.Type;

public abstract class DorisTypeConverter implements JdbcTypeConverter {

    @Override
    public Type toType(String nativeType) {
        return toType(nativeType, java.sql.Types.OTHER, 0, 0);
    }
}
