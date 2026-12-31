package io.yak.ops.datasource2.exceptions;

public class NoSuchDataSourceException extends DataSourceException {

    private static final long serialVersionUID = 1L;

    public NoSuchDataSourceException(String message) {
        super(message);
    }

    public NoSuchDataSourceException(String message, Throwable cause) {
        super(message, cause);
    }
}
