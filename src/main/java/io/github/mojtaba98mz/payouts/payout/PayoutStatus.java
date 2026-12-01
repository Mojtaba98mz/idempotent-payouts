package io.github.mojtaba98mz.payouts.payout;

/**
 * Lifecycle of a payout. Every transition is a conditional UPDATE guarded by the current status,
 * so the database - not application memory - decides which caller wins.
 *
 * <pre>
 * PENDING -> PROCESSING -> SETTLED
 *                |
 *                +-> PENDING (retryable failure) -> ... -> FAILED (attempts exhausted)
 * </pre>
 */
public enum PayoutStatus {
    PENDING,
    PROCESSING,
    SETTLED,
    FAILED
}
