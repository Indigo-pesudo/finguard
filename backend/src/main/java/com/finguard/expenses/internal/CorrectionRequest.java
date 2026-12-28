package com.finguard.expenses.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Why an expense is reopened or voided. */
record CorrectionRequest(
        @NotNull Long version,

        @NotBlank(message = "Enter a reason.")
        @Size(max = 500, message = "Use a reason of up to 500 characters.")
        String reason) {

    CorrectionRequest {
        reason = reason == null ? null : reason.strip();
    }
}
