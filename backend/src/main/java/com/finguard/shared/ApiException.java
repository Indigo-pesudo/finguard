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

    /** The messages by field, or empty if this is not about a field. */
    @SuppressWarnings("unchecked")
    public Map<String, String> fieldErrors() {
        var properties = getBody().getProperties();
        return properties == null ? Map.of() : (Map<String, String>) properties.getOrDefault("errors", Map.of());
    }

    /** The user edited an old version. Saving it would silently undo someone else's change. */
    public static ApiException changedBySomeoneElse() {
        return new ApiException(HttpStatus.CONFLICT, "CHANGED_BY_SOMEONE_ELSE",
                "Someone else changed these details. Reload the page and try again.");
    }

    static ProblemDetail problem(HttpStatus status, String code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
