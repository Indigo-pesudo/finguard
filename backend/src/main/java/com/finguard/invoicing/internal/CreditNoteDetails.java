package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.Money;
import com.finguard.shared.RequestHash;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A credit note as entered. {@code total} is what the user saw in the preview, and is needed to issue it. */
record CreditNoteDetails(
        @NotNull(message = "Enter the date of the credit note.")
        LocalDate creditDate,

        @NotBlank(message = "Enter a reason.")
        @Size(max = 500, message = "Use a reason of up to 500 characters.")
        String reason,

        @NotNull(message = "Enter an amount for at least one line.")
        @Size(min = 1, max = 100, message = "Enter an amount for at least one line.")
        List<@NotNull(message = "Fill in this line.") @Valid CreditedPart> lines,

        @Nullable String total) {

    /**
     * {@code lineNumber} counts the lines of the invoice from 1. {@code amount} is before tax. Its name must differ from
     * InvoiceDetails.Line, because the API description uses names without the class around them.
     */
    record CreditedPart(
            @NotNull(message = "Choose a line.")
            Integer lineNumber,

            @NotNull(message = "Enter an amount.")
            @Pattern(regexp = "\\d{1,12}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.")
            String amount) {

        CreditedPart {
            amount = amount == null || amount.isBlank() ? null : amount.strip();
        }
    }

    CreditNoteDetails {
        reason = reason == null ? null : reason.strip();
    }

    /** The amounts by line number, after the rules that need only the date and the amounts. */
    Map<Integer, BigDecimal> check(LocalDate invoiceDate, LocalDate today) {
        BusinessDates.check("creditDate", creditDate);
        if (creditDate.isAfter(today)) {
            throw ApiException.invalidField("creditDate", "The date cannot be in the future.");
        }
        if (creditDate.isBefore(invoiceDate)) {
            throw ApiException.invalidField("creditDate", "The date cannot be before the invoice date.");
        }
        var amounts = new TreeMap<Integer, BigDecimal>();
        for (int i = 0; i < lines.size(); i++) {
            var amount = Money.round(new BigDecimal(lines.get(i).amount()));
            if (amount.signum() == 0) {
                throw ApiException.invalidField(path(i, "amount"), "The amount must be above 0.");
            }
            if (amounts.put(lines.get(i).lineNumber(), amount) != null) {
                throw ApiException.invalidField(path(i, "lineNumber"), "This line is listed twice.");
            }
        }
        return amounts;
    }

    /** The same for the same credit note, however its numbers or lines are written. */
    String hash(UUID invoiceId, Map<Integer, BigDecimal> amounts) {
        return RequestHash.of(String.join("|", invoiceId.toString(), creditDate.toString(),
                new TreeMap<>(amounts).toString(), String.valueOf(total), reason));
    }

    static String path(int index, String field) {
        return "lines[" + index + "]." + field;
    }
}
