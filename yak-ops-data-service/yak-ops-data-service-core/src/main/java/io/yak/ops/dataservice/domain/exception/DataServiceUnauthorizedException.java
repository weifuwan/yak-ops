package io.yak.ops.dataservice.domain.exception;

/** Missing, expired, disabled or unauthorized public API credential. */
public class DataServiceUnauthorizedException extends RuntimeException {

    public DataServiceUnauthorizedException(String message) {
        super(message);
    }
}