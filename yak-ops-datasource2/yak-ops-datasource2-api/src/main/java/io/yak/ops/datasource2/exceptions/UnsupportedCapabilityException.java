package io.yak.ops.datasource2.exceptions;

public class UnsupportedCapabilityException extends DataSourceException {

    private static final long serialVersionUID = 1L;

    public UnsupportedCapabilityException(String message) {
        super(message);
    }

    public UnsupportedCapabilityException(String message, Throwable cause) {
        super(message, cause);
    }
}
