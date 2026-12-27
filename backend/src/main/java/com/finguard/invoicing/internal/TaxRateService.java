package com.finguard.invoicing.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.shared.ApiException;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TaxRateService {

    private static final String RECORD_TYPE = "TAX_RATE";

    private final TaxRateRepository rates;
    private final AuditLog audit;
    private final Clock clock;

    TaxRateService(TaxRateRepository rates, AuditLog audit, Clock clock) {
        this.rates = rates;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TaxRateResponse> list(UUID organizationId) {
        return rates.findAll(organizationId).stream().map(TaxRateResponse::from).toList();
    }

    @Transactional
    public TaxRateResponse create(UUID organizationId, UUID userId, TaxRateDetails details) {
        details.check();
        var percentage = details.percentage() == null ? null : new BigDecimal(details.percentage());
        var rate = rates.saveAndFlush(new TaxRate(organizationId, details.name(), details.treatment(), percentage,
                details.effectiveFrom(), details.effectiveTo(), clock.instant()));
        audit.record(organizationId, userId, "TAX_RATE_CREATED", RECORD_TYPE, rate.getId(),
                Change.between(Map.of(), rate.values()));
        return TaxRateResponse.from(rate);
    }

    /** Stops the rate from being used on new invoices. Retiring twice changes nothing. */
    @Transactional
    public TaxRateResponse retire(UUID organizationId, UUID userId, UUID taxRateId) {
        var rate = rates.findAndLock(organizationId, taxRateId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This tax rate does not exist."));
        if (!rate.isRetired()) {
            rate.retire(clock.instant());
            rates.flush();
            audit.record(organizationId, userId, "TAX_RATE_RETIRED", RECORD_TYPE, taxRateId,
                    Map.of("taxRate", new Change(rate.getName(), rate.getName())));
        }
        return TaxRateResponse.from(rate);
    }
}
