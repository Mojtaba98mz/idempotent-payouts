package io.github.mojtaba98mz.payouts.api;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import io.github.mojtaba98mz.payouts.payout.Payout;
import io.github.mojtaba98mz.payouts.payout.PayoutStatus;

public record PayoutResponse(
        UUID id,
        String accountId,
        BigDecimal amount,
        String currency,
        PayoutStatus status,
        String providerReference,
        OffsetDateTime createdAt) {

    static PayoutResponse from(Payout payout) {
        return new PayoutResponse(
                payout.id(),
                payout.accountId(),
                payout.amount(),
                payout.currency(),
                payout.status(),
                payout.providerReference(),
                payout.createdAt());
    }
}
