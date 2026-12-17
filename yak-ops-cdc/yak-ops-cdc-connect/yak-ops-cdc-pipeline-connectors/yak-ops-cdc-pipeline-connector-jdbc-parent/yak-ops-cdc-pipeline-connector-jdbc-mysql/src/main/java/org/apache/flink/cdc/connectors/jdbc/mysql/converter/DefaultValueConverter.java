package org.apache.flink.cdc.connectors.jdbc.mysql.converter;

import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypeRoot;
import org.apache.flink.cdc.common.types.LocalZonedTimestampType;
import org.apache.flink.cdc.common.types.TimestampType;
import org.apache.flink.cdc.common.types.ZonedTimestampType;

import net.sf.jsqlparser.expression.CastExpression;
import net.sf.jsqlparser.expression.DoubleValue;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.NullValue;
import net.sf.jsqlparser.expression.SignedExpression;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Converts the deliberately small, semantics-preserving subset of PostgreSQL default expressions
 * understood by the MySQL JDBC sink. Unknown expressions are never copied into generated DDL.
 */
public final class DefaultValueConverter {

    public DefaultValueResult convert(String expression, DataType dataType) {
        if (expression == null || expression.trim().isEmpty()) {
            return DefaultValueResult.supported(
                    DefaultValueResult.Type.UNKNOWN, expression, null);
        }

        String source = expression.trim();
        String normalized = source.toUpperCase(Locale.ROOT);
        try {
            if ("CURRENT_TIMESTAMP".equals(normalized)) {
                return temporal(source, currentTimestampExpression(dataType), dataType);
            }
            if ("CURRENT_TIMESTAMP(0)".equals(normalized)) {
                return temporal(source, "CURRENT_TIMESTAMP", dataType);
            }
            if (normalized.matches("CURRENT_TIMESTAMP\\s*\\([1-6]\\)")) {
                String precision =
                        normalized.substring(normalized.indexOf('(') + 1, normalized.length() - 1);
                return temporal(source, "CURRENT_TIMESTAMP(" + precision + ")", dataType);
            }
            if ("CURRENT_DATE".equals(normalized)) {
                return temporal(source, "CURRENT_DATE", dataType);
            }
            if ("TRUE".equals(normalized) || "FALSE".equals(normalized)) {
                requireRoot(dataType, DataTypeRoot.BOOLEAN);
                return DefaultValueResult.supported(
                        DefaultValueResult.Type.BOOLEAN, source, normalized);
            }
            if ("CURRENT_TIME".equals(normalized)) {
                return temporal(source, "CURRENT_TIME", dataType);
            }

            Expression parsed = CCJSqlParserUtil.parseExpression(source);
            if (parsed instanceof Function
                    && "CURRENT_TIMESTAMP".equalsIgnoreCase(((Function) parsed).getName())) {
                String precision = functionArgument((Function) parsed);
                if (precision == null) {
                    return temporal(source, currentTimestampExpression(dataType), dataType);
                }
                if (precision.length() == 1
                        && precision.charAt(0) >= '1'
                        && precision.charAt(0) <= '6') {
                    return temporal(source, "CURRENT_TIMESTAMP(" + precision + ")", dataType);
                }
                return DefaultValueResult.invalid(
                        source, "MySQL CURRENT_TIMESTAMP precision must be between 0 and 6.");
            }
            if (parsed instanceof CastExpression) {
                CastExpression cast = (CastExpression) parsed;
                if (!isCompatibleCast(cast.getColDataType().toString(), dataType.getTypeRoot())) {
                    return DefaultValueResult.invalid(
                            source,
                            "PostgreSQL cast to "
                                    + cast.getColDataType()
                                    + " is not compatible with CDC type "
                                    + dataType.getTypeRoot()
                                    + ".");
                }
                return convert(cast.getLeftExpression().toString(), dataType);
            }
            if (parsed instanceof StringValue) {
                requireRoot(
                        dataType,
                        DataTypeRoot.CHAR,
                        DataTypeRoot.VARCHAR,
                        DataTypeRoot.DATE,
                        DataTypeRoot.TIME_WITHOUT_TIME_ZONE,
                        DataTypeRoot.TIMESTAMP_WITHOUT_TIME_ZONE,
                        DataTypeRoot.TIMESTAMP_WITH_LOCAL_TIME_ZONE,
                        DataTypeRoot.TIMESTAMP_WITH_TIME_ZONE);
                String value = ((StringValue) parsed).getValue();
                return DefaultValueResult.supported(
                        DefaultValueResult.Type.STRING, source, quoteString(value));
            }
            if (parsed instanceof LongValue) {
                return numeric(
                        source, parsed.toString(), dataType, DefaultValueResult.Type.INTEGER);
            }
            if (parsed instanceof DoubleValue) {
                return numeric(
                        source, parsed.toString(), dataType, DefaultValueResult.Type.DECIMAL);
            }
            if (parsed instanceof SignedExpression) {
                SignedExpression signed = (SignedExpression) parsed;
                String sign = String.valueOf(signed.getSign());
                if (signed.getExpression() instanceof LongValue) {
                    return numeric(
                            source,
                            sign + ((LongValue) signed.getExpression()).toString(),
                            dataType,
                            DefaultValueResult.Type.INTEGER);
                }
                if (signed.getExpression() instanceof DoubleValue) {
                    return numeric(
                            source,
                            sign + signed.getExpression().toString(),
                            dataType,
                            DefaultValueResult.Type.DECIMAL);
                }
            }
            if (parsed instanceof NullValue) {
                if (!dataType.isNullable()) {
                    return DefaultValueResult.invalid(
                            source, "NULL default is not compatible with a NOT NULL column.");
                }
                return DefaultValueResult.supported(DefaultValueResult.Type.NULL, source, "NULL");
            }
            if (parsed instanceof Function) {
                Function function = (Function) parsed;
                if ("now".equalsIgnoreCase(function.getName())
                        && (function.getParameters() == null
                                || function.getParameters().getExpressions().isEmpty())) {
                    return temporal(source, currentTimestampExpression(dataType), dataType);
                }
                return DefaultValueResult.unsupported(
                        DefaultValueResult.Type.FUNCTION, source,
                        "Function " + function.getName() + " has no approved MySQL equivalent.");
            }
            return DefaultValueResult.unsupported(
                    DefaultValueResult.Type.UNKNOWN, source,
                    "Expression type " + parsed.getClass().getSimpleName()
                            + " is not in the supported default-expression whitelist.");
        } catch (IllegalArgumentException e) {
            return DefaultValueResult.invalid(source, e.getMessage());
        } catch (Exception e) {
            return DefaultValueResult.invalid(
                    source, "Cannot parse source default expression: " + e.getMessage());
        }
    }

