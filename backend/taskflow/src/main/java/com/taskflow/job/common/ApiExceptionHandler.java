package com.taskflow.job.common;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Returns a consistent RFC 9457 problem body without leaking implementation details. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ProblemDetail handleApiException(ApiException exception, WebRequest request) {
        return createProblem(exception.getStatus(), exception.getMessage(), exception.getCode(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException exception, WebRequest request) {
        var problem = createProblem(HttpStatus.BAD_REQUEST, "Request validation failed", "VALIDATION_ERROR", request);
        var errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldValidationError(error.getField(), error.getDefaultMessage()))
                .toList();
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableRequest(WebRequest request) {
        return createProblem(HttpStatus.BAD_REQUEST, "Request body is invalid", "INVALID_REQUEST", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleInvalidParameter(WebRequest request) {
        return createProblem(HttpStatus.BAD_REQUEST, "A request parameter has an invalid value", "INVALID_PARAMETER", request);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ProblemDetail handleNotFound(WebRequest request) {
        return createProblem(HttpStatus.NOT_FOUND, "The requested resource was not found", "NOT_FOUND", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ProblemDetail handleMethodNotAllowed(WebRequest request) {
        return createProblem(HttpStatus.METHOD_NOT_ALLOWED, "The request method is not supported", "METHOD_NOT_ALLOWED", request);
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception exception, WebRequest request) {
        var requestId = request instanceof ServletWebRequest servletRequest
                ? servletRequest.getRequest().getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE)
                : null;
        LOGGER.error("Unhandled request failure (requestId={})", requestId, exception);
        return createProblem(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", "INTERNAL_ERROR", request);
    }

    private ProblemDetail createProblem(HttpStatus status, String message, String code, WebRequest request) {
        var problem = ProblemDetail.forStatusAndDetail(status, message);
        problem.setType(URI.create("https://taskflow.local/problems/" + code.toLowerCase().replace('_', '-')));
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code);
        problem.setProperty("timestamp", Instant.now());
        if (request instanceof ServletWebRequest servletRequest) {
            var httpRequest = servletRequest.getRequest();
            problem.setProperty("path", httpRequest.getRequestURI());
            var requestId = httpRequest.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
            problem.setProperty("correlationId", requestId == null ? UUID.randomUUID().toString() : requestId);
        }
        return problem;
    }

    private record FieldValidationError(String field, String message) {
    }
}
