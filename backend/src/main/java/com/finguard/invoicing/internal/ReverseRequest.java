package com.finguard.invoicing.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record ReverseRequest(
        @NotBlank(message = "Enter a reason.")
        @Size(max = 500, message = "Use a reason of up to 500 characters.")
        String reason) {

    ReverseRequest {
        reason = reason == null ? null : reason.strip();
    }
}