    private String currentTimestampExpression(DataType dataType) {
        int precision = 0;
        switch (dataType.getTypeRoot()) {
            case TIMESTAMP_WITHOUT_TIME_ZONE:
                precision = ((TimestampType) dataType).getPrecision();
                break;
            case TIMESTAMP_WITH_LOCAL_TIME_ZONE:
                precision = ((LocalZonedTimestampType) dataType).getPrecision();
                break;
            case TIMESTAMP_WITH_TIME_ZONE:
                precision = ((ZonedTimestampType) dataType).getPrecision();
                break;
            default:
                break;
        }
        return precision > 0 ? "CURRENT_TIMESTAMP(" + precision + ")" : "CURRENT_TIMESTAMP";
    }

    private boolean isCompatibleCast(String castType, DataTypeRoot root) {
        String type = castType.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        switch (root) {
            case CHAR:
            case VARCHAR:
                return type.startsWith("character varying")
                        || type.startsWith("varchar")
                        || type.startsWith("character")
                        || type.startsWith("char")
                        || type.equals("text")
                        || type.equals("uuid")
                        || type.equals("json")
                        || type.equals("jsonb")
                        || type.equals("xml")
                        || type.equals("inet")
                        || type.equals("cidr")
                        || type.equals("macaddr")
                        || type.equals("macaddr8")
                        || type.equals("citext")
                        || type.equals("hstore");
            case TINYINT:
            case SMALLINT:
            case INTEGER:
            case BIGINT:
                return type.startsWith("smallint")
                        || type.startsWith("integer")
                        || type.equals("int")
                        || type.startsWith("bigint");
            case FLOAT:
                return type.equals("real") || type.startsWith("float");
            case DOUBLE:
                return type.startsWith("double precision") || type.equals("float8");
            case DECIMAL:
                return type.startsWith("numeric") || type.startsWith("decimal");
            case BOOLEAN:
                return type.equals("boolean") || type.equals("bool");
            case DATE:
                return type.equals("date");
            case TIME_WITHOUT_TIME_ZONE:
                return type.equals("time") || type.startsWith("time without time zone");
            case TIMESTAMP_WITHOUT_TIME_ZONE:
                return type.startsWith("timestamp") && !type.contains("with time zone");
            case TIMESTAMP_WITH_TIME_ZONE:
            case TIMESTAMP_WITH_LOCAL_TIME_ZONE:
                return type.startsWith("timestamp") && type.contains("with time zone")
                        || type.equals("timestamptz");
            default:
                return false;
        }
    }

