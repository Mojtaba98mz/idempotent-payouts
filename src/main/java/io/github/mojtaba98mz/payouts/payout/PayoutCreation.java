package io.github.mojtaba98mz.payouts.payout;

/**
 * Result of an idempotent create.
 *
 * @param payout  the payout bound to the idempotency key
 * @param created {@code true} if this call inserted the row, {@code false} if it was a replay
 */
public record PayoutCreation(Payout payout, boolean created) {
}
