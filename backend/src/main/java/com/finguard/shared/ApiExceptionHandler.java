package com.finguard.shared;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns every error into Problem Details with a stable code, without internal details. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** PostgreSQL error code "character_not_in_repertoire". */
    private static final String INVALID_CHARACTER = "22021";

    @ExceptionHandler
    ProblemDetail handleNotLoggedIn(AuthenticationException e) {
        return ApiException.problem(HttpStatus.UNAUTHORIZED, "NOT_LOGGED_IN", "Log in to continue.");
    }

    @ExceptionHandler
    ProblemDetail handleAccessDenied(AccessDeniedException e) {
        if (e instanceof CsrfException) {
            return ApiException.problem(HttpStatus.FORBIDDEN, "CSRF_TOKEN_INVALID",
                    "The security token is missing or out of date. Reload the page and try again.");
        }
        return ApiException.problem(HttpStatus.FORBIDDEN, "FORBIDDEN", "You are not allowed to do this.");
    }

    @ExceptionHandler
    ProblemDetail handleDatabaseError(DataAccessException e) {
        // PostgreSQL text cannot contain the invisible character U+0000. That is wrong input, not a fault.
        if (e.getRootCause() instanceof SQLException cause && INVALID_CHARACTER.equals(cause.getSQLState())) {
            return ApiException.problem(HttpStatus.BAD_REQUEST, "INVALID_CHARACTER",
                    "The text contains a character that cannot be saved. Type it again instead of pasting it.");
        }
        return handleUnexpected(e);
    }

    @ExceptionHandler
    ProblemDetail handleUnexpected(Exception e) {
        log.error("Unexpected error", e);
        return ApiException.problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Something went wrong. Try again later.");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // Field names and messages only: the rejected value could be a password.
        var errors = new LinkedHashMap<String, String>();
        e.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        var problem = ApiException.problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                ApiException.VALIDATION_DETAIL);
        problem.setProperty("errors", errors);
        return handleExceptionInternal(e, problem, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleExceptionInternal(e, ApiException.problem(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE",
                "The file is larger than 1 MB. Split it into smaller files."), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(Object body, HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {
        if (body instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            var known = HttpStatus.resolve(status.value());
            problem.setProperty("code", known == null ? "ERROR" : known.name());
        }
        return super.createResponseEntity(body, headers, status, request);
    }
}
