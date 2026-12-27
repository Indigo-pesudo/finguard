package com.finguard.identity.internal;

import java.util.Locale;

final class Emails {

    private Emails() {
    }

    /** One spelling per address, so "A@x.com" and "a@x.com" are the same account. */
    static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }
}
