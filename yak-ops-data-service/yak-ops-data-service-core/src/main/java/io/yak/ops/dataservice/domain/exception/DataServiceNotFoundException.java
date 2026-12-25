package io.yak.ops.dataservice.domain.exception;

/** Service or resource is not visible in the current project/runtime scope. */
public class DataServiceNotFoundException extends IllegalArgumentException {

    public DataServiceNotFoundException(String message) {
        super(message);
    }
}