package io.yak.ops.meta.api.rel;

import lombok.Value;

/** 统一类型与源端声明同时保留，未提供的精度、标度、长度用 null 表示。 */
@Value
public class Type {

    Kind kind;
    String nativeType;
    Integer precision;
    Integer scale;
    Long length;

    public enum Kind {
        BOOLEAN, TINYINT, SMALLINT, MEDIUMINT, INT, BIGINT, LARGEINT, FLOAT, DOUBLE, DECIMAL,
        CHAR, VARCHAR, STRING, BINARY, VARBINARY, BIT, DATE, TIME, DATETIME, TIMESTAMP, YEAR,
        JSON, ARRAY, MAP, STRUCT, BITMAP, HLL, QUANTILE_STATE, VARIANT, ENUM, SET, UNKNOWN
    }
}
