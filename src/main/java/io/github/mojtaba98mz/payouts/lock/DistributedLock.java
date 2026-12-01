package io.github.mojtaba98mz.payouts.lock;

import java.time.Duration;
import java.util.Optional;

/**
 * A best-effort, lease-based lock.
 *
 * <p>It reduces contention; it does <b>not</b> guarantee mutual exclusion. The lease can expire while the holder
 * is still working (a long GC pause is enough), and asynchronous replication can hand the same lock out twice
 * after a failover. Anything that must happen exactly once needs its own guarantee at the resource itself.
 */
public interface DistributedLock {

    /** Tries once, without waiting. Empty means someone else holds the lock. */
    Optional<LockHandle> tryAcquire(String name, Duration leaseTime);

    interface LockHandle extends AutoCloseable {

        /** Releases the lock if, and only if, it is still owned by this handle. */
        @Override
        void close();
    }
}
