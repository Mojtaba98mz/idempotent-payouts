package io.github.mojtaba98mz.payouts.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.mojtaba98mz.payouts.payout.CreatePayoutCommand;
import io.github.mojtaba98mz.payouts.payout.IdempotencyKeyReuseException;
import io.github.mojtaba98mz.payouts.payout.PayoutCreation;
import io.github.mojtaba98mz.payouts.payout.PayoutService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Kafka delivers at-least-once: after a rebalance or a crash before the offset commit, the same record arrives again.
 * Instead of trying to make delivery exactly-once, the handler is made idempotent - the same
 * {@link PayoutService#create} path the REST API uses.
 */
@Component
class PayoutRequestListener {

    private static final Logger log = LoggerFactory.getLogger(PayoutRequestListener.class);

    private final PayoutService payoutService;
    private final ObjectMapper objectMapper;

    PayoutRequestListener(PayoutService payoutService, ObjectMapper objectMapper) {
        this.payoutService = payoutService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${payouts.kafka.requested-topic}")
    void onPayoutRequested(String payload) throws JsonProcessingException {
        PayoutRequestedEvent event = objectMapper.readValue(payload, PayoutRequestedEvent.class);
        try {
            PayoutCreation result = payoutService.create(new CreatePayoutCommand(
                    event.idempotencyKey(), event.accountId(), event.amount(), event.currency()));
            if (!result.created()) {
                log.info("Duplicate payout request {} ignored (payout {})", event.idempotencyKey(), result.payout().id());
            }
        } catch (IdempotencyKeyReuseException e) {
            // Not retryable: redelivering the same record will never succeed. Log it and move on.
            log.error("Rejected payout request: {}", e.getMessage());
        }
    }
}
