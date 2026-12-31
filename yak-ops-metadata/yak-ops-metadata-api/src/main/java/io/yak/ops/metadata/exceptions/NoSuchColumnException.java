package io.yak.ops.metadata.exceptions;

public class NoSuchColumnException extends MetadataException {

    private static final long serialVersionUID = 1L;

    public NoSuchColumnException(String message) {
        super(message);
    }

    public NoSuchColumnException(String message, Throwable cause) {
        super(message, cause);
    }
}
