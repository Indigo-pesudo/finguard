package com.finguard.shared;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class GstinTest {

    @Test
    void acceptsAPublishedExample() {
        assertThat(Gstin.isValid("27AAPFU0939F1ZV")).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
        "", "27AAPFU0939F1Z", "27AAPFU0939F1ZVX", "27aapfu0939f1zv",
        "27AAPFU0939F1ZW", // wrong check digit
        "27AAPFU0993F1ZV", // two digits swapped
        "27AAPFU0939F1XV", // must have Z in position 14
        "99AAPFU0939F1ZV", // no such state
    })
    void rejectsAnythingElse(String gstin) {
        assertThat(Gstin.isValid(gstin)).isFalse();
    }
}
