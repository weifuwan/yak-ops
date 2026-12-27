package io.yak.ops.dataservice.domain.exception;

/** Node-local circuit breaker is open for the target data service. */
public class DataServiceCircuitOpenException extends RuntimeException {

    public DataServiceCircuitOpenException(String message) {
        super(message);
    }
}