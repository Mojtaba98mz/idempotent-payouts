package io.github.mojtaba98mz.payouts.settlement;

import java.util.Optional;
import java.util.UUID;

import io.github.mojtaba98mz.payouts.lock.DistributedLock;
import io.github.mojtaba98mz.payouts.lock.DistributedLock.LockHandle;
import org.springframework.stereotype.Component;

/**
 * The contention layer. When several instances poll the same pending payouts, the Redis lock keeps all but one
 * of them away from the database. It is an optimisation only: if the lock misbehaves (expired lease, failover),
 * {@link PayoutSettler} still guarantees a single settlement.
 */
@Component
public class SettlementCoordinator {

    private final DistributedLock lock;
    private final PayoutSettler settler;
    private final SettlementProperties properties;

    public SettlementCoordinator(DistributedLock lock, PayoutSettler settler, SettlementProperties properties) {
        this.lock = lock;
        this.settler = settler;
        this.properties = properties;
    }

    public SettlementOutcome settle(UUID payoutId) {
        Optional<LockHandle> handle = lock.tryAcquire(lockName(payoutId), properties.lockLease());
        if (handle.isEmpty()) {
            return SettlementOutcome.SKIPPED_LOCKED;
        }
        try (LockHandle ignored = handle.get()) {
            return settler.settle(payoutId);
        }
    }

    public static String lockName(UUID payoutId) {
        return "payout:settle:" + payoutId;
    }
}
