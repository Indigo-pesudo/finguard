package com.finguard.shared;

import java.util.Locale;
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

    /** Checks a state, and a GSTIN if there is one. Errors name the fields "stateCode" and "gstin". */
    public static void check(String stateCode, String gstin) {
        if (IndianState.fromCode(stateCode).isEmpty()) {
            throw ApiException.invalidField("stateCode", "Choose a state from the list.");
        }
        if (gstin == null) {
            return;
        }
        if (!isValid(gstin)) {
            throw ApiException.invalidField("gstin", "This is not a valid GSTIN. Check for typing mistakes.");
        }
        if (!gstin.startsWith(stateCode)) {
            throw ApiException.invalidField("gstin", "This GSTIN belongs to a different state.");
        }
    }

    /** Capital letters without surrounding spaces, or null if nothing was entered. */
    public static String normalize(String gstin) {
        return gstin == null || gstin.isBlank() ? null : gstin.strip().toUpperCase(Locale.ROOT);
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
