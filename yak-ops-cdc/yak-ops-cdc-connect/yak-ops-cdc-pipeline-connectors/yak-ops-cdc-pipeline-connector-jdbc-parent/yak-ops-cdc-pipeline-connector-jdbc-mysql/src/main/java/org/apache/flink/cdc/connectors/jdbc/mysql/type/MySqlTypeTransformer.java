package org.apache.flink.cdc.connectors.jdbc.mysql.type;

import org.apache.flink.cdc.common.types.BigIntType;
import org.apache.flink.cdc.common.types.BinaryType;
import org.apache.flink.cdc.common.types.BooleanType;
import org.apache.flink.cdc.common.types.CharType;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypeDefaultVisitor;
import org.apache.flink.cdc.common.types.DateType;
import org.apache.flink.cdc.common.types.DecimalType;
import org.apache.flink.cdc.common.types.DoubleType;
import org.apache.flink.cdc.common.types.FloatType;
import org.apache.flink.cdc.common.types.IntType;
import org.apache.flink.cdc.common.types.LocalZonedTimestampType;
import org.apache.flink.cdc.common.types.SmallIntType;
import org.apache.flink.cdc.common.types.TimeType;
import org.apache.flink.cdc.common.types.TimestampType;
import org.apache.flink.cdc.common.types.TinyIntType;
import org.apache.flink.cdc.common.types.VarBinaryType;
import org.apache.flink.cdc.common.types.VarCharType;
import org.apache.flink.cdc.common.types.ZonedTimestampType;

import com.mysql.cj.MysqlType;

/** Maps CDC logical types to MySQL column type names. */
public final class MySqlTypeTransformer extends DataTypeDefaultVisitor<String> {

    private static final int MAX_VARCHAR_LENGTH = (1 << 16) - 1;
    private static final int MAX_MEDIUM_LENGTH = 1 << 24;
    private static final int MAX_LONG_LENGTH = Integer.MAX_VALUE;

    @Override
    public String visit(CharType type) {
        return String.format("CHAR(%d)", type.getLength());
    }

    @Override
    public String visit(VarCharType type) {
        int length = type.getLength();
        if (length < MAX_VARCHAR_LENGTH) {
            return String.format("VARCHAR(%d)", length);
        }
        if (length < MAX_MEDIUM_LENGTH) {
            return MysqlType.MEDIUMTEXT.name();
        }
        if (length < MAX_LONG_LENGTH) {
            return MysqlType.LONGTEXT.name();
        }
        return MysqlType.TEXT.name();
    }

    @Override
    public String visit(BooleanType type) {
        return "TINYINT(1)";
    }

    @Override
    public String visit(DecimalType type) {
        return String.format("DECIMAL(%d,%d)", type.getPrecision(), type.getScale());
    }

    @Override
    public String visit(TinyIntType type) {
        return MysqlType.TINYINT.name();
    }

    @Override
    public String visit(SmallIntType type) {
        return MysqlType.SMALLINT.name();
    }

    @Override
    public String visit(IntType type) {
        return MysqlType.INT.name();
    }

    @Override
    public String visit(BigIntType type) {
        return MysqlType.BIGINT.name();
    }

    @Override
    public String visit(FloatType type) {
        return MysqlType.FLOAT.name();
    }

    @Override
    public String visit(DoubleType type) {
        return MysqlType.DOUBLE.name();
    }

    @Override
    public String visit(BinaryType type) {
        return String.format("BINARY(%d)", type.getLength());
    }

    @Override
    public String visit(VarBinaryType type) {
        int length = type.getLength();
        if (length <= MAX_VARCHAR_LENGTH) {
            return String.format("VARBINARY(%d)", length);
        }
        if (length < MAX_MEDIUM_LENGTH) {
            return MysqlType.MEDIUMBLOB.name();
        }
        return MysqlType.LONGBLOB.name();
    }

    @Override
    public String visit(DateType type) {
        return MysqlType.DATE.name();
    }

    @Override
    public String visit(TimeType type) {
        return type.getPrecision() > 0
                ? String.format("TIME(%d)", type.getPrecision())
                : "TIME";
    }

    @Override
    public String visit(TimestampType type) {
        return type.getPrecision() > 0
                ? String.format("DATETIME(%d)", type.getPrecision())
                : "DATETIME";
    }

    @Override
    public String visit(LocalZonedTimestampType type) {
        return type.getPrecision() > 0
                ? String.format("TIMESTAMP(%d)", type.getPrecision())
                : "TIMESTAMP";
    }

    @Override
    public String visit(ZonedTimestampType type) {
        // MySQL has no offset-preserving timestamp type; TIMESTAMP stores the instant.
        return type.getPrecision() > 0
                ? String.format("TIMESTAMP(%d)", type.getPrecision())
                : "TIMESTAMP";
    }

    @Override
    protected String defaultMethod(DataType dataType) {
        throw new UnsupportedOperationException("Unsupported CDC data type " + dataType);
    }
}
