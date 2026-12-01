package io.github.mojtaba98mz.payouts.payout;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Payout(
        UUID id,
        String idempotencyKey,
        String requestHash,
        String accountId,
        BigDecimal amount,
        String currency,
        PayoutStatus status,
        String providerReference,
        int attempts,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
