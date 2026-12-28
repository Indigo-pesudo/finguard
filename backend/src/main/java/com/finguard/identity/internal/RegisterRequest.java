package com.finguard.identity.internal;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

record RegisterRequest(
        @NotBlank(message = "Enter your email address.")
        @Size(max = 254, message = "Use an email address of up to 254 characters.")
        @Email(message = "Enter a valid email address.")
        @Pattern(regexp = "\\p{ASCII}*", message = "Enter a valid email address.")
        String email,

        @NotBlank(message = "Enter your name.")
        @Size(max = 100, message = "Use a name of up to 100 characters.")
        String displayName,

        @ValidPassword
        String password) {

    RegisterRequest {
        email = Emails.normalize(email);
        displayName = displayName == null ? null : displayName.strip();
    }

    /** Keeps the password out of logs. */
    @Override
    public String toString() {
        return "RegisterRequest[hidden]";
    }
}
