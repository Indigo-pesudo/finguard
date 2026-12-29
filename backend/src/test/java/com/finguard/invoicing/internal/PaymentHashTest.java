package com.finguard.invoicing.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.invoicing.internal.PaymentDetails.Allocation;
import com.finguard.shared.PaymentMethod;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentHashTest {

    /** The value was calculated outside FinGuard, from the text that version 0.4.0 used. */
    @Test
    void aPaymentWithoutTdsKeepsTheHashOfEarlierVersions() {
        var hash = "aa6406015e3c8141447e6aade540de5b3d47ba80036f681b595d13733a31b253";
        assertThat(payment("50", null).hash()).isEqualTo(hash);
        assertThat(payment("50.0", "0").hash()).isEqualTo(hash);
        assertThat(payment("50", "1").hash()).isNotEqualTo(hash);
    }

    private static PaymentDetails payment(String amount, String tds) {
        return new PaymentDetails(UUID.fromString("00000000-0000-0000-0000-000000000001"), LocalDate.of(2026, 12, 27),
                amount, PaymentMethod.UPI, "R-1",
                List.of(new Allocation(UUID.fromString("00000000-0000-0000-0000-00000000000a"), amount, tds)));
    }
}
