package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.exception.AuthenticationException;
import com.moksh.walletwizzard.exception.DuplicateReferenceException;
import com.moksh.walletwizzard.exception.InvalidInputException;
import com.moksh.walletwizzard.exception.ResourceNotFoundException;
import com.moksh.walletwizzard.exception.UnbalancedEntryException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    // e.g. the AI assistant: 503 when it isn't set up, 429 at the daily limit, 502 when the AI service fails.
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ProblemDetail handleStatus(org.springframework.web.server.ResponseStatusException ex) {
        return ProblemDetail.forStatusAndDetail(ex.getStatusCode(), ex.getReason() != null ? ex.getReason() : ex.getMessage());
    }

    /** A Pro feature on the Free plan: 402, with which feature, so the app can show its upgrade screen. */
    @ExceptionHandler(com.moksh.walletwizzard.account.AccountBlockedException.class)
    public org.springframework.http.ResponseEntity<ProblemDetail> handleBlocked(com.moksh.walletwizzard.account.AccountBlockedException ex) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        p.setProperty("blocked", true);
        return org.springframework.http.ResponseEntity.status(HttpStatus.FORBIDDEN)
                .header(com.moksh.walletwizzard.account.AccountBlockedException.HEADER, "true").body(p);
    }

    @ExceptionHandler(com.moksh.walletwizzard.plan.ProRequiredException.class)
    public ProblemDetail handleProRequired(com.moksh.walletwizzard.plan.ProRequiredException ex) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.PAYMENT_REQUIRED, ex.getMessage());
        p.setProperty("feature", ex.feature());
        return p;
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleUnauthorized(AuthenticationException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    // 401 with body for expired/invalid JWT (Spring Security throws this)
    @ExceptionHandler(InvalidBearerTokenException.class)
    public ProblemDetail handleInvalidToken(InvalidBearerTokenException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Token is invalid or expired — please log in again.");
    }

    @ExceptionHandler({InvalidInputException.class, IllegalArgumentException.class, IllegalStateException.class})
    public ProblemDetail handleBadRequest(RuntimeException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(DuplicateReferenceException.class)
    public ProblemDetail handleDuplicate(DuplicateReferenceException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(UnbalancedEntryException.class)
    public ProblemDetail handleUnbalanced(UnbalancedEntryException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
    }

    // Structured field errors — returns errors:[{field, message}] in the ProblemDetail properties
    /** An outside service (e.g. mfapi.in for mutual fund data) timed out or refused the connection. */
    @ExceptionHandler(org.springframework.web.client.ResourceAccessException.class)
    public ProblemDetail handleUpstreamTimeout(org.springframework.web.client.ResourceAccessException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Mutual fund data didn't respond in time. Try a more specific fund name, or retry in a moment.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(), "message", e.getDefaultMessage()))
                .toList();
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed");
        pd.setProperty("errors", errors);
        return pd;
    }
}
