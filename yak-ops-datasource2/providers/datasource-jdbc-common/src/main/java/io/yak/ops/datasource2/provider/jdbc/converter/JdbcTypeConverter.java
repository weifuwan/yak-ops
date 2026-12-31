package io.yak.ops.datasource2.provider.jdbc.converter;

import io.yak.ops.meta.api.rel.Type;
import io.yak.ops.meta.api.rel.Type.Kind;
import io.yak.ops.meta.api.rel.TypeConverter;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 保留完整的原始声明，包括 UNSIGNED、枚举值以及复杂类型的子类型。 */
public abstract class JdbcTypeConverter implements TypeConverter {

    private static final Pattern BASE = Pattern.compile("^([a-zA-Z0-9_]+)");
    private static final Pattern DECIMAL = Pattern.compile(
            "(?i)^decimal(?:v[23]|32|64|128|256)?\\s*\\(\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*\\)");

    @Override
    public final Type convert(String dataType, String nativeType, Integer precision, Integer scale, Long length) {
        String declaration = nativeType == null || nativeType.trim().isEmpty() ? dataType : nativeType;
        Kind kind = resolve(declaration);
        if (kind == Kind.UNKNOWN) {
            kind = resolve(dataType);
        }
        if (kind == Kind.DECIMAL && declaration != null) {
            Matcher matcher = DECIMAL.matcher(declaration.trim());
            if (matcher.find()) {
                precision = Integer.valueOf(matcher.group(1));
                scale = Integer.valueOf(matcher.group(2));
            }
        }
        return new Type(kind, declaration, precision, scale, length);
    }

    private Kind resolve(String declaration) {
        if (declaration == null) {
            return Kind.UNKNOWN;
        }
        Matcher matcher = BASE.matcher(declaration.trim());
        return matcher.find() ? kindOf(matcher.group(1).toUpperCase(Locale.ROOT)) : Kind.UNKNOWN;
    }

    protected Kind kindOf(String name) {
        switch (name) {
            case "INTEGER":
                return Kind.INT;
            case "BOOL":
                return Kind.BOOLEAN;
            case "NUMERIC":
                return Kind.DECIMAL;
            default:
                try {
                    return Kind.valueOf(name);
                } catch (IllegalArgumentException unknown) {
                    return Kind.UNKNOWN;
                }
        }
    }
}
