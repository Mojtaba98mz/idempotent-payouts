package io.github.mojtaba98mz.payouts.payout;

/**
 * Thrown when a client reuses an idempotency key with a different request body.
 * Silently returning the original payout here would hide a client bug; failing loudly is safer.
 */
public class IdempotencyKeyReuseException extends RuntimeException {

    public IdempotencyKeyReuseException(String idempotencyKey) {
        super("Idempotency key '" + idempotencyKey + "' was already used with a different request");
    }
}
