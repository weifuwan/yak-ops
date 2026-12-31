package io.yak.ops.datasource2.provider.mysql;

import io.yak.ops.datasource2.provider.jdbc.converter.JdbcTypeConverter;
import io.yak.ops.meta.api.rel.Type.Kind;

public final class MySQLTypeConverter extends JdbcTypeConverter {

    @Override
    protected Kind kindOf(String name) {
        switch (name) {
            case "TINYTEXT":
            case "TEXT":
            case "MEDIUMTEXT":
            case "LONGTEXT":
                return Kind.STRING;
            case "TINYBLOB":
            case "BLOB":
            case "MEDIUMBLOB":
            case "LONGBLOB":
                return Kind.VARBINARY;
            default:
                return super.kindOf(name);
        }
    }
}
