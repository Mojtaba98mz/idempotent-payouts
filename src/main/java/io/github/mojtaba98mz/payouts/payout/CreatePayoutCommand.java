package io.github.mojtaba98mz.payouts.payout;

import java.math.BigDecimal;

public record CreatePayoutCommand(String idempotencyKey, String accountId, BigDecimal amount, String currency) {
}
