package io.github.mojtaba98mz.payouts.messaging;

import java.math.BigDecimal;

/**
 * Published by upstream services (e.g. a trading or wallet service) when a user withdraws funds.
 * {@code idempotencyKey} is set by the producer, so a redelivered or re-published event maps to the same payout.
 */
public record PayoutRequestedEvent(String idempotencyKey, String accountId, BigDecimal amount, String currency) {
}
