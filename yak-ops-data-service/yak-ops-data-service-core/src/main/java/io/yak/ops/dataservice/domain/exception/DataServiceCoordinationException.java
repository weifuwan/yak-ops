package io.yak.ops.dataservice.domain.exception;

/** Shared coordination storage (rate limit / registry / data service server RPC) is unavailable. */
public class DataServiceCoordinationException extends RuntimeException {

    public DataServiceCoordinationException(String message) {
        super(message);
    }

    public DataServiceCoordinationException(String message, Throwable cause) {
        super(message, cause);
    }
}