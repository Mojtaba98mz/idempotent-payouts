package io.github.mojtaba98mz.payouts.support;

import java.time.Duration;

import io.github.mojtaba98mz.payouts.provider.SimulatedPaymentProvider;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.utility.DockerImageName;

/**
 * Runs every integration test against real PostgreSQL, Redis and Kafka.
 *
 * <p>The containers are started once per JVM (not per test class) so that Spring's cached application context
 * never points at a container that has already been stopped.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "payouts.settlement.scheduler-enabled=false")
public abstract class IntegrationTestSupport {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.8.0");

    static {
        Startables.deepStart(POSTGRES, REDIS, KAFKA).join();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired
    protected JdbcClient jdbc;

    @Autowired
    protected SimulatedPaymentProvider provider;

    @Autowired
    protected StringRedisTemplate redis;

    @BeforeEach
    void resetState() {
        jdbc.sql("TRUNCATE payouts").update();
        redis.delete(redis.keys("lock:*"));
        provider.reset();
        provider.setLatency(Duration.ofMillis(50));
    }

    protected int payoutCount() {
        return jdbc.sql("SELECT count(*) FROM payouts").query(Integer.class).single();
    }
}
