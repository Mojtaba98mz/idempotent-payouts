package io.github.mojtaba98mz.payouts.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.mojtaba98mz.payouts.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;

class PayoutRequestListenerIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${payouts.kafka.requested-topic}")
    private String topic;

    @Test
    void redeliveredEventsCreateASinglePayout() throws Exception {
        String duplicated = json(new PayoutRequestedEvent("evt-1", "acc-9", new BigDecimal("250.00"), "EUR"));
        String other = json(new PayoutRequestedEvent("evt-2", "acc-9", new BigDecimal("75.00"), "EUR"));

        // Same partition, so the consumer sees them in order: three copies of evt-1, then evt-2.
        for (int i = 0; i < 3; i++) {
            kafka.send(topic, 0, "evt-1", duplicated).get(10, TimeUnit.SECONDS);
        }
        kafka.send(topic, 0, "evt-2", other).get(10, TimeUnit.SECONDS);

        // Once evt-2 is visible, every copy of evt-1 before it has been processed too.
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(payoutCount()).isEqualTo(2));
        assertThat(jdbc.sql("SELECT count(*) FROM payouts WHERE idempotency_key = 'evt-1'")
                .query(Integer.class)
                .single()).isEqualTo(1);
    }

    private String json(PayoutRequestedEvent event) throws Exception {
        return objectMapper.writeValueAsString(event);
    }
}
