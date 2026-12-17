package org.apache.flink.cdc.connectors.jdbc.mysql.converter;

/** Result of converting a source default expression to a MySQL default expression. */
public final class DefaultValueResult {

    public enum Status {
        SUPPORTED,
        UNSUPPORTED,
        INVALID
    }

    public enum Type {
        STRING,
        INTEGER,
        DECIMAL,
        BOOLEAN,
        NULL,
        TEMPORAL,
        FUNCTION,
        UNKNOWN
    }

    private final Status status;
    private final Type type;
    private final String originalExpression;
    private final String expression;
    private final String reason;

    private DefaultValueResult(
            Status status, Type type, String originalExpression, String expression, String reason) {
        this.status = status;
        this.type = type;
        this.originalExpression = originalExpression;
        this.expression = expression;
        this.reason = reason;
    }

    public static DefaultValueResult supported(
            Type type, String originalExpression, String expression) {
        return new DefaultValueResult(Status.SUPPORTED, type, originalExpression, expression, null);
    }

    public static DefaultValueResult unsupported(
            Type type, String originalExpression, String reason) {
        return new DefaultValueResult(Status.UNSUPPORTED, type, originalExpression, null, reason);
    }

    public static DefaultValueResult invalid(String originalExpression, String reason) {
        return new DefaultValueResult(Status.INVALID, Type.UNKNOWN, originalExpression, null, reason);
    }

    public Status getStatus() {
        return status;
    }

    public Type getType() {
        return type;
    }

    public String getOriginalExpression() {
        return originalExpression;
    }

    public String getExpression() {
        return expression;
    }

    public String getReason() {
        return reason;
    }
}
