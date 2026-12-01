package io.github.mojtaba98mz.payouts.payout;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class RequestFingerprintTest {

    @Test
    void sameAmountWithDifferentScaleHasTheSameFingerprint() {
        String a = RequestFingerprint.of(command("100", "EUR"));
        String b = RequestFingerprint.of(command("100.0000", "eur"));

        assertThat(a).isEqualTo(b);
    }

    @Test
    void differentAmountHasADifferentFingerprint() {
        String a = RequestFingerprint.of(command("100", "EUR"));
        String b = RequestFingerprint.of(command("100.01", "EUR"));

        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void idempotencyKeyIsNotPartOfTheFingerprint() {
        CreatePayoutCommand first = new CreatePayoutCommand("key-1", "acc-1", new BigDecimal("10"), "EUR");
        CreatePayoutCommand second = new CreatePayoutCommand("key-2", "acc-1", new BigDecimal("10"), "EUR");

        assertThat(RequestFingerprint.of(first)).isEqualTo(RequestFingerprint.of(second));
    }

    @Test
    void fingerprintIsHexEncodedSha256() {
        assertThat(RequestFingerprint.of(command("1", "EUR"))).matches("[0-9a-f]{64}");
    }

    private static CreatePayoutCommand command(String amount, String currency) {
        return new CreatePayoutCommand("key", "acc-1", new BigDecimal(amount), currency);
    }
}
