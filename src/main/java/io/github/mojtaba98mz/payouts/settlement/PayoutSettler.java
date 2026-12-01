package io.github.mojtaba98mz.payouts.settlement;

import java.util.Optional;
import java.util.UUID;

import io.github.mojtaba98mz.payouts.payout.Payout;
import io.github.mojtaba98mz.payouts.payout.PayoutRepository;
import io.github.mojtaba98mz.payouts.payout.PayoutStatus;
import io.github.mojtaba98mz.payouts.provider.PaymentProvider;
import io.github.mojtaba98mz.payouts.provider.PaymentProviderException;
import io.github.mojtaba98mz.payouts.provider.TransferRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The correctness layer. Safe to call concurrently from any number of threads or instances, with or without a lock:
 *
 * <ol>
 *   <li><b>Claim</b> - {@code UPDATE ... SET status = 'PROCESSING' WHERE id = ? AND status = 'PENDING'}.
 *       The database lets exactly one caller change the row; every other caller sees zero rows and stops.</li>
 *   <li><b>Transfer</b> - call the provider <i>outside</i> any transaction or row lock, keyed by the payout id.</li>
 *   <li><b>Complete</b> - {@code PROCESSING -> SETTLED}, again guarded by the current status.</li>
 * </ol>
 *
 * If the process dies between 1 and 3, {@link PayoutRepository#reclaimStuck} returns the payout to PENDING and the
 * provider's idempotency key turns the repeated transfer into a no-op.
 */
@Component
public class PayoutSettler {

    private static final Logger log = LoggerFactory.getLogger(PayoutSettler.class);

    private final PayoutRepository payouts;
    private final PaymentProvider provider;
    private final SettlementProperties properties;

    public PayoutSettler(PayoutRepository payouts, PaymentProvider provider, SettlementProperties properties) {
        this.payouts = payouts;
        this.provider = provider;
        this.properties = properties;
    }

    public SettlementOutcome settle(UUID payoutId) {
        Optional<Integer> claimedAttempt = payouts.claimForSettlement(payoutId);
        if (claimedAttempt.isEmpty()) {
            return SettlementOutcome.NOT_CLAIMED;
        }
        int attempt = claimedAttempt.get();
        Payout payout = payouts.findById(payoutId)
                .orElseThrow(() -> new IllegalStateException("Claimed payout " + payoutId + " disappeared"));

        String reference;
        try {
            reference = provider.transfer(new TransferRequest(
                    payout.id().toString(), payout.accountId(), payout.amount(), payout.currency()));
        } catch (PaymentProviderException e) {
            return handleFailure(payoutId, attempt, e);
        }

        if (!payouts.markSettled(payoutId, reference)) {
            // Only possible if the claim was reclaimed as stuck while the provider call was still running.
            // The other worker will repeat the transfer with the same key, which the provider deduplicates.
            log.warn("Payout {} left PROCESSING before it could be completed (provider ref {})", payoutId, reference);
            return SettlementOutcome.NOT_CLAIMED;
        }
        log.info("Payout {} settled on attempt {} (provider ref {})", payoutId, attempt, reference);
        return SettlementOutcome.SETTLED;
    }

    private SettlementOutcome handleFailure(UUID payoutId, int attempt, PaymentProviderException e) {
        boolean exhausted = attempt >= properties.maxAttempts();
        PayoutStatus next = exhausted ? PayoutStatus.FAILED : PayoutStatus.PENDING;
        payouts.releaseAfterFailure(payoutId, next);
        log.warn("Payout {} attempt {} failed: {} -> {}", payoutId, attempt, e.getMessage(), next);
        return exhausted ? SettlementOutcome.FAILED : SettlementOutcome.RETRY_SCHEDULED;
    }
}
