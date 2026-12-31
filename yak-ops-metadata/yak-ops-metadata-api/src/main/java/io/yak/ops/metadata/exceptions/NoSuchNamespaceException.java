package io.yak.ops.metadata.exceptions;

public class NoSuchNamespaceException extends MetadataException {

    private static final long serialVersionUID = 1L;

    public NoSuchNamespaceException(String message) {
        super(message);
    }

    public NoSuchNamespaceException(String message, Throwable cause) {
        super(message, cause);
    }
}
