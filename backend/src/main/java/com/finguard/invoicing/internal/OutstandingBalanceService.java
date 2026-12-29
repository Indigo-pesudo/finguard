package com.finguard.invoicing.internal;

import com.finguard.invoicing.internal.InvoiceResponse.Balance;
import com.finguard.shared.BusinessDates;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** What is still owed on issued invoices. The database view invoice_balances defines it. */
@Service
class OutstandingBalanceService {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    OutstandingBalanceService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Without drafts and void invoices, because nothing is owed on them. */
    Map<UUID, Balance> balances(UUID organizationId, Collection<UUID> invoiceIds) {
        var balances = new HashMap<UUID, Balance>();
        jdbc.query("""
                SELECT invoice_id, received, credited, deducted, outstanding, outstanding > 0 AND due_date < ? AS overdue
                FROM invoice_balances WHERE organization_id = ? AND invoice_id = ANY (?)""",
                row -> {
                    var received = row.getBigDecimal("received");
                    var credited = row.getBigDecimal("credited");
                    var deducted = row.getBigDecimal("deducted");
                    var outstanding = row.getBigDecimal("outstanding");
                    balances.put(row.getObject("invoice_id", UUID.class), new Balance(received.toString(),
                            deducted.toString(), credited.toString(), outstanding.toString(),
                            status(received.add(deducted), credited, outstanding),
                            row.getBoolean("overdue")));
                },
                BusinessDates.today(clock), organizationId, invoiceIds.toArray(UUID[]::new));
        return balances;
    }

    @Nullable Balance balance(UUID organizationId, UUID invoiceId) {
        return balances(organizationId, List.of(invoiceId)).get(invoiceId);
    }

    /** TDS counts like money received. An invoice for ₹0 is paid from the start. */
    private static PaymentStatus status(BigDecimal received, BigDecimal credited, BigDecimal outstanding) {
        if (outstanding.signum() == 0) {
            return received.signum() == 0 && credited.signum() > 0 ? PaymentStatus.CREDITED : PaymentStatus.PAID;
        }
        return received.signum() == 0 ? PaymentStatus.UNPAID : PaymentStatus.PARTLY_PAID;
    }
}
