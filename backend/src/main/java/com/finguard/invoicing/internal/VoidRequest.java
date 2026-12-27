package com.finguard.invoicing.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record VoidRequest(
        @NotNull Long version,

        @NotBlank(message = "Enter a reason.")
        @Size(max = 500, message = "Use a reason of up to 500 characters.")
        String reason) {

    VoidRequest {
        reason = reason == null ? null : reason.strip();
    }
}
