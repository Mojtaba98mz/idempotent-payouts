package io.github.mojtaba98mz.payouts.api;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import io.github.mojtaba98mz.payouts.payout.CreatePayoutCommand;
import io.github.mojtaba98mz.payouts.payout.PayoutCreation;
import io.github.mojtaba98mz.payouts.payout.PayoutService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payouts")
public class PayoutController {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

    private final PayoutService payoutService;

    public PayoutController(PayoutService payoutService) {
        this.payoutService = payoutService;
    }

    /**
     * Creates a payout. Retrying with the same {@code Idempotency-Key} and body returns the original payout
     * with {@code 200 OK} instead of creating a second one; the first call answers {@code 201 Created}.
     */
    @PostMapping
    public ResponseEntity<PayoutResponse> create(
            @RequestHeader(IDEMPOTENCY_KEY_HEADER) @NotBlank @Size(max = 255) String idempotencyKey,
            @Valid @RequestBody CreatePayoutRequest request) {

        PayoutCreation result = payoutService.create(new CreatePayoutCommand(
                idempotencyKey, request.accountId(), request.amount(), request.currency()));
        PayoutResponse body = PayoutResponse.from(result.payout());

        if (result.created()) {
            return ResponseEntity.created(URI.create("/api/v1/payouts/" + body.id())).body(body);
        }
        return ResponseEntity.ok(body);
    }

    @GetMapping("/{id}")
    public PayoutResponse get(@PathVariable UUID id) {
        return PayoutResponse.from(payoutService.get(id));
    }
}
