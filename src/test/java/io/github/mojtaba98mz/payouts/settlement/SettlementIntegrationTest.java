package io.github.mojtaba98mz.payouts.settlement;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.github.mojtaba98mz.payouts.lock.DistributedLock;
import io.github.mojtaba98mz.payouts.lock.DistributedLock.LockHandle;
import io.github.mojtaba98mz.payouts.payout.CreatePayoutCommand;
import io.github.mojtaba98mz.payouts.payout.Payout;
import io.github.mojtaba98mz.payouts.payout.PayoutService;
import io.github.mojtaba98mz.payouts.payout.PayoutStatus;
import io.github.mojtaba98mz.payouts.support.Concurrently;
import io.github.mojtaba98mz.payouts.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SettlementIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private PayoutService payoutService;

    @Autowired
    private PayoutSettler settler;

    @Autowired
    private SettlementCoordinator coordinator;

    @Autowired
    private DistributedLock lock;

    @Test
    void settlesExactlyOnceUnderConcurrencyEvenWithoutTheLock() throws Exception {
        UUID id = newPayout("settle-1");
        provider.setLatency(Duration.ofMillis(200));

        // 16 workers race on the same payout and none of them uses the Redis lock.
        List<SettlementOutcome> outcomes = Concurrently.run(16, () -> settler.settle(id));

        assertThat(outcomes).containsOnlyOnce(SettlementOutcome.SETTLED);
        assertThat(outcomes).filteredOn(o -> o == SettlementOutcome.NOT_CLAIMED).hasSize(15);
        assertThat(provider.callsFor(id.toString())).isEqualTo(1);

        Payout settled = payoutService.get(id);
        assertThat(settled.status()).isEqualTo(PayoutStatus.SETTLED);
        assertThat(settled.providerReference()).startsWith("TRX-");
        assertThat(settled.attempts()).isEqualTo(1);
    }

    @Test
    void lockKeepsCompetingWorkersAwayFromTheDatabase() throws Exception {
        UUID id = newPayout("settle-2");
        provider.setLatency(Duration.ofMillis(200));

        List<SettlementOutcome> outcomes = Concurrently.run(16, () -> coordinator.settle(id));

        assertThat(outcomes).containsOnlyOnce(SettlementOutcome.SETTLED);
        assertThat(outcomes).contains(SettlementOutcome.SKIPPED_LOCKED);
        assertThat(provider.callsFor(id.toString())).isEqualTo(1);
    }

    @Test
    void skipsWhileAnotherWorkerHoldsTheLock() {
        UUID id = newPayout("settle-3");
        Optional<LockHandle> heldElsewhere =
                lock.tryAcquire(SettlementCoordinator.lockName(id), Duration.ofSeconds(30));
        assertThat(heldElsewhere).isPresent();

        assertThat(coordinator.settle(id)).isEqualTo(SettlementOutcome.SKIPPED_LOCKED);
        assertThat(payoutService.get(id).status()).isEqualTo(PayoutStatus.PENDING);
        assertThat(provider.callsFor(id.toString())).isZero();

        heldElsewhere.get().close();
        assertThat(coordinator.settle(id)).isEqualTo(SettlementOutcome.SETTLED);
    }

    @Test
    void providerFailureReturnsThePayoutToPendingAndTheRetrySucceeds() {
        UUID id = newPayout("settle-4");
        provider.failNextCalls(1);

        assertThat(settler.settle(id)).isEqualTo(SettlementOutcome.RETRY_SCHEDULED);
        Payout afterFailure = payoutService.get(id);
        assertThat(afterFailure.status()).isEqualTo(PayoutStatus.PENDING);
        assertThat(afterFailure.attempts()).isEqualTo(1);

        assertThat(settler.settle(id)).isEqualTo(SettlementOutcome.SETTLED);
        assertThat(payoutService.get(id).attempts()).isEqualTo(2);
        assertThat(provider.executedTransfers()).isEqualTo(1);
    }

    @Test
    void givesUpAfterTheConfiguredNumberOfAttempts() {
        UUID id = newPayout("settle-5");
        provider.setLatency(Duration.ZERO);
        provider.failNextCalls(5);

        for (int attempt = 1; attempt < 5; attempt++) {
            assertThat(settler.settle(id)).isEqualTo(SettlementOutcome.RETRY_SCHEDULED);
        }
        assertThat(settler.settle(id)).isEqualTo(SettlementOutcome.FAILED);

        assertThat(payoutService.get(id).status()).isEqualTo(PayoutStatus.FAILED);
        assertThat(settler.settle(id)).isEqualTo(SettlementOutcome.NOT_CLAIMED);
    }

    @Test
    void settledPayoutIsNeverSettledAgain() {
        UUID id = newPayout("settle-6");

        assertThat(settler.settle(id)).isEqualTo(SettlementOutcome.SETTLED);
        assertThat(settler.settle(id)).isEqualTo(SettlementOutcome.NOT_CLAIMED);
        assertThat(provider.callsFor(id.toString())).isEqualTo(1);
    }

    private UUID newPayout(String idempotencyKey) {
        return payoutService.create(new CreatePayoutCommand(idempotencyKey, "acc-7", new BigDecimal("500"), "EUR"))
                .payout()
                .id();
    }
}
