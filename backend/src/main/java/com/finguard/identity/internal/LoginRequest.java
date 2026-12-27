package com.finguard.identity.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record LoginRequest(
        @NotBlank(message = "Enter your email address.")
        @Size(max = 254, message = "Use an email address of up to 254 characters.")
        String email,

        @NotBlank(message = "Enter your password.")
        @Size(max = 72, message = "Use a password of up to 72 characters.")
        String password) {

    LoginRequest {
        email = Emails.normalize(email);
    }

    /** Keeps the password out of logs. */
    @Override
    public String toString() {
        return "LoginRequest[hidden]";
    }
}
