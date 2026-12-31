package io.yak.ops.metadata.exceptions;

public class NoSuchTableException extends MetadataException {

    private static final long serialVersionUID = 1L;

    public NoSuchTableException(String message) {
        super(message);
    }

    public NoSuchTableException(String message, Throwable cause) {
        super(message, cause);
    }
}
