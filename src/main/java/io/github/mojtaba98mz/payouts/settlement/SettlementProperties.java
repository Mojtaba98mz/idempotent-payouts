package io.github.mojtaba98mz.payouts.settlement;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param lockLease         how long the Redis lock is leased for one settlement attempt
 * @param batchSize         how many pending payouts one scheduler run picks up
 * @param maxAttempts       provider failures tolerated before a payout is marked FAILED
 * @param processingTimeout after this long in PROCESSING, a payout is assumed abandoned and returned to PENDING
 */
@ConfigurationProperties("payouts.settlement")
public record SettlementProperties(
        @DefaultValue("30s") Duration lockLease,
        @DefaultValue("50") int batchSize,
        @DefaultValue("5") int maxAttempts,
        @DefaultValue("2m") Duration processingTimeout) {
}
