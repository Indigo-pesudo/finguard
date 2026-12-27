package com.finguard.invoicing.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.invoicing.internal.PaymentResponse.PaymentPage;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/payments")
class PaymentController {

    private final PaymentService payments;

    PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_PAYMENTS)
    PaymentPage list(@PathVariable UUID organizationId, @RequestParam(required = false) @Nullable UUID invoiceId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page) {
        return payments.list(organizationId, invoiceId, page);
    }

    @PostMapping
    @RequiresPermission(Permission.RECORD_PAYMENTS)
    @ResponseStatus(HttpStatus.CREATED)
    PaymentResponse record(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @Valid @RequestBody PaymentDetails body) {
        return payments.record(organizationId, user.id(), idempotencyKey, body);
    }

    @GetMapping("/{paymentId}")
    @RequiresPermission(Permission.VIEW_PAYMENTS)
    PaymentResponse get(@PathVariable UUID organizationId, @PathVariable UUID paymentId) {
        return payments.get(organizationId, paymentId);
    }

    @PostMapping("/{paymentId}/reverse")
    @RequiresPermission(Permission.REVERSE_PAYMENTS)
    PaymentResponse reverse(@PathVariable UUID organizationId, @PathVariable UUID paymentId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody ReverseRequest body) {
        return payments.reverse(organizationId, user.id(), paymentId, body.reason());
    }
}
