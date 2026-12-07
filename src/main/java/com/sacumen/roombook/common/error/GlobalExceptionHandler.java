package com.sacumen.roombook.common.error;

import com.sacumen.roombook.config.SecurityConfig;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * The application's single error handler. Spring MVC's built-in exceptions (validation, malformed
 * JSON, type mismatch...) are handled by {@link ResponseEntityExceptionHandler}; domain exceptions
 * are mapped here. Every error body is an RFC 9457 {@link ProblemDetail}.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    // Named "log" because ResponseEntityExceptionHandler already has a protected "logger" field.
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Exclusion constraint from V3__booking_no_overlap.sql. */
    private static final String BOOKING_NO_OVERLAP = "booking_no_overlap";

    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Resource not found", ex.getMessage());
    }

    @ExceptionHandler(BookingConflictException.class)
    public ProblemDetail handleConflict(BookingConflictException ex) {
        return problem(HttpStatus.CONFLICT, "Conflict", ex.getMessage());
    }

    @ExceptionHandler(BookingRuleViolationException.class)
    public ProblemDetail handleRuleViolation(BookingRuleViolationException ex) {
        return problem(HttpStatus.BAD_REQUEST, "Booking rule violated", ex.getMessage());
    }

    @ExceptionHandler(InvalidSortException.class)
    public ProblemDetail handleInvalidSort(InvalidSortException ex) {
        return problem(HttpStatus.BAD_REQUEST, "Invalid sort", ex.getMessage());
    }

    /**
     * The database's booking_no_overlap exclusion constraint (V3) rejected an insert: another CONFIRMED
     * booking for the room overlaps. Any other integrity violation is unexpected and goes to the 500 fallback.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        if (isViolationOf(ex, BOOKING_NO_OVERLAP)) {
            return problem(HttpStatus.CONFLICT, "Conflict", "Room already booked for this time");
        }
        return handleUnexpected(ex);
    }

    /**
     * Could not get the room row lock in time (lock timeout on findByIdForUpdate) or lost a deadlock.
     * CannotAcquireLockException is a subclass, so it is handled here too. Safe for the client to retry.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ProblemDetail handleLockFailure(PessimisticLockingFailureException ex) {
        return problem(HttpStatus.CONFLICT, "Conflict", "Room is busy, please retry");
    }

    /**
     * Whether the exception was caused by the named database constraint. Uses the name Hibernate extracts when
     * it has one; Hibernate does not extract it for PostgreSQL exclusion violations (SQLState 23P01), so it
     * falls back to PostgreSQL's own error text: violates exclusion constraint "booking_no_overlap".
     */
    private static boolean isViolationOf(Throwable ex, String constraintName) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && constraintName.equals(violation.getConstraintName())) {
                return true;
            }
            if (cause instanceof SQLException sql && sql.getMessage() != null
                    && sql.getMessage().contains("\"" + constraintName + "\"")) {
                return true;
            }
        }
        return false;
    }

    /**
     * No credentials, or wrong ones. Raised in the security filter chain and passed here by SecurityConfig.
     * The detail is the same for every cause, so a caller cannot tell an unknown user from a wrong password.
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleUnauthenticated(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"" + SecurityConfig.REALM + "\"")
                .body(problem(HttpStatus.UNAUTHORIZED, "Unauthorized",
                        "Valid credentials are required to access this resource"));
    }

    /** Logged in, but the user's role does not allow this request. */
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleForbidden(AccessDeniedException ex) {
        return problem(HttpStatus.FORBIDDEN, "Forbidden", "You do not have permission to perform this action");
    }

    /**
     * Fallback for anything not handled more specifically. The full exception is logged server-side;
     * the client gets only a generic message, never the exception text or stack trace.
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                "An unexpected error occurred. Please try again later.");
    }

    /** Bean Validation failures on a @Valid @RequestBody: 400 with one {field, message} per invalid field. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldViolation> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))
                .toList();

        ProblemDetail problem = ex.getBody();
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    /** One entry of the "errors" property in a 400 validation response. */
    public record FieldViolation(String field, String message) {}

    private ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty("timestamp", Instant.now(clock));
        return problem;
    }
}
