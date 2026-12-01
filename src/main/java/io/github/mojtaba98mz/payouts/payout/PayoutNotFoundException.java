package io.github.mojtaba98mz.payouts.payout;

import java.util.UUID;

public class PayoutNotFoundException extends RuntimeException {

    public PayoutNotFoundException(UUID id) {
        super("Payout " + id + " not found");
    }
}
