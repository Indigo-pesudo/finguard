package com.finguard.invoicing.internal;

import com.finguard.shared.Money;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record TaxRateResponse(UUID id, String name, TaxTreatment treatment, @Nullable String percentage,
        LocalDate effectiveFrom, @Nullable LocalDate effectiveTo, boolean retired) {

    static TaxRateResponse from(TaxRate rate) {
        var percentage = rate.percentage();
        return new TaxRateResponse(rate.getId(), rate.getName(), rate.getTreatment(),
                percentage == null ? null : Money.withoutTrailingZeros(percentage),
                rate.getEffectiveFrom(), rate.getEffectiveTo(), rate.isRetired());
    }
}
