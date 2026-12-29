package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Checks how a payment is split across invoices. */
@Service
class PaymentAllocationService {

    private final OutstandingBalanceService balances;

    PaymentAllocationService(OutstandingBalanceService balances) {
        this.balances = balances;
    }

    /** The invoices must be locked, so that no other payment changes what is owed before this one is saved. */
    List<PaymentAllocation> allocate(UUID organizationId, PaymentDetails details, Map<UUID, Invoice> locked) {
        var owed = balances.balances(organizationId, locked.keySet());
        var result = new ArrayList<PaymentAllocation>();
        for (var allocation : details.allocations()) {
            var invoice = locked.get(allocation.invoiceId());
            var balance = owed.get(allocation.invoiceId());
            // One message for every case, so it does not reveal that another business has this invoice.
            if (invoice == null || balance == null || !invoice.getCustomerId().equals(details.customerId())) {
                throw ApiException.invalidField(PaymentDetails.path(result.size(), "invoiceId"),
                        "Choose an issued invoice of this customer.");
            }
            var amount = PaymentDetails.money(allocation.amount());
            if (amount.compareTo(new BigDecimal(balance.outstanding())) > 0) {
                throw ApiException.invalidField(PaymentDetails.path(result.size(), "amount"),
                        "Only ₹" + balance.outstanding() + " is still owed on " + invoice.getInvoiceNumber() + ".");
            }
            var left = new BigDecimal(balance.outstanding()).subtract(amount);
            if (allocation.deducted().compareTo(left) > 0) {
                throw ApiException.invalidField(PaymentDetails.path(result.size(), "tds"),
                        "After this payment, only ₹" + left + " is still owed on " + invoice.getInvoiceNumber() + ".");
            }
            result.add(new PaymentAllocation(organizationId, details.customerId(), invoice.getId(), amount));
        }
        return result;
    }
}
