package com.finguard.shared;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** The only place that rounds money. Everything rounds half up, for example 80.995 to 81.00. */
public final class Money {

    public static final BigDecimal ZERO = new BigDecimal("0.00");

    /** The largest amount a NUMERIC(14,2) column can hold. */
    public static final BigDecimal MAX = new BigDecimal("999999999999.99");

    private Money() {
    }

    /** To two decimals: paise. */
    public static BigDecimal round(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    /** To the nearest rupee, still written with two decimals. */
    public static BigDecimal roundToRupee(BigDecimal amount) {
        return round(amount.setScale(0, RoundingMode.HALF_UP));
    }

    public static BigDecimal percentageOf(BigDecimal amount, BigDecimal percentage) {
        return round(amount.multiply(percentage).movePointLeft(2));
    }

    /** For quantities, prices and percentages: "2.500" becomes "2.5". Amounts keep their two decimals. */
    public static String withoutTrailingZeros(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
