package io.github.mojtaba98mz.payouts.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.github.mojtaba98mz.payouts.payout.PayoutStatus;
import io.github.mojtaba98mz.payouts.support.Concurrently;
import io.github.mojtaba98mz.payouts.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

class PayoutApiIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private TestRestTemplate rest;

    @Test
    void concurrentRetriesWithTheSameKeyCreateExactlyOnePayout() throws Exception {
        CreatePayoutRequest request = new CreatePayoutRequest("acc-42", new BigDecimal("1250.00"), "EUR");

        List<ResponseEntity<PayoutResponse>> responses = Concurrently.run(20, () -> post("withdrawal-1", request));

        assertThat(responses).filteredOn(r -> r.getStatusCode().value() == 201).hasSize(1);
        assertThat(responses).filteredOn(r -> r.getStatusCode().value() == 200).hasSize(19);
        assertThat(responses).extracting(r -> r.getBody().id()).containsOnly(responses.get(0).getBody().id());
        assertThat(payoutCount()).isEqualTo(1);
    }

    @Test
    void replayReturnsTheOriginalPayout() {
        CreatePayoutRequest request = new CreatePayoutRequest("acc-42", new BigDecimal("10"), "eur");

        ResponseEntity<PayoutResponse> first = post("withdrawal-2", request);
        ResponseEntity<PayoutResponse> replay = post("withdrawal-2", request);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(first.getHeaders().getLocation()).hasPath("/api/v1/payouts/" + first.getBody().id());
        assertThat(first.getBody().status()).isEqualTo(PayoutStatus.PENDING);
        assertThat(first.getBody().currency()).isEqualTo("EUR");
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replay.getBody().id()).isEqualTo(first.getBody().id());
    }

    @Test
    void sameAmountWithADifferentScaleIsAReplayNotAConflict() {
        ResponseEntity<PayoutResponse> first =
                post("withdrawal-3", new CreatePayoutRequest("acc-42", new BigDecimal("100"), "EUR"));
        ResponseEntity<PayoutResponse> replay =
                post("withdrawal-3", new CreatePayoutRequest("acc-42", new BigDecimal("100.00"), "EUR"));

        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replay.getBody().id()).isEqualTo(first.getBody().id());
    }

    @Test
    void reusingAKeyForADifferentRequestIsRejected() {
        post("withdrawal-4", new CreatePayoutRequest("acc-42", new BigDecimal("100"), "EUR"));

        ResponseEntity<String> reused = rest.exchange("/api/v1/payouts", HttpMethod.POST,
                entity("withdrawal-4", new CreatePayoutRequest("acc-42", new BigDecimal("999"), "EUR")),
                String.class);

        assertThat(reused.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(reused.getBody()).contains("withdrawal-4");
        assertThat(payoutCount()).isEqualTo(1);
    }

    @Test
    void requestWithoutAnIdempotencyKeyIsRejected() {
        ResponseEntity<String> response = rest.exchange("/api/v1/payouts", HttpMethod.POST,
                entity(null, new CreatePayoutRequest("acc-42", new BigDecimal("100"), "EUR")),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(payoutCount()).isZero();
    }

    @Test
    void invalidAmountIsRejected() {
        ResponseEntity<String> response = rest.exchange("/api/v1/payouts", HttpMethod.POST,
                entity("withdrawal-5", new CreatePayoutRequest("acc-42", new BigDecimal("-5"), "EUR")),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(payoutCount()).isZero();
    }

    @Test
    void unknownPayoutIsNotFound() {
        ResponseEntity<String> response = rest.getForEntity("/api/v1/payouts/" + UUID.randomUUID(), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private ResponseEntity<PayoutResponse> post(String idempotencyKey, CreatePayoutRequest request) {
        return rest.exchange("/api/v1/payouts", HttpMethod.POST, entity(idempotencyKey, request), PayoutResponse.class);
    }

    private static HttpEntity<CreatePayoutRequest> entity(String idempotencyKey, CreatePayoutRequest request) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (idempotencyKey != null) {
            headers.set(PayoutController.IDEMPOTENCY_KEY_HEADER, idempotencyKey);
        }
        return new HttpEntity<>(request, headers);
    }
}
