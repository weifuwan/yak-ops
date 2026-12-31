package io.yak.ops.datasource2.exceptions;

public class DataSourceAlreadyExistsException extends DataSourceException {

    private static final long serialVersionUID = 1L;

    public DataSourceAlreadyExistsException(String message) {
        super(message);
    }

    public DataSourceAlreadyExistsException(String message, Throwable cause) {
        super(message, cause);
    }
}
