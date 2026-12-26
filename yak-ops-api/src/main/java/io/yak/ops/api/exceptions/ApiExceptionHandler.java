package io.yak.ops.api.exceptions;

import io.yak.ops.api.enums.Status;
import io.yak.ops.api.utils.Result;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.HandlerMethod;

import lombok.extern.slf4j.Slf4j;

/**
 * Exception Handler
 */
@RestControllerAdvice
@ResponseBody
@Slf4j
public class ApiExceptionHandler {

    @ExceptionHandler(ServiceException.class)
    public ResponseEntity<Result<Object>> exceptionHandler(ServiceException e, HandlerMethod hm) {
        log.error("{} Meet a ServiceException: {}", hm.getShortLogMessage(), e.getMessage());
        return ResponseEntity.status(resolveResponseStatus(hm))
                .body(new Result<>(e.getCode(), e.getMessage()));
    }

    @ExceptionHandler(DataServiceNotFoundException.class)
    public ResponseEntity<Result<Object>> dataServiceNotFoundExceptionHandler(
                                                                              DataServiceNotFoundException e,
                                                                              HandlerMethod hm) {
        log.warn("{} Data service not found: {}", hm.getShortLogMessage(), e.getMessage());
        return ResponseEntity.status(resolveResponseStatus(hm))
                .body(new Result<>(Status.DATA_SERVICE_NOT_FOUND.getCode(), e.getMessage()));
    }

    /**
     * Converts argument validation failures from independent business modules
     * into the platform's standard request-parameter response while preserving the original message.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result<Object>> argumentExceptionHandler(IllegalArgumentException e, HandlerMethod hm) {
        log.warn("{} Invalid request: {}", hm.getShortLogMessage(), e.getMessage());
        return ResponseEntity.status(resolveResponseStatus(hm))
                .body(new Result<>(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), e.getMessage()));
    }

    @ExceptionHandler(Throwable.class)
    public ResponseEntity<Result<Object>> exceptionHandler(Throwable e, HandlerMethod hm) {
        ApiException ce = hm.getMethodAnnotation(ApiException.class);
        log.error("Meet an unknown exception: ", e);
        Result<Object> body;
        if (ce == null) {
            body = Result.errorWithArgs(Status.INTERNAL_SERVER_ERROR_ARGS, e.getMessage());
        } else {
            Status st = ce.value();
            body = new Result<>(st.getCode(), st.getMsg() + ":" + e.getMessage());
        }
        return ResponseEntity.status(resolveResponseStatus(hm)).body(body);
    }

    /**
     * Honour the {@link ResponseStatus} declared on the controller method so that error responses
     * keep the same HTTP status code as success responses on the same endpoint. Falls back to 200
     * OK when the handler method does not declare one.
     */
    private static HttpStatus resolveResponseStatus(HandlerMethod hm) {
        ResponseStatus status = hm.getMethodAnnotation(ResponseStatus.class);
        if (status == null) {
            status = hm.getBeanType().getAnnotation(ResponseStatus.class);
        }
        return status == null ? HttpStatus.OK : status.value();
    }
}
