package com.ecommerce.backend.exception;

import com.ecommerce.backend.dto.ErrorResponse;
import com.ecommerce.backend.dto.ErrorResponse.FieldViolation;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler
    ResponseEntity<Object> handleNotFound(ResourceNotFoundException ex, WebRequest request) {
        return respond(HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND, ex.getMessage(), request);
    }

    @ExceptionHandler
    ResponseEntity<Object> handleConflict(ConflictException ex, WebRequest request) {
        return respond(HttpStatus.CONFLICT, ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler
    ResponseEntity<Object> handleInvalidRequest(InvalidRequestException ex, WebRequest request) {
        return respond(HttpStatus.BAD_REQUEST, ex.getCode(), ex.getMessage(), request);
    }

    /**
     * Reached when a concurrent request invalidates a check already made by a service, for example
     * a product added to a cart while it is being deleted. The constraint itself is only logged.
     */
    @ExceptionHandler
    ResponseEntity<Object> handleDataConflict(DataIntegrityViolationException ex, WebRequest request) {
        log.warn("Database constraint violation on {}", pathOf(request), ex);
        return respond(HttpStatus.CONFLICT, ErrorCode.DATA_CONFLICT,
                "The request conflicts with the current state of the data", request);
    }

    @ExceptionHandler
    ResponseEntity<Object> handleConcurrencyFailure(ConcurrencyFailureException ex, WebRequest request) {
        log.warn("Concurrent modification on {}", pathOf(request), ex);
        return respond(HttpStatus.CONFLICT, ErrorCode.CONCURRENT_MODIFICATION,
                "The resource is being modified by another request, please retry", request);
    }

    @ExceptionHandler
    ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        log.error("Unexpected error on {}", pathOf(request), ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                "An unexpected error occurred", request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldViolation> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::toViolation)
                .sorted(Comparator.comparing(FieldViolation::field).thenComparing(FieldViolation::message))
                .toList();
        ErrorResponse body = errorBody(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                "Request validation failed", request, violations);
        return ResponseEntity.badRequest().body(body);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.MALFORMED_REQUEST,
                "Request body is missing, malformed or contains invalid values", request);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String parameter = ex instanceof MethodArgumentTypeMismatchException mismatch
                ? mismatch.getName()
                : ex.getPropertyName();
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_PARAMETER,
                "Parameter '%s' has an invalid value".formatted(parameter), request);
    }

    /**
     * Gives the remaining Spring MVC errors (unknown path, unsupported method or media type...)
     * the same body as every other error while keeping their status and headers.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body,
            HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        HttpStatus status = HttpStatus.valueOf(statusCode.value());
        if (status.is5xxServerError()) {
            return handleUnexpected(ex, request);
        }
        ErrorCode code = status == HttpStatus.NOT_FOUND ? ErrorCode.RESOURCE_NOT_FOUND : ErrorCode.REQUEST_REJECTED;
        return new ResponseEntity<>(
                errorBody(status, code, status.getReasonPhrase(), request, List.of()), headers, status);
    }

    private static FieldViolation toViolation(FieldError error) {
        // The default message of a binding failure names internal Java types.
        String message = error.isBindingFailure() ? "has an invalid value" : error.getDefaultMessage();
        return new FieldViolation(error.getField(), message);
    }

    private static ResponseEntity<Object> respond(HttpStatus status, ErrorCode code, String message,
            WebRequest request) {
        return ResponseEntity.status(status).body(errorBody(status, code, message, request, List.of()));
    }

    private static ErrorResponse errorBody(HttpStatus status, ErrorCode code, String message,
            WebRequest request, List<FieldViolation> violations) {
        return new ErrorResponse(Instant.now(), status.value(), code, message, pathOf(request), violations);
    }

    private static String pathOf(WebRequest request) {
        return ((ServletWebRequest) request).getRequest().getRequestURI();
    }
}
