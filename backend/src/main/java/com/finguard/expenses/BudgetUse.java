package com.finguard.expenses;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What a category may cost in one month, and what it did cost. {@code spent} counts by expense date, paid or not, and
 * leaves out void expenses. {@code limit} is null when there is none.
 */
public record BudgetUse(YearMonth month, UUID categoryId, String categoryName, boolean archived,
        @Nullable BigDecimal limit, BigDecimal spent) {

    /** From this percentage on, a category is near its limit. */
    public static final int NEAR_PERCENTAGE = 80;

    public enum Level {
        NO_LIMIT, WITHIN, NEAR, OVER
    }

    /** Spending exactly the limit is not over it. */
    public Level level() {
        if (limit == null) {
            return Level.NO_LIMIT;
        }
        if (spent.compareTo(limit) > 0) {
            return Level.OVER;
        }
        return spent.movePointRight(2).compareTo(limit.multiply(BigDecimal.valueOf(NEAR_PERCENTAGE))) >= 0
                ? Level.NEAR : Level.WITHIN;
    }

    /** Rounded down, so 100 is only shown when the whole limit is spent. */
    public @Nullable String percentage() {
        return limit == null ? null : spent.movePointRight(2).divide(limit, 0, RoundingMode.DOWN).toPlainString();
    }
}
