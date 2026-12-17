package com.selassies.table.web;

import com.selassies.table.dto.ApiError;
import com.selassies.table.dto.ErrorCode;
import com.selassies.table.exception.IdempotencyKeyReusedException;
import com.selassies.table.exception.InvalidFieldException;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.PartyTooLargeException;
import com.selassies.table.exception.SlotUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// Turns exceptions into the one ApiError shape. Framework errors not listed here (405, 415, ...)
// keep Spring's default handling on purpose: a catch-all would turn them into 500s.
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final String INVALID_REQUEST = "Invalid request";

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> notFound(NotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, ex.getMessage(), Map.of());
    }

    // 409: the request is valid, but it conflicts with the current state of the table's bookings.
    @ExceptionHandler(SlotUnavailableException.class)
    public ResponseEntity<ApiError> slotUnavailable(SlotUnavailableException ex) {
        return build(HttpStatus.CONFLICT, ErrorCode.SLOT_UNAVAILABLE, ex.getMessage(), Map.of());
    }

    // 422: the request is well-formed, but it can't be honoured as asked. Kept separate from 409 so that
    // 409 always means exactly one thing: the slot is taken.
    @ExceptionHandler(IdempotencyKeyReusedException.class)
    public ResponseEntity<ApiError> idempotencyKeyReused(IdempotencyKeyReusedException ex) {
        return build(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCode.IDEMPOTENCY_KEY_REUSED, ex.getMessage(), Map.of());
    }

    @ExceptionHandler(PartyTooLargeException.class)
    public ResponseEntity<ApiError> partyTooLarge(PartyTooLargeException ex) {
        return build(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCode.PARTY_TOO_LARGE, ex.getMessage(),
                Map.of("partySize", "must not exceed the table's " + ex.getSeats() + " seats"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> invalid(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(f -> fields.put(f.getField(), f.getDefaultMessage()));
        return build(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED, INVALID_REQUEST, fields);
    }

    // A rule the service checks itself, e.g. a booking time that has already passed.
    @ExceptionHandler(InvalidFieldException.class)
    public ResponseEntity<ApiError> invalidField(InvalidFieldException ex) {
        return build(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED, INVALID_REQUEST,
                Map.of(ex.getField(), ex.getMessage()));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiError> missingHeader(MissingRequestHeaderException ex) {
        return build(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED, INVALID_REQUEST,
                Map.of(ex.getHeaderName(), "is required"));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> missingParameter(MissingServletRequestParameterException ex) {
        return build(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED, INVALID_REQUEST,
                Map.of(ex.getParameterName(), "is required"));
    }

    // Bean Validation on individual parameters (e.g. @Min on a query parameter), as opposed to a body object.
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiError> invalidParameters(HandlerMethodValidationException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(result -> result.getResolvableErrors().forEach(error ->
                fields.putIfAbsent(result.getMethodParameter().getParameterName(), error.getDefaultMessage())));
        return build(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED, INVALID_REQUEST, fields);
    }

    // The body could not become the request DTO. Bean Validation never ran, so we report it ourselves:
    // a value of the wrong type is a field error; anything else (no body, broken JSON) is not.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> unreadable(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            return build(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED, INVALID_REQUEST,
                    Map.of(fieldPath(mismatch), expected(mismatch.getTargetType())));
        }
        return build(HttpStatus.BAD_REQUEST, ErrorCode.MALFORMED_REQUEST,
                "Request body is missing or is not a valid JSON object", Map.of());
    }

    // A path variable or query parameter could not be converted, e.g. /api/reservations/abc.
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> typeMismatch(MethodArgumentTypeMismatchException ex) {
        return build(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED, INVALID_REQUEST,
                Map.of(ex.getName(), expected(ex.getRequiredType())));
    }

    private static String fieldPath(JacksonException ex) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference ref : ex.getPath()) {
            if (ref.getPropertyName() != null) {
                path.append(path.isEmpty() ? "" : ".").append(ref.getPropertyName());
            } else {
                path.append('[').append(ref.getIndex()).append(']');
            }
        }
        return path.toString();
    }

    // Describes the expected format without echoing internal type names back to the client.
    private static String expected(Class<?> type) {
        if (type == LocalDate.class) return "must be a date in yyyy-MM-dd format";
        if (type == LocalTime.class) return "must be a time in HH:mm format";
        if (type == UUID.class) return "must be a UUID";
        if (type == int.class || type == Integer.class || type == long.class || type == Long.class) {
            return "must be a whole number";
        }
        return "has an invalid value";
    }

    private ResponseEntity<ApiError> build(HttpStatus status, ErrorCode code, String message, Map<String, String> fields) {
        return ResponseEntity.status(status)
                .body(new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), code, message, fields));
    }
}
