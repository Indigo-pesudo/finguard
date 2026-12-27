package com.finguard.invoicing.internal;

import jakarta.validation.constraints.NotNull;

/** What the user saw when deciding to issue. */
record IssueRequest(@NotNull Long version, @NotNull String total) {
}
