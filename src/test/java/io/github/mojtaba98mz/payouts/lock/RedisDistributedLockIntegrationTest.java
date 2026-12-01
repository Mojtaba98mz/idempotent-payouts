package io.github.mojtaba98mz.payouts.lock;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Optional;

import io.github.mojtaba98mz.payouts.lock.DistributedLock.LockHandle;
import io.github.mojtaba98mz.payouts.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RedisDistributedLockIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private DistributedLock lock;

    @Test
    void onlyOneHolderAtATime() {
        Optional<LockHandle> first = lock.tryAcquire("resource-1", Duration.ofSeconds(30));
        Optional<LockHandle> second = lock.tryAcquire("resource-1", Duration.ofSeconds(30));

        assertThat(first).isPresent();
        assertThat(second).isEmpty();

        first.get().close();
        Optional<LockHandle> afterRelease = lock.tryAcquire("resource-1", Duration.ofSeconds(30));
        assertThat(afterRelease).isPresent();
        afterRelease.get().close();
    }

    @Test
    void holderWhoseLeaseExpiredCannotReleaseTheNextHoldersLock() throws InterruptedException {
        LockHandle expired = lock.tryAcquire("resource-2", Duration.ofMillis(100)).orElseThrow();
        Thread.sleep(300);

        LockHandle current = lock.tryAcquire("resource-2", Duration.ofSeconds(30)).orElseThrow();
        expired.close(); // must be a no-op: the token no longer matches

        assertThat(lock.tryAcquire("resource-2", Duration.ofSeconds(30))).isEmpty();
        current.close();
        assertThat(lock.tryAcquire("resource-2", Duration.ofSeconds(30))).isPresent();
    }
}
