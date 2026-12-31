package io.yak.ops.metadata.exceptions;

public class NoSuchCatalogException extends MetadataException {

    private static final long serialVersionUID = 1L;

    public NoSuchCatalogException(String message) {
        super(message);
    }

    public NoSuchCatalogException(String message, Throwable cause) {
        super(message, cause);
    }
}
