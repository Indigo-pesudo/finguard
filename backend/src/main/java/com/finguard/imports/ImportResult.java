package com.finguard.imports;

/** {@code leftOut} counts the possible duplicates that the user did not want. */
public record ImportResult(int added, int leftOut) {
}
