package com.finguard.invoicing.internal;

import com.finguard.contacts.ContactDirectory;
import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.invoicing.internal.Invoice.Content;
import com.finguard.invoicing.internal.Invoice.ContentLine;
import com.finguard.invoicing.internal.InvoiceCalculationService.CalculatedLine;
import com.finguard.organization.BusinessProfiles;
import com.finguard.organization.BusinessProfiles.BusinessProfile;
import com.finguard.organization.GstStatus;
import com.finguard.shared.ApiException;
import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Checks what the user entered against the business, its contacts and its tax rates, and calculates it. */
@Service
class InvoiceContentService {

    private final BusinessProfiles businesses;
    private final ContactDirectory contacts;
    private final TaxRateRepository rates;
    private final InvoiceCalculationService calculation;
    private final TaxCalculationService taxCalculation;

    InvoiceContentService(BusinessProfiles businesses, ContactDirectory contacts, TaxRateRepository rates,
            InvoiceCalculationService calculation, TaxCalculationService taxCalculation) {
        this.businesses = businesses;
        this.contacts = contacts;
        this.rates = rates;
        this.calculation = calculation;
        this.taxCalculation = taxCalculation;
    }

    Content prepare(UUID organizationId, InvoiceDetails details) {
        details.check();
        var business = businesses.get(organizationId);
        var customer = customer(organizationId, details.customerId());
        // Unregistered and composition businesses cannot charge GST.
        var chargesGst = business.gstStatus() == GstStatus.REGULAR;
        var supplyType = chargesGst
                ? taxCalculation.supplyType(business.stateCode(), details.placeOfSupply()) : null;

        var rateIds = details.lines().stream().map(InvoiceDetails.Line::taxRateId).filter(Objects::nonNull).toList();
        Map<UUID, TaxRate> found = rates.findByOrganizationIdAndIdIn(organizationId, rateIds).stream()
                .collect(Collectors.toMap(TaxRate::getId, Function.identity()));
        var lines = new ArrayList<ContentLine>();
        for (var line : details.lines()) {
            var path = InvoiceDetails.linePath(lines.size());
            var rate = rate(line, path, chargesGst, found, details.invoiceDate());
            lines.add(new ContentLine(line, rate, calculate(line, path, rate, supplyType, business)));
        }

        var totals = calculation.totals(lines.stream().map(ContentLine::calculated).toList(),
                business.roundOffEnabled());
        if (totals.gross().compareTo(Money.MAX) > 0 || totals.total().compareTo(Money.MAX) > 0) {
            throw ApiException.invalidField("lines", "The invoice total is too large.");
        }
        return new Content(details, customer, supplyType, List.copyOf(lines), totals);
    }

    private ContactSummary customer(UUID organizationId, UUID customerId) {
        var customer = contacts.find(organizationId, List.of(customerId)).stream().findFirst()
                .filter(ContactSummary::customer)
                .orElseThrow(() -> ApiException.invalidField("customerId", "Choose a customer from your contacts."));
        if (customer.archived()) {
            throw ApiException.invalidField("customerId", "This customer is archived. Restore it, or choose another.");
        }
        return customer;
    }

    private static @Nullable TaxRate rate(InvoiceDetails.Line line, String path, boolean chargesGst,
            Map<UUID, TaxRate> found, LocalDate invoiceDate) {
        var field = path + "taxRateId";
        if (!chargesGst) {
            if (line.taxRateId() != null) {
                throw ApiException.invalidField(field, "This business cannot charge GST.");
            }
            return null;
        }
        var rate = line.taxRateId() == null ? null : found.get(line.taxRateId());
        if (rate == null) {
            throw ApiException.invalidField(field, "Choose a tax rate.");
        }
        if (rate.isRetired()) {
            throw ApiException.invalidField(field, "This tax rate is retired. Choose another.");
        }
        if (!rate.appliesOn(invoiceDate)) {
            throw ApiException.invalidField(field, "This tax rate does not apply on the invoice date.");
        }
        return rate;
    }

    private CalculatedLine calculate(InvoiceDetails.Line line, String path, @Nullable TaxRate rate,
            @Nullable SupplyType supplyType, BusinessProfile business) {
        var amounts = calculation.line(new BigDecimal(line.quantity()), new BigDecimal(line.unitPrice()),
                line.discountType(), line.discountValue() == null ? null : new BigDecimal(line.discountValue()));
        if (amounts.gross().compareTo(Money.MAX) > 0) {
            throw ApiException.invalidField(path + "unitPrice", "The amount of this line is too large.");
        }
        if (amounts.taxable().signum() < 0) {
            throw ApiException.invalidField(path + "discountValue", "The discount is larger than the line amount.");
        }
        return new CalculatedLine(amounts, rate == null ? List.of() : taxCalculation.taxes(rate.getComponents(),
                supplyType, business.stateCode(), amounts.taxable()));
    }
}
