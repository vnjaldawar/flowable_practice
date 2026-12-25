package com.example.flowablepractice.web;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice(basePackages = "com.example.flowablepractice.web")
public class ApiExceptionHandler {

    @ExceptionHandler(FlowableObjectNotFoundException.class)
    public ResponseEntity<Map<String, String>> notFound(FlowableObjectNotFoundException exception) {
        return error(HttpStatus.NOT_FOUND, exception);
    }

    @ExceptionHandler({FlowableIllegalArgumentException.class, IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, String>> badRequest(RuntimeException exception) {
        return error(HttpStatus.BAD_REQUEST, exception);
    }

    @ExceptionHandler(FlowableException.class)
    public ResponseEntity<Map<String, String>> flowable(FlowableException exception) {
        return error(HttpStatus.CONFLICT, exception);
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, Exception exception) {
        return ResponseEntity.status(status).body(Map.of("error", exception.getClass().getSimpleName(),
                "message", String.valueOf(exception.getMessage())));
    }
}
