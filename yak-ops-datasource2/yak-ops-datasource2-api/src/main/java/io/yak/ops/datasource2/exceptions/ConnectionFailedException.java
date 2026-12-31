package io.yak.ops.datasource2.exceptions;

public class ConnectionFailedException extends DataSourceException {

    private static final long serialVersionUID = 1L;

    public ConnectionFailedException(String message) {
        super(message);
    }

    public ConnectionFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
