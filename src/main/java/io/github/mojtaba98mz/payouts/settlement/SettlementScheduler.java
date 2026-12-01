package io.github.mojtaba98mz.payouts.settlement;

import java.util.UUID;

import io.github.mojtaba98mz.payouts.payout.PayoutRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Polls for pending payouts. Every instance runs this; overlap between instances is expected and harmless.
 */
@Component
@ConditionalOnProperty(name = "payouts.settlement.scheduler-enabled", havingValue = "true", matchIfMissing = true)
class SettlementScheduler {

    private static final Logger log = LoggerFactory.getLogger(SettlementScheduler.class);

    private final PayoutRepository payouts;
    private final SettlementCoordinator coordinator;
    private final SettlementProperties properties;

    SettlementScheduler(PayoutRepository payouts, SettlementCoordinator coordinator, SettlementProperties properties) {
        this.payouts = payouts;
        this.coordinator = coordinator;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${payouts.settlement.poll-interval-ms:1000}")
    void settlePending() {
        for (UUID id : payouts.findPendingIds(properties.batchSize())) {
            try {
                coordinator.settle(id);
            } catch (RuntimeException e) {
                log.error("Unexpected error while settling payout {}", id, e);
            }
        }
    }

    @Scheduled(fixedDelayString = "${payouts.settlement.reclaim-interval-ms:30000}")
    void reclaimStuck() {
        int reclaimed = payouts.reclaimStuck(properties.processingTimeout());
        if (reclaimed > 0) {
            log.warn("Returned {} payouts stuck in PROCESSING to PENDING", reclaimed);
        }
    }
}
