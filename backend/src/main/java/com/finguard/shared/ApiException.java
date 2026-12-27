package com.finguard.shared;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** An expected failure, returned to the client as Problem Details with a stable code. */
public class ApiException extends ErrorResponseException {

    static final String VALIDATION_DETAIL = "Check the highlighted fields.";

    public ApiException(HttpStatus status, String code, String detail) {
        super(status, problem(status, code, detail), null);
    }

    /** A rule about one form field that needs more than a simple format check. */
    public static ApiException invalidField(String field, String message) {
        var invalid = new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", VALIDATION_DETAIL);
        invalid.getBody().setProperty("errors", Map.of(field, message));
        return invalid;
    }

    static ProblemDetail problem(HttpStatus status, String code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
