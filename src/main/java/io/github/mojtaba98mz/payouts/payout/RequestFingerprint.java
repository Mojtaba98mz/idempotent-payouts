package io.github.mojtaba98mz.payouts.payout;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Stable SHA-256 fingerprint of the business fields of a payout request.
 * Stored next to the idempotency key so a replay can be told apart from a key reused for a different request.
 */
public final class RequestFingerprint {

    private RequestFingerprint() {
    }

    public static String of(CreatePayoutCommand command) {
        String canonical = String.join("|",
                command.accountId(),
                // 100, 100.0 and 100.00 are the same amount and must produce the same fingerprint
                command.amount().stripTrailingZeros().toPlainString(),
                command.currency().toUpperCase(Locale.ROOT));
        return sha256(canonical);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
