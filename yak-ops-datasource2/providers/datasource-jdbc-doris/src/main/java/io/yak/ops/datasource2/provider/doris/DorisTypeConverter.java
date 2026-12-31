package io.yak.ops.datasource2.provider.doris;

import io.yak.ops.datasource2.provider.jdbc.converter.JdbcTypeConverter;
import io.yak.ops.meta.api.rel.Type.Kind;

public final class DorisTypeConverter extends JdbcTypeConverter {

    @Override
    protected Kind kindOf(String name) {
        switch (name) {
            case "DATEV2":
                return Kind.DATE;
            case "DATETIMEV2":
                return Kind.DATETIME;
            case "TIMEV2":
                return Kind.TIME;
            case "DECIMALV2":
            case "DECIMALV3":
            case "DECIMAL32":
            case "DECIMAL64":
            case "DECIMAL128":
            case "DECIMAL256":
                return Kind.DECIMAL;
            case "JSONB":
                return Kind.JSON;
            case "TEXT":
                return Kind.STRING;
            default:
                return super.kindOf(name);
        }
    }
}
