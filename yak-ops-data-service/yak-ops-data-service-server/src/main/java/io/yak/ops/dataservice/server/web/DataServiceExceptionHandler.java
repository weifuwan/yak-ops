package io.yak.ops.dataservice.server.web;

import io.yak.ops.api.utils.Result;
import io.yak.ops.dataservice.domain.exception.DataServiceCircuitOpenException;
import io.yak.ops.dataservice.domain.exception.DataServiceCoordinationException;
import io.yak.ops.dataservice.domain.exception.DataServiceForbiddenException;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.domain.exception.DataServiceRateLimitException;
import io.yak.ops.dataservice.domain.exception.DataServiceUnauthorizedException;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "io.yak.ops.dataservice.server.controller")
public class DataServiceExceptionHandler {

    @ExceptionHandler(DataServiceNotFoundException.class)
    public ResponseEntity<Result<Object>> notFound(DataServiceNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, 404, exception.getMessage());
    }

    @ExceptionHandler(DataServiceUnauthorizedException.class)
    public ResponseEntity<Result<Object>> unauthorized(DataServiceUnauthorizedException exception) {
        return response(HttpStatus.UNAUTHORIZED, 401, exception.getMessage());
    }

    @ExceptionHandler(DataServiceForbiddenException.class)
    public ResponseEntity<Result<Object>> forbidden(DataServiceForbiddenException exception) {
        return response(HttpStatus.FORBIDDEN, 403, exception.getMessage());
    }

    @ExceptionHandler(DataServiceRateLimitException.class)
    public ResponseEntity<Result<Object>> rateLimited(DataServiceRateLimitException exception) {
        return response(HttpStatus.TOO_MANY_REQUESTS, 429, exception.getMessage());
    }

    @ExceptionHandler(DataServiceCircuitOpenException.class)
    public ResponseEntity<Result<Object>> circuitOpen(DataServiceCircuitOpenException exception) {
        return response(HttpStatus.SERVICE_UNAVAILABLE, 503, exception.getMessage());
    }

    @ExceptionHandler(DataServiceCoordinationException.class)
    public ResponseEntity<Result<Object>> coordination(DataServiceCoordinationException exception) {
        log.warn("Data Service coordination failure: {}", exception.getMessage());
        return response(HttpStatus.SERVICE_UNAVAILABLE, 503, "数据服务暂不可用，请稍后重试");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result<Object>> badRequest(IllegalArgumentException exception) {
        return response(HttpStatus.BAD_REQUEST, 10001, exception.getMessage());
    }

    @ExceptionHandler(Throwable.class)
    public ResponseEntity<Result<Object>> error(Throwable exception) {
        log.error("Data Service invocation failed", exception);
        return response(HttpStatus.INTERNAL_SERVER_ERROR, 500, "数据服务调用失败");
    }

    private ResponseEntity<Result<Object>> response(HttpStatus status, int code, String message) {
        return ResponseEntity.status(status).body(new Result<Object>(code, message));
    }
}
