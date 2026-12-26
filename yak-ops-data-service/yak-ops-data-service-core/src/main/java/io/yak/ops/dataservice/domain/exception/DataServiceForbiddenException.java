package io.yak.ops.dataservice.domain.exception;

/** Request was rejected by IP access policy or source admission checks. */
public class DataServiceForbiddenException extends RuntimeException {

    public DataServiceForbiddenException(String message) {
        super(message);
    }
}