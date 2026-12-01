# idempotent-payouts

[![CI](https://github.com/Mojtaba98mz/idempotent-payouts/actions/workflows/ci.yml/badge.svg)](https://github.com/Mojtaba98mz/idempotent-payouts/actions/workflows/ci.yml)

A payout service that settles every payout **exactly once** — under client retries, Kafka redelivery,
many concurrent workers, and crashes in the middle of a transfer.

Java 21 · Spring Boot 3.5 · PostgreSQL · Redis · Kafka · Flyway · Testcontainers

> This is a distilled, standalone version of patterns I used in production on the backend of a
> precious-metals trading platform, where a duplicated payout means real money leaving twice.

## The problem

A payout can be triggered more than once for perfectly normal reasons:

- a mobile client times out and retries the HTTP request,
- Kafka redelivers a record after a rebalance or a crash before the offset commit,
- several instances of the service poll the same pending payouts,
- a worker dies after calling the bank but before recording the result.

Each of these must still produce **one** transfer.

## The design: four layers, one invariant

```mermaid
flowchart LR
    C[Client / upstream service] -->|"POST + Idempotency-Key"| API
    K[(Kafka<br/>payouts.requested)] -->|at-least-once| L[Listener]
    API --> S[PayoutService]
    L --> S
    S -->|"INSERT ... ON CONFLICT DO NOTHING"| DB[(PostgreSQL<br/>UNIQUE idempotency_key)]
    W[Scheduler<br/>on every instance] --> CO[SettlementCoordinator]
    CO -->|"SET NX PX + token"| R[(Redis lock)]
    CO --> ST[PayoutSettler]
    ST -->|"UPDATE ... WHERE status = 'PENDING'"| DB
    ST -->|"transfer(key = payout id)"| P[Payment provider]
```

| Layer | Mechanism | What it is for |
|---|---|---|
| 1. Intake | `UNIQUE (idempotency_key)` + `INSERT ... ON CONFLICT DO NOTHING` | One request → one payout row, whether it came over HTTP or Kafka |
| 2. Contention | Redis lock (`SET NX PX`, release by token via Lua) | Keeps competing workers away from the database. **An optimisation, not a guarantee** |
| 3. Correctness | Status-guarded `UPDATE ... WHERE id = ? AND status = 'PENDING'` | Exactly one worker can claim a payout. This is the invariant |
| 4. Recovery | Provider call keyed by payout id + reclaim of stuck `PROCESSING` rows | A crash between "called the bank" and "recorded it" cannot cause a second transfer |

### Why not just a lock?

A lease-based lock cannot promise mutual exclusion. The lease can expire while the holder is still working
(a long GC pause is enough), and Redis replication is asynchronous, so a failover can hand the same lock out twice.
The lock here only reduces load; `SettlementIntegrationTest#settlesExactlyOnceUnderConcurrencyEvenWithoutTheLock`
proves the service stays correct with the lock removed entirely.

### Why not `SELECT ... FOR UPDATE`?

At intake the row does not exist yet, so there is nothing to lock — two "check, then insert" transactions both pass.
During settlement, a row lock would be held across the HTTP call to the provider, which is how connection pools die
under load. Every statement here is a single atomic step that either wins or learns that it lost,
and no transaction is open while the provider is called.

### Idempotency-Key semantics

| Request | Response |
|---|---|
| First request with a key | `201 Created` |
| Same key, same body (`100` and `100.00` count as the same) | `200 OK`, the original payout |
| Same key, different body | `422 Unprocessable Entity` — a client bug, surfaced instead of hidden |
| No key | `400 Bad Request` |

## Payout lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> PROCESSING: claim (one winner)
    PROCESSING --> SETTLED: provider confirmed
    PROCESSING --> PENDING: provider failed, attempts left
    PROCESSING --> PENDING: stuck past timeout (worker crashed)
    PROCESSING --> FAILED: attempts exhausted
```

## Tests that prove it

All integration tests run against real PostgreSQL, Redis and Kafka via Testcontainers.

| Test | Proves |
|---|---|
| `PayoutApiIntegrationTest#concurrentRetriesWithTheSameKeyCreateExactlyOnePayout` | 20 simultaneous identical requests → one `201`, nineteen `200`, one row |
| `SettlementIntegrationTest#settlesExactlyOnceUnderConcurrencyEvenWithoutTheLock` | 16 workers, no lock → provider called exactly once |
| `SettlementIntegrationTest#lockKeepsCompetingWorkersAwayFromTheDatabase` | With the lock, competing workers are turned away before touching the database |
| `SettlementIntegrationTest#providerFailureReturnsThePayoutToPendingAndTheRetrySucceeds` | Failures are retried; still one executed transfer |
| `RedisDistributedLockIntegrationTest#holderWhoseLeaseExpiredCannotReleaseTheNextHoldersLock` | Release-by-token: an expired holder cannot delete someone else's lock |
| `PayoutRequestListenerIntegrationTest#redeliveredEventsCreateASinglePayout` | Three copies of the same Kafka event → one payout |

## Running it

Requirements: Java 21, Maven, Docker.

```bash
# all tests (Docker must be running)
mvn verify

# run the service against local infrastructure
docker compose up -d
mvn spring-boot:run
```

```bash
curl -i -X POST localhost:8080/api/v1/payouts \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: withdrawal-001' \
  -d '{"accountId":"acc-42","amount":1250.00,"currency":"EUR"}'

# run it again: 200 OK and the same payout id
```

Within a second the scheduler settles it; `GET /api/v1/payouts/{id}` then shows `SETTLED` with a provider reference.

## Trade-offs and what I would add next

- **Transactional outbox** for a `payout.settled` event, so the state change and the event are published atomically.
- **`FOR UPDATE SKIP LOCKED`** to let each instance pick a disjoint batch of pending payouts. It would replace the
  Redis lock for this particular job; Redis stays useful when the contended resource is not a database row.
- **Fencing tokens** if a downstream system ever has to reject writes from a holder whose lock expired.
- **Dead-letter topic** for malformed events instead of logging and skipping them.

## Project layout

```
src/main/java/io/github/mojtaba98mz/payouts
├── api/          REST controller, request/response records, problem details
├── payout/       domain records, idempotent intake, SQL repository
├── settlement/   claim → transfer → complete, Redis-coordinated scheduler
├── lock/         Redis lock with token-checked release
├── provider/     payment provider port + simulated implementation
└── messaging/    Kafka consumer for payout requests
```

---

**Mojtaba Zamandi** — Senior Java Backend Engineer ·
[LinkedIn](https://www.linkedin.com/in/mojtaba-zamandi)
