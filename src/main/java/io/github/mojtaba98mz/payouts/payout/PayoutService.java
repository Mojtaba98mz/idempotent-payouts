package io.github.mojtaba98mz.payouts.payout;

import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Service;

/**
 * Idempotent payout intake, shared by the REST API and the Kafka consumer.
 *
 * <p>There is deliberately no "SELECT, then INSERT" here: two concurrent requests would both see nothing
 * and both insert. The UNIQUE constraint on {@code idempotency_key} decides the winner atomically,
 * and the loser reads back the row the winner created.
 */
@Service
public class PayoutService {

    private final PayoutRepository payouts;

    public PayoutService(PayoutRepository payouts) {
        this.payouts = payouts;
    }

    public PayoutCreation create(CreatePayoutCommand command) {
        CreatePayoutCommand normalized = new CreatePayoutCommand(
                command.idempotencyKey(),
                command.accountId(),
                command.amount(),
                command.currency().toUpperCase(Locale.ROOT));
        String requestHash = RequestFingerprint.of(normalized);

        return payouts.insertIfAbsent(UUID.randomUUID(), normalized, requestHash)
                .map(inserted -> new PayoutCreation(inserted, true))
                .orElseGet(() -> replay(normalized.idempotencyKey(), requestHash));
    }

    public Payout get(UUID id) {
        return payouts.findById(id).orElseThrow(() -> new PayoutNotFoundException(id));
    }

    private PayoutCreation replay(String idempotencyKey, String requestHash) {
        // The conflicting row is committed (ON CONFLICT waited for it), so this read is guaranteed to see it.
        Payout existing = payouts.findByIdempotencyKey(idempotencyKey)
                .orElseThrow(() -> new IllegalStateException(
                        "Idempotency key conflict reported but no row found for " + idempotencyKey));
        if (!existing.requestHash().equals(requestHash)) {
            throw new IdempotencyKeyReuseException(idempotencyKey);
        }
        return new PayoutCreation(existing, false);
    }
}
