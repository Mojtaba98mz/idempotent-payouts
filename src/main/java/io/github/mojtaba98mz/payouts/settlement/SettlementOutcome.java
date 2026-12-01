package io.github.mojtaba98mz.payouts.settlement;

public enum SettlementOutcome {
    /** This call moved the payout to SETTLED. */
    SETTLED,
    /** Another worker holds the Redis lock; nothing was done. */
    SKIPPED_LOCKED,
    /** The payout was not PENDING (already claimed, settled or failed); nothing was done. */
    NOT_CLAIMED,
    /** The provider failed; the payout went back to PENDING for a later attempt. */
    RETRY_SCHEDULED,
    /** The provider failed and the attempt budget is exhausted; the payout is FAILED. */
    FAILED
}
