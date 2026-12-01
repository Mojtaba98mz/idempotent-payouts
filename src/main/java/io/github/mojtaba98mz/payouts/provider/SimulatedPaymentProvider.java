package io.github.mojtaba98mz.payouts.provider;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * In-memory stand-in for a real payment provider (bank API, PSP).
 *
 * <p>It behaves like a well-designed provider: transfers are deduplicated by idempotency key, and it is slow
 * enough to widen race windows. It also counts every call, which is what the tests use to prove the service
 * itself calls the provider exactly once per payout - not merely that the provider absorbed duplicates.
 */
@Component
public class SimulatedPaymentProvider implements PaymentProvider {

    private final Map<String, String> transfersByKey = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> callsByKey = new ConcurrentHashMap<>();
    private final AtomicInteger failuresToInject = new AtomicInteger();
    private volatile Duration latency;

    public SimulatedPaymentProvider(@Value("${payouts.provider.latency:50ms}") Duration latency) {
        this.latency = latency;
    }

    @Override
    public String transfer(TransferRequest request) {
        callsByKey.computeIfAbsent(request.idempotencyKey(), key -> new AtomicInteger()).incrementAndGet();
        sleep(latency);
        if (failuresToInject.getAndUpdate(remaining -> Math.max(0, remaining - 1)) > 0) {
            throw new PaymentProviderException("Simulated provider timeout for " + request.idempotencyKey());
        }
        return transfersByKey.computeIfAbsent(request.idempotencyKey(), key -> "TRX-" + UUID.randomUUID());
    }

    /** Number of times {@link #transfer} was called for the given idempotency key. */
    public int callsFor(String idempotencyKey) {
        AtomicInteger calls = callsByKey.get(idempotencyKey);
        return calls == null ? 0 : calls.get();
    }

    /** Number of distinct transfers actually executed. */
    public int executedTransfers() {
        return transfersByKey.size();
    }

    /** Makes the next {@code count} calls fail with a retryable error. */
    public void failNextCalls(int count) {
        failuresToInject.set(count);
    }

    public void setLatency(Duration latency) {
        this.latency = latency;
    }

    public void reset() {
        transfersByKey.clear();
        callsByKey.clear();
        failuresToInject.set(0);
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PaymentProviderException("Interrupted while calling provider");
        }
    }
}
