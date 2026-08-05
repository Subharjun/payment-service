# Architecture

## Layers

A classic layered structure — the shape you will meet on most enterprise Spring
projects. Dependencies point strictly downward; nothing below ever imports from above.

```
    HTTP
      │
┌─────▼──────────────────────────────────────────────┐
│  web/          Controllers, DTOs, exception handler │  HTTP concerns only.
│                                                     │  No business rules here.
├─────────────────────────────────────────────────────┤
│  service/      TransferService  → idempotency       │  Orchestration and
│                TransferExecutor → @Transactional    │  transaction boundaries.
│                AccountService                       │
├─────────────────────────────────────────────────────┤
│  domain/       Account, Transfer, LedgerEntry, Money│  The business rules.
│                                                     │  No Spring, no HTTP.
├─────────────────────────────────────────────────────┤
│  repository/   Spring Data JPA interfaces           │  Persistence only.
└─────▲───────────────────────────────────────────────┘
      │
  PostgreSQL  (schema owned by Flyway)
```

**Why keep rules in `domain/`?** `Account.debit()` refuses to overdraw regardless of
which service calls it. Rules enforced in the controller are enforced only on the path
you remembered; rules on the entity are enforced everywhere.

---

## The money model

Money is stored as **`long` in minor units** — paise for INR, cents for USD.

```java
250.75 INR  ──Money.toMinor()──►  25075  (stored)
25075       ──Money.toMajor()──►  250.75 (returned)
```

`BigDecimal` appears only at the API boundary. `double` and `float` appear nowhere,
because `0.1 + 0.2 == 0.30000000000000004` and in a ledger that error compounds into
money that cannot be accounted for. There is a test asserting exactly this in
[`MoneyTest`](../src/test/java/com/subharjun/paymentservice/domain/MoneyTest.java).

Amounts with more precision than the currency allows are **rejected, not rounded**.
Silently turning a request for `10.999` into `11.00` charges the customer money they
never authorised.

---

## Double-entry ledger

Every completed transfer writes exactly two append-only rows:

| transfer | account | direction | amount | balance_after |
|---|---|---|---|---|
| `t-1` | Alice | DEBIT | 25075 | 474925 |
| `t-1` | Bob | CREDIT | 25075 | 125075 |

Summing every entry as *credit positive, debit negative* must always give **zero**.
`LedgerBalanceHealthIndicator` runs that query and reports `DOWN` at
`/actuator/health` if it ever doesn't — so a money-losing bug shows up in monitoring
within seconds instead of at month-end reconciliation.

Ledger rows are never updated or deleted. An audit trail you can edit is not an audit
trail; corrections are made by writing a new, opposing entry.

---

## Idempotency

```
POST /transfers  +  Idempotency-Key: pay-001
        │
        ├─ key unseen ─────────────► execute, insert (UNIQUE index)
        ├─ key seen, same request ─► return the original result   (money moves once)
        └─ key seen, different ────► 409 IDEMPOTENCY_KEY_REUSED
```

The guarantee comes from a **UNIQUE constraint on `idempotency_key`**, not from a
check in Java. A "check then act" in application code has a window between the check
and the insert; under concurrent retries two requests both pass the check. The database
constraint has no such window.

When a concurrent duplicate loses the race it receives a `DataIntegrityViolationException`,
which `TransferService` catches and converts into a replay of the winner's result. That
is why `TransferService` is deliberately **not** `@Transactional` — a transaction marked
rollback-only cannot then read the winning row back.

---

## Concurrency

Two independent hazards, two distinct mitigations.

**1. Lost update / overdraft.** Solved with `SELECT … FOR UPDATE`
(`AccountRepository.findByIdForUpdate`). Without it, ten concurrent withdrawals all read
the same balance, all conclude they are affordable, and the account goes negative.

**2. Deadlock.** Solved by acquiring locks in a **globally consistent order** — lowest
account UUID first, always:

