package io.github.mojtaba98mz.payouts.provider;

/**
 * Outbound money movement. Implementations must treat {@link TransferRequest#idempotencyKey()} as a
 * deduplication key: the same key must never result in a second transfer.
 */
public interface PaymentProvider {

    /**
     * @return the provider's reference for the transfer
     * @throws PaymentProviderException if the transfer could not be confirmed and may be retried
     */
    String transfer(TransferRequest request);
}
