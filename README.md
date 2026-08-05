# Payment Service

A production-grade payments and double-entry ledger API, built to demonstrate the
engineering practices used on real enterprise delivery teams — not just working code,
but the branching model, quality gates, pipelines and operational tooling around it.

[![CI](https://github.com/Subharjun/payment-service/actions/workflows/ci.yml/badge.svg)](https://github.com/Subharjun/payment-service/actions/workflows/ci.yml)

**Stack:** Java 25 · Spring Boot 4.0.7 · PostgreSQL 17 · Flyway · Testcontainers · Docker · GitHub Actions

---

## New here? Start with the docs

| Document | What it covers |
|---|---|
| **[docs/ONBOARDING.md](docs/ONBOARDING.md)** | How a ticket becomes production code. Read this first. |
| [docs/BRANCHING.md](docs/BRANCHING.md) | Branching model, commit conventions, release and hotfix flow |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Layers, the money model, and why each decision was made |
| [docs/RUNBOOK.md](docs/RUNBOOK.md) | On-call: what to do when it breaks at 2am |

---

## Run it locally

```bash
# Everything, production-shaped, in one command
docker compose up --build

# Swagger UI      http://localhost:8080/swagger-ui.html
# Health          http://localhost:8080/actuator/health
# Credentials     payments-api / dev-password
```

Running from source instead (needs a local Postgres on 5432):

```bash
./mvnw spring-boot:run
```

## Build and test

```bash
./mvnw verify          # format check + unit tests + integration tests + coverage gate
./mvnw surefire:test   # unit tests only (fast, no Docker)
./mvnw spotless:apply  # auto-fix formatting before pushing
```

Integration tests start a real PostgreSQL container via Testcontainers, so **Docker must be running**.

---

## Try the API

```bash
AUTH='-u payments-api:dev-password'
BASE=http://localhost:8080/api/v1

# Open two accounts
ALICE=$(curl -s $AUTH -X POST $BASE/accounts -H 'Content-Type: application/json' \
  -d '{"accountNumber":"ACC000000001","ownerName":"Alice","currency":"INR","openingBalance":"5000.00"}' \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')

BOB=$(curl -s $AUTH -X POST $BASE/accounts -H 'Content-Type: application/json' \
  -d '{"accountNumber":"ACC000000002","ownerName":"Bob","currency":"INR","openingBalance":"1000.00"}' \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')

# Transfer money
curl -s $AUTH -X POST $BASE/transfers \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: pay-001' \
  -d "{\"sourceAccountId\":\"$ALICE\",\"destinationAccountId\":\"$BOB\",\"amount\":\"250.75\",\"currency\":\"INR\"}"

# Send the SAME request again — the money moves only once
curl -s $AUTH -X POST $BASE/transfers \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: pay-001' \
  -d "{\"sourceAccountId\":\"$ALICE\",\"destinationAccountId\":\"$BOB\",\"amount\":\"250.75\",\"currency\":\"INR\"}"

# Statement
curl -s $AUTH $BASE/accounts/$ALICE/statement
```

---

## What makes this "production ready"

These are the differences between a college project and something a bank would run.

| Concern | How it is handled | Why it matters |
|---|---|---|
| **Money precision** | `long` minor units (paise); `BigDecimal` only at the API edge; `double` banned | `0.1 + 0.2 != 0.3` in floating point. In a ledger that error becomes missing money. |
| **Retry safety** | Mandatory `Idempotency-Key`, enforced by a UNIQUE index | A customer's phone retrying must not debit them twice. |
| **Concurrency** | `SELECT … FOR UPDATE`, locks acquired in UUID order | Prevents both overdraft-by-race and deadlock between opposing transfers. |
| **Auditability** | Append-only double-entry ledger; every transfer writes a DEBIT and a CREDIT | Regulators ask you to prove no money was lost. Sums must equal zero. |
| **Self-monitoring** | `ledgerBalance` health indicator fails if the books do not balance | Detects a money-losing bug in seconds, not at month-end reconciliation. |
| **Schema control** | Flyway migrations; Hibernate set to `validate`, never `update` | Letting an ORM alter production tables at startup destroys data. |
| **Failure modes** | RFC 7807 responses, stable `errorCode`s, no stack traces to clients | Clients can code against errors; attackers learn nothing. |
| **Traceability** | `X-Correlation-Id` on every request and log line | Turns a customer complaint into one grep. |
| **Secrets** | Read from environment; production has no defaults and refuses to boot without them | A missing secret should crash the pod, not silently run insecure. |
| **Quality gates** | Spotless formatting + 80% line / 70% branch coverage, enforced in the build | The build says no, so no human has to. |

Current coverage: **96.3% line / 88.0% branch** across 90 tests.

---

## Project layout

```
src/main/java/com/subharjun/paymentservice/
├── config/       Security, OpenAPI, correlation-id filter
├── domain/       Entities and the Money value logic — the business rules live here
├── repository/   Spring Data JPA, including the pessimistic-lock query
├── service/      Transaction orchestration, idempotency, health indicator
├── web/          REST controllers, DTOs, RFC 7807 exception handler
└── exception/    Domain exceptions with stable error codes

src/main/resources/db/migration/   Flyway versioned SQL
src/test/java/…/integration/       Testcontainers-backed tests, incl. concurrency
.github/workflows/                 CI and CD pipelines
```

## License

MIT
