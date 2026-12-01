package io.github.mojtaba98mz.payouts.provider;

import java.math.BigDecimal;

/**
 * @param idempotencyKey key the provider uses to deduplicate transfers; we send the payout id,
 *                       so a crashed-and-retried settlement can never move money twice
 */
public record TransferRequest(String idempotencyKey, String accountId, BigDecimal amount, String currency) {
}