    private String functionArgument(Function function) {
        if (function.getParameters() == null
                || function.getParameters().getExpressions().size() != 1) {
            return null;
        }
        return function.getParameters().getExpressions().get(0).toString();
    }

    private DefaultValueResult temporal(String source, String target, DataType dataType) {
        DataTypeRoot root = dataType.getTypeRoot();
        boolean compatible =
                ("CURRENT_DATE".equals(target) && root == DataTypeRoot.DATE)
                        || ("CURRENT_TIME".equals(target) && root == DataTypeRoot.TIME_WITHOUT_TIME_ZONE)
                        || (target.startsWith("CURRENT_TIMESTAMP")
                                && (root == DataTypeRoot.TIMESTAMP_WITHOUT_TIME_ZONE
                                        || root == DataTypeRoot.TIMESTAMP_WITH_LOCAL_TIME_ZONE
                                        || root == DataTypeRoot.TIMESTAMP_WITH_TIME_ZONE));
        if (!compatible) {
            return DefaultValueResult.invalid(
                    source, target + " is not compatible with CDC type " + root + ".");
        }
        return DefaultValueResult.supported(DefaultValueResult.Type.TEMPORAL, source, target);
    }

    private DefaultValueResult numeric(
            String source, String value, DataType dataType, DefaultValueResult.Type type) {
        DataTypeRoot root = dataType.getTypeRoot();
        if (!(root == DataTypeRoot.TINYINT || root == DataTypeRoot.SMALLINT
                || root == DataTypeRoot.INTEGER || root == DataTypeRoot.BIGINT
                || root == DataTypeRoot.FLOAT || root == DataTypeRoot.DOUBLE
                || root == DataTypeRoot.DECIMAL)) {
            return DefaultValueResult.invalid(
                    source, "Numeric default is not compatible with CDC type " + root + ".");
        }
        new BigDecimal(value);
        return DefaultValueResult.supported(type, source, value);
    }

    private void requireRoot(DataType dataType, DataTypeRoot... roots) {
        for (DataTypeRoot root : roots) {
            if (dataType.getTypeRoot() == root) {
                return;
            }
        }
        throw new IllegalArgumentException(
                "Default value is not compatible with CDC type " + dataType.getTypeRoot() + ".");
    }

    private String quoteString(String value) {
        return "'" + value.replace("'", "''") + "'";
    }
}
