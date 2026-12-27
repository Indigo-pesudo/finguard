package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** {@code percentage} is the whole GST rate, such as "18". It is only for taxable rates. */
record TaxRateDetails(
        @NotBlank(message = "Enter a name.")
        @Size(max = 50, message = "Use a name of up to 50 characters.")
        String name,

        @NotNull(message = "Choose a type.")
        TaxTreatment treatment,

        @Nullable
        @Pattern(regexp = "\\d{1,3}(\\.\\d{1,2})?", message = "Enter a percentage such as 18 or 0.25.")
        String percentage,

        @NotNull(message = "Enter the first day this rate applies.")
        LocalDate effectiveFrom,

        @Nullable LocalDate effectiveTo) {

    TaxRateDetails {
        name = name == null ? null : name.strip();
        percentage = percentage == null || percentage.isBlank() ? null : percentage.strip();
    }

    /** Rules that involve more than one field. */
    void check() {
        if (treatment == TaxTreatment.TAXABLE) {
            var value = percentage == null ? BigDecimal.ZERO : new BigDecimal(percentage);
            if (value.signum() == 0 || value.compareTo(BigDecimal.valueOf(100)) > 0) {
                throw ApiException.invalidField("percentage", "Enter a percentage above 0 and up to 100.");
            }
        } else if (percentage != null) {
            throw ApiException.invalidField("percentage", "Only taxable rates have a percentage.");
        }
        BusinessDates.check("effectiveFrom", effectiveFrom);
        if (effectiveTo != null) {
            BusinessDates.check("effectiveTo", effectiveTo);
            if (effectiveTo.isBefore(effectiveFrom)) {
                throw ApiException.invalidField("effectiveTo", "The last day cannot be before the first day.");
            }
        }
    }
}
