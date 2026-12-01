package io.github.mojtaba98mz.payouts.payout;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Plain SQL on purpose: the correctness guarantees of this service live in these statements
 * (a UNIQUE constraint and status-guarded UPDATEs), so they should be visible rather than generated.
 *
 * <p>No method holds a row lock or an open transaction while application code runs; every statement
 * is a single atomic step that either wins or reports that it lost.
 */
@Repository
public class PayoutRepository {

    private final JdbcClient jdbc;

    public PayoutRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Inserts the payout unless the idempotency key already exists.
     *
     * @return the inserted payout, or empty if another request already owns the key
     */
    public Optional<Payout> insertIfAbsent(UUID id, CreatePayoutCommand command, String requestHash) {
        return jdbc.sql("""
                        INSERT INTO payouts (id, idempotency_key, request_hash, account_id, amount, currency,
                                             status, attempts, created_at, updated_at)
                        VALUES (:id, :idempotencyKey, :requestHash, :accountId, :amount, :currency,
                                'PENDING', 0, now(), now())
                        ON CONFLICT (idempotency_key) DO NOTHING
                        RETURNING *
                        """)
                .param("id", id)
                .param("idempotencyKey", command.idempotencyKey())
                .param("requestHash", requestHash)
                .param("accountId", command.accountId())
                .param("amount", command.amount())
                .param("currency", command.currency())
                .query(PayoutRepository::mapPayout)
                .optional();
    }

    public Optional<Payout> findById(UUID id) {
        return jdbc.sql("SELECT * FROM payouts WHERE id = :id")
                .param("id", id)
                .query(PayoutRepository::mapPayout)
                .optional();
    }

    public Optional<Payout> findByIdempotencyKey(String idempotencyKey) {
        return jdbc.sql("SELECT * FROM payouts WHERE idempotency_key = :key")
                .param("key", idempotencyKey)
                .query(PayoutRepository::mapPayout)
                .optional();
    }

    public List<UUID> findPendingIds(int limit) {
        return jdbc.sql("SELECT id FROM payouts WHERE status = 'PENDING' ORDER BY updated_at LIMIT :limit")
                .param("limit", limit)
                .query((rs, rowNum) -> rs.getObject("id", UUID.class))
                .list();
    }

    /**
     * PENDING -> PROCESSING. Exactly one concurrent caller gets a row back; everyone else gets empty.
     *
     * @return the attempt number of the winning claim, or empty if the payout was not PENDING
     */
    public Optional<Integer> claimForSettlement(UUID id) {
        return jdbc.sql("""
                        UPDATE payouts
                           SET status = 'PROCESSING', attempts = attempts + 1, updated_at = now()
                         WHERE id = :id AND status = 'PENDING'
                        RETURNING attempts
                        """)
                .param("id", id)
                .query((rs, rowNum) -> rs.getInt("attempts"))
                .optional();
    }

    /** PROCESSING -> SETTLED. Returns {@code false} if the payout was no longer PROCESSING. */
    public boolean markSettled(UUID id, String providerReference) {
        return jdbc.sql("""
                        UPDATE payouts
                           SET status = 'SETTLED', provider_reference = :reference, updated_at = now()
                         WHERE id = :id AND status = 'PROCESSING'
                        """)
                .param("id", id)
                .param("reference", providerReference)
                .update() == 1;
    }

    /** PROCESSING -> PENDING (retry later) or PROCESSING -> FAILED (give up). */
    public boolean releaseAfterFailure(UUID id, PayoutStatus next) {
        if (next != PayoutStatus.PENDING && next != PayoutStatus.FAILED) {
            throw new IllegalArgumentException("A failed settlement can only move to PENDING or FAILED, not " + next);
        }
        return jdbc.sql("""
                        UPDATE payouts
                           SET status = :next, updated_at = now()
                         WHERE id = :id AND status = 'PROCESSING'
                        """)
                .param("id", id)
                .param("next", next.name())
                .update() == 1;
    }

    /**
     * Returns payouts stuck in PROCESSING (the worker crashed between claim and completion) to PENDING.
     * Re-running them is safe because the provider call is keyed by the payout id.
     */
    public int reclaimStuck(Duration processingTimeout) {
        return jdbc.sql("""
                        UPDATE payouts
                           SET status = 'PENDING', updated_at = now()
                         WHERE status = 'PROCESSING'
                           AND updated_at < now() - make_interval(secs => :timeoutSeconds)
                        """)
                .param("timeoutSeconds", (double) processingTimeout.toSeconds())
                .update();
    }

    private static Payout mapPayout(ResultSet rs, int rowNum) throws SQLException {
        return new Payout(
                rs.getObject("id", UUID.class),
                rs.getString("idempotency_key"),
                rs.getString("request_hash"),
                rs.getString("account_id"),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                PayoutStatus.valueOf(rs.getString("status")),
                rs.getString("provider_reference"),
                rs.getInt("attempts"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }
}
