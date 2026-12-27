package com.finguard.invoicing.internal;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Embeddable
record InvoiceLineTax(
        UUID organizationId,
        @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR) TaxType taxType,
        BigDecimal percentage,
        BigDecimal taxableAmount,
        BigDecimal taxAmount) {
}
