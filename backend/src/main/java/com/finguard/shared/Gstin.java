package com.finguard.shared;

import java.util.regex.Pattern;

/** Checks a GSTIN's format and check digit. This does not prove that the GSTIN is active. */
public final class Gstin {

    private static final Pattern FORMAT = Pattern.compile("[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]");
    private static final String DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private Gstin() {
    }

    public static boolean isValid(String gstin) {
        return gstin != null
                && FORMAT.matcher(gstin).matches()
                && IndianState.fromCode(gstin.substring(0, 2)).isPresent()
                && gstin.charAt(14) == checkDigit(gstin);
    }

    /** Characters count as base-36 digits, multiplied by 1 and 2 in turn. */
    private static char checkDigit(String gstin) {
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int product = DIGITS.indexOf(gstin.charAt(i)) * (i % 2 == 0 ? 1 : 2);
            sum += product / 36 + product % 36;
        }
        return DIGITS.charAt((36 - sum % 36) % 36);
    }
}
