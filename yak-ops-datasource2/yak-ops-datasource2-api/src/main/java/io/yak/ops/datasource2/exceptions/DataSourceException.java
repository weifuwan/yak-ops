package io.yak.ops.datasource2.exceptions;

public class DataSourceException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DataSourceException(String message) {
        super(message);
    }

    public DataSourceException(String message, Throwable cause) {
        super(message, cause);
    }
}