```java
boolean sourceLocksFirst = sourceId.compareTo(destinationId) < 0;
```

If A→B locked A-then-B while B→A locked B-then-A, each transaction would hold the lock
the other needs. Ordering every acquisition identically makes the cycle impossible.

Both behaviours are proven in
[`TransferConcurrencyIT`](../src/test/java/com/subharjun/paymentservice/integration/TransferConcurrencyIT.java)
with genuinely concurrent threads, not sequential calls.

### Defence in depth

The database also carries `CHECK (balance_minor >= 0)`. If a future code change breaks
the application-level check, Postgres still refuses the write. Two independent layers
must both fail before money is wrong.

---

## Schema management

Flyway owns the schema. Hibernate is set to `ddl-auto: validate` — it verifies the
schema matches the entities at startup and refuses to boot on a mismatch, but never
alters anything.

> This is not theoretical. During development this exact setting caught a migration
> declaring `CHAR(3)` while the entity expected `VARCHAR(3)`. It failed at startup
> instead of behaving strangely in production.

**Never edit an applied migration.** Flyway records a checksum; changing the file makes
the application refuse to start. Always add a new `V<n>__description.sql`.

**Migrations must be backward compatible.** During a rolling deploy, old and new code
run simultaneously against the same database. Dropping a column the old version still
reads takes production down mid-rollout. Expand first (add the new column, write to
both), contract in a later release.

---

## Cross-cutting concerns

**Correlation IDs.** `CorrelationIdFilter` assigns every request an `X-Correlation-Id`,
puts it in the SLF4J MDC so it appears on every log line, echoes it in the response, and
clears it in a `finally` block — thread pools reuse threads, and a leaked MDC value
would mislabel an unrelated request.

**Error responses.** RFC 7807 `application/problem+json` with a stable `errorCode`.
Codes are a contract: client teams write logic against `INSUFFICIENT_FUNDS`, so the
string cannot change even though the human-readable message can. 4xx are logged at WARN
(expected business outcomes), 5xx at ERROR (genuine incidents) — otherwise the on-call
dashboard drowns in "customer had insufficient funds".

**Security.** HTTP Basic over a stateless API, BCrypt-hashed, credentials from the
environment. Health and Swagger are public (Kubernetes probes need them); the rest of
actuator requires `ROLE_OPS` because `/actuator/env` leaks configuration. CSRF is
disabled *because* the API is stateless and header-authenticated — with no cookies there
is no CSRF vector.

*Production upgrade path:* OAuth2 / JWT with short-lived tokens, mTLS between services,
and secrets from Vault or AWS Secrets Manager rather than environment variables.

---

## Key configuration decisions

| Setting | Value | Why |
|---|---|---|
| `spring.jpa.open-in-view` | `false` | The default `true` holds a DB connection for the entire response, including JSON serialisation. Under load the pool exhausts and the service stalls. |
| `spring.jpa.hibernate.ddl-auto` | `validate` | Flyway owns the schema |
| `server.shutdown` | `graceful` | Finish in-flight payments before the pod terminates |
| `server.error.include-stacktrace` | `never` | Stack traces in responses are information disclosure |
| `hikari.connection-timeout` | `3000` | Fail fast rather than pile up blocked threads |
| `spring.threads.virtual.enabled` | `true` | Java 25 virtual threads — cheap blocking I/O at high concurrency |

---

## Known limitations

Honest scope boundaries for a demonstration service:

- **No FX.** Cross-currency transfers are rejected rather than converted.
- **In-memory users.** Real deployments need a proper identity provider.
- **Single database.** No sharding or read replicas; fine to roughly 10k TPS on one Postgres.
- **Synchronous transfers.** A real payments rail is asynchronous with a state machine
  (`PENDING → SENT → SETTLED`) and reconciliation against the counterparty.
- **No rate limiting.** Would sit at the API gateway in production.
- **Idempotency keys are never expired.** The table grows forever; production would
  archive keys older than ~24 hours.
