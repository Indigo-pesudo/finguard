package com.finguard.insights.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.Money;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** How much cash a business had at the end of a day. Balances are added, and never changed or deleted. */
@Service
class CashBalances {

    static final int PAGE_SIZE = 20;

    private final JdbcClient jdbc;
    private final AuditLog audit;
    private final Clock clock;

    CashBalances(JdbcClient jdbc, AuditLog audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    record CashBalanceRequest(
            @NotNull(message = "Enter the date of the balance.")
            LocalDate balanceOn,

            @NotNull(message = "Enter the balance.")
            @Pattern(regexp = "-?\\d{1,12}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.")
            String amount) {

        CashBalanceRequest {
            amount = amount == null || amount.isBlank() ? null : amount.strip();
        }
    }

    record CashBalanceResponse(UUID id, LocalDate balanceOn, String amount, Instant enteredAt) {
    }

    record CashBalancePage(List<CashBalanceResponse> balances, boolean hasMore) {
    }

    /** The one entered last comes first, and is the one that counts. IDs are in the order of entry. */
    @Transactional(readOnly = true)
    public CashBalancePage list(UUID organizationId, int page) {
        var found = jdbc.sql("""
                        SELECT id, balance_on, amount, entered_at FROM cash_balance_snapshots
                        WHERE organization_id = :organizationId ORDER BY id DESC LIMIT :limit OFFSET :offset""")
                .param("organizationId", organizationId)
                .param("limit", PAGE_SIZE + 1).param("offset", (long) page * PAGE_SIZE)
                .query((row, n) -> new CashBalanceResponse(row.getObject("id", UUID.class),
                        row.getObject("balance_on", LocalDate.class), row.getBigDecimal("amount").toString(),
                        row.getObject("entered_at", OffsetDateTime.class).toInstant()))
                .list();
        return new CashBalancePage(found.stream().limit(PAGE_SIZE).toList(), found.size() > PAGE_SIZE);
    }

    /** The balance that counts, or null when none was entered. */
    @Nullable CashBalance latest(UUID organizationId) {
        return jdbc.sql("""
                        SELECT balance_on, amount FROM cash_balance_snapshots
                        WHERE organization_id = :organizationId ORDER BY id DESC LIMIT 1""")
                .param("organizationId", organizationId)
                .query((row, n) -> new CashBalance(row.getObject("balance_on", LocalDate.class),
                        row.getBigDecimal("amount")))
                .optional().orElse(null);
    }

    record CashBalance(LocalDate balanceOn, BigDecimal amount) {
    }

    @Transactional
    public CashBalanceResponse enter(UUID organizationId, UUID userId, CashBalanceRequest request) {
        BusinessDates.check("balanceOn", request.balanceOn());
        if (request.balanceOn().isAfter(BusinessDates.today(clock))) {
            throw ApiException.invalidField("balanceOn", "The date cannot be in the future.");
        }
        var amount = Money.round(new BigDecimal(request.amount()));
        var now = clock.instant();
        var id = jdbc.sql("""
                        INSERT INTO cash_balance_snapshots
                            (id, organization_id, balance_on, amount, entered_by, entered_at)
                        VALUES (uuidv7(), :organizationId, :balanceOn, :amount, :userId, :now) RETURNING id""")
                .param("organizationId", organizationId).param("balanceOn", request.balanceOn())
                .param("amount", amount).param("userId", userId).param("now", now.atOffset(ZoneOffset.UTC))
                .query(UUID.class).single();
        var values = new LinkedHashMap<String, Object>();
        values.put("cashBalance", amount.toString());
        values.put("balanceOn", request.balanceOn().toString());
        audit.record(organizationId, userId, "CASH_BALANCE_ENTERED", "CASH_BALANCE", id,
                Change.between(Map.of(), values));
        return new CashBalanceResponse(id, request.balanceOn(), amount.toString(), now);
    }
}
