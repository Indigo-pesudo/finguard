package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.IndianState;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Numbers arrive as text, so they are never floating point and mistakes are reported beside the field. */
record InvoiceDetails(
        @NotNull(message = "Choose a customer.")
        UUID customerId,

        @NotNull(message = "Enter the invoice date.")
        LocalDate invoiceDate,

        @NotNull(message = "Enter the due date.")
        LocalDate dueDate,

        @NotBlank(message = "Choose the place of supply.")
        String placeOfSupply,

        @NotNull(message = "Add at least one line.")
        @Size(min = 1, max = 100, message = "Use between 1 and 100 lines.")
        List<@NotNull(message = "Fill in this line.") @Valid Line> lines) {

    record Line(
            @NotBlank(message = "Enter a description.")
            @Size(max = 500, message = "Use a description of up to 500 characters.")
            String description,

            @Nullable
            @Pattern(regexp = "\\d{4,8}", message = "Use 4 to 8 digits.")
            String hsnSac,

            @NotNull(message = "Enter a quantity.")
            @Pattern(regexp = "\\d{1,9}(\\.\\d{1,3})?", message = "Enter a number with up to 3 decimals.")
            String quantity,

            @Nullable
            @Size(max = 20, message = "Use a unit of up to 20 characters.")
            String unit,

            @NotNull(message = "Enter a unit price.")
            @Pattern(regexp = "\\d{1,10}(\\.\\d{1,4})?", message = "Enter an amount with up to 4 decimals.")
            String unitPrice,

            @Nullable DiscountType discountType,

            @Nullable
            @Pattern(regexp = "\\d{1,12}(\\.\\d{1,2})?", message = "Enter a number with up to 2 decimals.")
            String discountValue,

            @Nullable UUID taxRateId) {

        Line {
            description = description == null ? null : description.strip();
            hsnSac = blankToNull(hsnSac);
            quantity = blankToNull(quantity);
            unit = blankToNull(unit);
            unitPrice = blankToNull(unitPrice);
            discountValue = blankToNull(discountValue);
        }

        private void check(String path) {
            if (new BigDecimal(quantity).signum() == 0) {
                throw ApiException.invalidField(path + "quantity", "The quantity must be above 0.");
            }
            if (discountType == null && discountValue != null) {
                throw ApiException.invalidField(path + "discountType", "Choose rupees or percent.");
            }
            if (discountType != null && discountValue == null) {
                throw ApiException.invalidField(path + "discountValue", "Enter the discount.");
            }
            if (discountType == DiscountType.PERCENTAGE
                    && new BigDecimal(discountValue).compareTo(BigDecimal.valueOf(100)) > 0) {
                throw ApiException.invalidField(path + "discountValue", "A discount cannot be above 100%.");
            }
        }

        private static @Nullable String blankToNull(@Nullable String text) {
            return text == null || text.isBlank() ? null : text.strip();
        }
    }

    /** Rules that need neither the database nor a calculation. */
    void check() {
        BusinessDates.check("invoiceDate", invoiceDate);
        BusinessDates.check("dueDate", dueDate);
        if (dueDate.isBefore(invoiceDate)) {
            throw ApiException.invalidField("dueDate", "The due date cannot be before the invoice date.");
        }
        if (IndianState.fromCode(placeOfSupply).isEmpty()) {
            throw ApiException.invalidField("placeOfSupply", "Choose a state from the list.");
        }
        for (int i = 0; i < lines.size(); i++) {
            lines.get(i).check(linePath(i));
        }
    }

    /** Errors in lines use names such as "lines[0].quantity". */
    static String linePath(int index) {
        return "lines[" + index + "].";
    }
}
