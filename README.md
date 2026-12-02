# WalletLedger

[![CI](https://github.com/JAY1196/walletledger/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/JAY1196/walletledger/actions/workflows/ci.yml)

A production-style financial wallet REST API built with **Java 21, Spring Boot, MySQL and Redis**. WalletLedger focuses on reliable money movement under concurrency, retries and failures, backed by an auditable ledger and automated financial reconciliation.

## Highlights

- **Transactional money movement:** top-ups, withdrawals, transfers and transaction reversals.
- **Concurrency safety:** 2,000 opposite-direction concurrent transfers tested, plus a forced real-MySQL error 1213 deadlock recovery test.
- **Idempotency:** protection against duplicate money-movement requests, including reversal-aware retry behavior.
- **Double-entry ledger:** ledger postings, transaction audit records and outbox events are written in the same database transaction.
- **API security:** JWT bearer authentication and Redis-backed token-bucket rate limiting.
- **Wallet statements (W2):** owner-scoped statements with keyset pagination.
- **Financial reconciliation (W3):** five read-only integrity checks using a consistent database snapshot.
- **Verification:** latest documented clean verification passed 211 tests, with 0 failures, 0 errors and 0 skipped.
- **Load testing:** documented local k6 scenarios completed 6,854 iterations up to 25 virtual users, with 0% reported HTTP failures and zero post-run integrity violations.

## Table of contents

- [Architecture](#architecture)
- [Money-transfer flow](#money-transfer-flow)
- [Technology](#technology)
- [Continuous integration](#continuous-integration)
- [Key design decisions](#key-design-decisions)
- [Prerequisites](#prerequisites)
- [Run with Docker Compose](#run-with-docker-compose)
  - [Health and API documentation](#health-and-api-documentation)
  - [Stop the services](#stop-the-services)
- [Run and test without Dockerizing the application](#run-and-test-without-dockerizing-the-application)
- [REST API](#rest-api)
  - [Example requests using Windows PowerShell](#example-requests-using-windows-powershell)
- [Testing and correctness](#testing-and-correctness)
- [Benchmark results](#benchmark-results)
  - [Test environment](#test-environment)
  - [Latest rerun results](#latest-rerun-results)
  - [Post-benchmark integrity checks](#post-benchmark-integrity-checks)
- [API rate limiting (W1)](#api-rate-limiting-w1)
  - [Rate-limiting limitations](#rate-limiting-limitations)
  - [Running with the benchmark profile](#running-with-the-benchmark-profile)
- [Wallet statements (W2)](#wallet-statements-w2)
  - [W2 database index verification](#w2-database-index-verification)
- [Automated reconciliation (W3)](#automated-reconciliation-w3)
  - [Five reconciliation checks](#five-reconciliation-checks)
  - [Consistent snapshot](#consistent-snapshot)
  - [Scheduling configuration](#scheduling-configuration)
  - [Execution outcomes](#execution-outcomes)
  - [Limitations](#limitations)
- [Security and operational limitations](#security-and-operational-limitations)
- [Next steps](#next-steps)
- [Project status](#project-status)

## Architecture

```mermaid
flowchart TD
    Client[REST client / k6]
    API[Spring Boot REST API]
    Context[User context and request validation]
    Service[Wallet and transfer services]
    Retry[Bounded MySQL deadlock retry]
    DB[(MySQL 8.4)]
    Ledger[Ledger entries]
    Audit[Transaction audit]
    Outbox[Outbox events]
    Redis[(Redis 7)]

    Client --> API
    API --> Context
    Context --> Service
    Service --> Retry
    Retry --> DB
    DB --- Ledger
    DB --- Audit
    DB --- Outbox
    Redis -. Distributed API rate limiting .- API
```

## Money-transfer flow

```mermaid
sequenceDiagram
    participant C as Client
    participant A as Spring Boot API
    participant S as Transfer service
    participant D as MySQL

    C->>A: POST /api/v1/transfers
    A->>A: Validate request and headers
    A->>S: Transfer with caller and idempotency key
    S->>D: Begin transactional money movement
    S->>D: Lock wallets and validate balances
    S->>D: Update balances and write ledger, audit, outbox
    D-->>S: Commit or database error
    Note over S,D: A recognized MySQL 1213 deadlock can be retried within a bounded limit
    S-->>A: Operation result
    A-->>C: HTTP response
```

The exact transaction and locking behavior is implemented in the application services. The diagrams are a high-level overview, not a replacement for the source code.

## Technology

- Java 21
- Spring Boot 4.1.1
- Maven
- MySQL 8.4
- Flyway database migrations
- Redis 7 provisioned through Docker Compose
- Testcontainers for integration testing
- k6 for concurrency and performance experiments
- OpenAPI / Swagger UI

## Continuous integration

GitHub Actions runs `./mvnw -B verify` on pushes to `main` and pull requests targeting `main`, using Temurin Java 21 and Maven dependency caching. The job requires Docker for Testcontainers integration tests and uploads Surefire XML reports as an artifact, including when verification fails. The JWT value used by CI is test-only; production credentials must never be committed.
## Key design decisions

- Store monetary amounts as integer paise rather than floating-point values.
- Generate UUIDs in the application; wallet/user identifiers use the project's database mapping.
- Use MySQL transactions and wallet locking for money movement.
- Require idempotency keys for top-ups, withdrawals, transfers, and reversals.
- Keep ledger entries, transaction audit records, and outbox events in the database transaction.
- Apply bounded retries to recognized MySQL deadlock error 1213.
- Use a separate application database account with restricted permissions; Flyway uses the owner account.
- Keep fraud detection out of this version. The outbox is prepared for future integration, but a fraud engine and outbox publisher are not implemented here.

See [DECISIONS.md](DECISIONS.md) for the fuller record of design decisions and the Module 4C benchmark/integrity notes.

## Prerequisites

- Docker Desktop with Docker Compose
- A local `.env` file configured for this project
- For running the application outside Docker: Java 21 and the Maven wrapper included in the repository
- For running the load tests: k6

Do not commit or share the real `.env` file. Use `.env.example` as the configuration template and fill in the required values locally.

## Run with Docker Compose

From the project root in PowerShell:

```powershell
Copy-Item .env.example .env
# Edit .env and set the required local configuration values.
docker compose config --quiet
docker compose up -d --build
docker compose ps
docker compose logs --tail 100 app
```

The `Copy-Item` command is only for initial setup. If you already have a `.env`, do not overwrite it; edit your existing file instead.

Configured host ports:

| Service | Host port | Purpose |
|---|---:|---|
| Spring Boot API | 8081 | REST API |
| MySQL | 3307 | Database |
| Redis | 6380 | Redis |

The application container depends on its configured service health checks. Confirm the actual service names in `compose.yaml` if your local configuration differs.

### Health and API documentation

When the app is running:

- Readiness: `http://localhost:8081/actuator/health/readiness`
- Swagger UI: `http://localhost:8081/swagger-ui/index.html`

Check the health endpoint and Docker logs if the API does not start. Do not assume the service is ready just because its container exists.

### Stop the services

```powershell
docker compose down
```

This stops and removes the Compose containers and network. It does not intentionally remove named volumes. Do not add `-v` unless you deliberately want to delete the database volume and its data.

## Run and test without Dockerizing the application

Start the required MySQL and Redis services using your configured local setup, then run from the project root:

```powershell
.\mvnw.cmd clean verify
```

The 97-test result is a historical v1.0 checkpoint. An earlier combined working-tree checkpoint passed 113 tests, and the isolated Phase 1 snapshot passed 112 tests. The W1 local full clean verification on 2026-10-31, including the W1 Redis outage fail-open test, passed 159 tests, with 0 failures, 0 errors, and 0 skipped. This is local working-tree evidence; the merged main commit has a separate successful GitHub Actions CI run. The project retains its Surefire `forkCount=0` workaround because removing it caused a fork-startup failure in this environment.

To start Spring Boot from Maven:

```powershell
.\mvnw.cmd spring-boot:run
```

This runs the application through Maven, not from the packaged production JAR.

## REST API

Base URL for the local Docker setup: `http://localhost:8081`

| Method | Endpoint | Purpose |
|---|---|---|
| `POST` | `/api/v1/users` | Register a user with a password |
| `POST` | `/api/v1/auth/login` | Log in and obtain a JWT access token |
| `POST` | `/api/v1/wallets` | Create a wallet for the authenticated caller |
| `GET` | `/api/v1/wallets/{id}/balance` | Retrieve wallet information/balance |
| `POST` | `/api/v1/wallets/{id}/topup` | Top up a wallet |
| `POST` | `/api/v1/wallets/{id}/withdraw` | Withdraw from a wallet |
| `POST` | `/api/v1/transfers` | Transfer funds between wallets |
| `POST` | `/api/v1/transactions/{id}/reverse` | Reverse an eligible completed transaction |
| `GET` | `/api/v1/wallets/{id}/transactions` | Retrieve an owner's paginated wallet statement |

Registration requires `name`, `email`, and `password`. Log in at `/api/v1/auth/login` to obtain a JWT. Protected `/api/**` endpoints require `Authorization: Bearer <token>`; a caller-supplied `X-User-Id` header is not accepted as authentication. Top-ups, withdrawals, transfers, and reversals require an `Idempotency-Key` header. Only the original transaction initiator may reverse an eligible completed transaction.

Amounts are expressed in **paise**. For example, `10000` paise equals INR 100.00.

### Example requests using Windows PowerShell

These examples use `curl.exe` explicitly because PowerShell may otherwise resolve `curl` to a different command.

Set the base URL:

```powershell
$base = 'http://localhost:8081'
```

#### 1. Create a user

```powershell
curl.exe -i -X POST "$base/api/v1/users" `
  -H 'Content-Type: application/json' `
  -d '{"name":"Alice","email":"alice@example.com","password":"ValidPassword123!"}'
```

The endpoint returns `201 Created`. Next, log in with the registered credentials and retain the access token for protected requests:

```powershell
$login = Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/login" `
  -ContentType 'application/json' `
  -Body '{"email":"alice@example.com","password":"ValidPassword123!"}'

$token = $login.accessToken
$authHeader = "Authorization: Bearer $token"
```

#### 2. Create a wallet

```powershell
curl.exe -i -X POST "$base/api/v1/wallets" `
  -H $authHeader
```

Copy the returned wallet UUID:

```powershell
$walletId = 'PASTE-RETURNED-WALLET-UUID-HERE'
```

Create a second user and wallet in the same way if you want to test a transfer between two wallets. Use the actual IDs returned by the API; the example IDs above are placeholders.

#### 3. Check a wallet balance

```powershell
curl.exe -i "$base/api/v1/wallets/$walletId/balance" `
  -H $authHeader
```

#### 4. Retrieve a wallet statement (W2)

Retrieve the newest ledger entries for the authenticated owner's wallet:

```powershell
$statement = Invoke-RestMethod `
  -Method Get `
  -Uri "$base/api/v1/wallets/$walletId/transactions?limit=20" `
  -Headers @{ Authorization = "Bearer $token" }

$statement.items
$statement.next_cursor
```

To retrieve the next page, pass the returned cursor:

```powershell
$cursor = [uri]::EscapeDataString($statement.next_cursor)

$nextPage = Invoke-RestMethod `
  -Method Get `
  -Uri "$base/api/v1/wallets/$walletId/transactions?limit=20&cursor=$cursor" `
  -Headers @{ Authorization = "Bearer $token" }
```


#### 5. Top up a wallet

Use a new idempotency key for a new logical operation:

```powershell
curl.exe -i -X POST "$base/api/v1/wallets/$walletId/topup" `
  -H $authHeader `
  -H 'Idempotency-Key: demo-topup-001' `
  -H 'Content-Type: application/json' `
  -d '{"amountPaise":10000}'
```

This example requests a top-up of INR 100.00.

#### 6. Withdraw from a wallet

```powershell
curl.exe -i -X POST "$base/api/v1/wallets/$walletId/withdraw" `
  -H $authHeader `
  -H 'Idempotency-Key: demo-withdraw-001' `
  -H 'Content-Type: application/json' `
  -d '{"amountPaise":1000}'
```

This example requests a withdrawal of INR 10.00. The wallet must satisfy the service's balance and validation rules.

#### 7. Transfer between wallets

Set the source and destination IDs to two valid wallets owned by the appropriate users:

```powershell
$sourceWalletId = 'PASTE-SOURCE-WALLET-UUID-HERE'
$destinationWalletId = 'PASTE-DESTINATION-WALLET-UUID-HERE'
```

Then submit the transfer:

```powershell
curl.exe -i -X POST "$base/api/v1/transfers" `
  -H $authHeader `
  -H 'Idempotency-Key: demo-transfer-001' `
  -H 'Content-Type: application/json' `
  -d "{`"sourceWalletId`":`"$sourceWalletId`",`"destinationWalletId`":`"$destinationWalletId`",`"amountPaise`":1000}"
```

This example requests a transfer of INR 10.00. Replace the sample idempotency key when initiating a distinct operation. For a retry of the same logical request, reuse the original key and request details.

#### 8. Reverse a completed transaction

Use the original transaction ID returned by a successful top-up, withdrawal, or transfer. The caller must be the original transaction's initiator.

```powershell
$transactionId = "REPLACE-WITH-ORIGINAL-TRANSACTION-UUID"

curl.exe -i -X POST "$base/api/v1/transactions/$transactionId/reverse" `
  -H $authHeader `
  -H 'Idempotency-Key: demo-reversal-001'
```

**Authentication note:** Protected API requests use signed JWT bearer tokens. Treat access tokens as secrets. The 15-minute default token lifetime does not replace production secret rotation, TLS, authorization review, rate limiting, or other operational security controls.

## Testing and correctness

Latest verified Maven build:

| Result | Count |
|---|---:|
| Verification date | 2026-11-28 |
| Tests run | 211 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Build | BUILD SUCCESS |

The test suite covers the project's implemented functionality, including request validation, wallet operations, transfer behavior, idempotency, transaction rollback, ledger/audit/outbox behavior, concurrency and integrity checks. A real MySQL deadlock test forces error `1213` and verifies recovery through the bounded retry executor.

Concurrency and integrity evidence includes:

- High-volume concurrent transfer tests.
- Opposite-direction transfer tests.
- Checks of transaction-level invariants.
- Wallet cached-balance reconciliation against ledger totals.
- A global wallet-balance sum check.
- Tests that detect deliberately corrupted cached balances and missing ledger entries.

These tests establish evidence for the implemented cases; they do not prove correctness under every possible production workload or infrastructure failure.

## Benchmark results

Benchmark conditions (26 October 2026): These local measurements used an Intel Core i5-9300H (4 cores/8 threads), 15.9 GB RAM, and NVMe storage. The application and MySQL ran through Docker Compose, while k6 ran on the same laptop. The application Hikari pool maximum was 10. The hot-pair scenario used 5 constant VUs for 30 seconds against two wallets. The wallet-pool scenario used 10 wallets and ramped through 5 VUs for 30 seconds, 10 VUs for 30 seconds, 25 VUs for 30 seconds, then ramped down to 0 over 10 seconds. Transfers used 1 paise; setup funded each generated wallet with INR 10,000. These are workload-specific local measurements, not production-capacity guarantees. HTTP request metrics include setup requests, whereas iteration counts represent transfer-loop iterations.



### Test environment

| Item | Recorded value |
|---|---|
| CPU | Intel Core i5-9300H, 4 cores / 8 threads |
| RAM | 15.9 GB |
| Storage | NVMe SSD |
| Hikari connection pool | 10 |
| Database | MySQL 8.4 |
| Application launch | Docker Compose |
| Benchmark date | 2026-10-26 |

### Latest rerun results

| Metric | Hot pair | Wallet pool |
|---|---:|---:|
| Workload | 2 wallets | 10 wallets |
| Load pattern | 5 constant VUs, 30 seconds | Ramp up to 25 VUs over 100 seconds |
| Completed iterations | 1,118 | 5,736 |
| HTTP request rate | 34.50 req/s | 56.51 req/s |
| HTTP request failures | 0% | 0% |
| HTTP request duration p90 | 70.86 ms | 114.82 ms |
| HTTP request duration p95 | 87.48 ms | 197.81 ms |
| HTTP request duration p99 | 113.56 ms | 422.21 ms |
| Unexpected 4xx responses | 0 | 0 |
| Unexpected 5xx responses | 0 | 0 |
| Unexpected other responses | 0 | 0 |
| k6 process exit code | 0 | 0 |
| InnoDB deadlock counter | 0 -> 0 | 0 -> 0 |
| SQL integrity checks | 0 violations | 0 violations |

The hot-pair scenario concentrates transfers on two wallets to exercise contention. The wallet-pool scenario distributes transfers across ten wallets and ramps virtual users up to 25.

**Threshold interpretation:** The k6 script defines thresholds for HTTP request failure rate, p95 request duration below 500 ms, and zero unexpected response counts. Both reported runs exited with code 0; their reported p95 values were below 500 ms, and the unexpected response counts were zero. Do not interpret a saved threshold flag in isolation as evidence that a threshold passed.

The latency percentiles and HTTP request rate come from k6's HTTP request metrics, which include setup requests as well as transfer requests. Completed iterations represent executions of the transfer iteration function. These results are specific to this local machine and workload.

### Post-benchmark integrity checks

After both reruns, the four SQL checks reported:

- Transaction-to-ledger violations: 0
- Wallet cached-balance versus ledger mismatches: 0
- Negative USER wallet balances: 0
- Global sum of wallet balances: 0 paise

The InnoDB deadlock counter also remained at zero during each measured run. These checks support the observed results but do not prove correctness under every possible workload or failure condition.


## API rate limiting (W1)

WalletLedger implements Redis-backed token-bucket API rate limiting.

- Login: `POST /api/v1/auth/login`, keyed by the client's remote IP address.
- Money movement: keyed by authenticated user UUID.
- Money-movement POST paths:
  - `/api/v1/wallets/*/topup`
  - `/api/v1/wallets/*/withdraw`
  - `/api/v1/transfers`
  - `/api/v1/transactions/*/reverse`
- Default login bucket: 10 requests per PT1M.
- Default money-movement bucket: 30 requests per PT1M.
- Redis Lua execution makes token consumption atomic.
- Redis server time is used for refill calculations.
- Bucket keys receive an expiry so idle buckets do not remain indefinitely.
- Rate-limit rejections return HTTP 429 with a `Retry-After` header.

### Rate-limiting limitations

1. `POST /api/v1/users` registration is not rate-limited.
2. API paths outside the explicitly configured rate-limit interceptor patterns are not rate-limited.
3. Money-movement rate limiting applies only to POST requests on the four listed paths.
4. Login client identification uses `HttpServletRequest.getRemoteAddr()`.
5. Behind a reverse proxy, multiple clients may appear to share the proxy's IP address.
6. Forwarded IP headers must only be trusted when supplied and sanitized by configured trusted proxies. Arbitrary client-supplied forwarding headers must not be trusted.
7. Redis outage causes rate limiting to fail open. Requests are allowed when Redis is unavailable, preserving availability but temporarily removing rate-limit enforcement.

The benchmark profile raises login and money-movement rate-limit capacities
to 100,000 tokens per minute. It is intended only for isolated local load
testing and must never be used as a production profile.

### Running with the benchmark profile

Start MySQL and Redis, build the application image, and stop the normal
application container:

```powershell
docker compose up -d mysql redis
docker compose build app
docker compose stop app
```

Start the application with both Docker and benchmark profiles:

```powershell
docker compose run --rm --no-deps --service-ports -e SPRING_PROFILES_ACTIVE=docker,benchmark app
```

Keep this terminal running and execute the k6 scenarios from a second
PowerShell terminal. The application remains available at the configured
host port.

Press Ctrl+C to stop the temporary benchmark application. The normal
Docker profile remains the default for regular application startup.

## Wallet statements (W2)

`GET /api/v1/wallets/{id}/transactions` returns a paginated ledger statement for a wallet owned by the authenticated caller.

- JWT-protected; wallet ownership is checked against the authenticated user.
- Requests for another user's wallet and SYSTEM wallets return `404 NOT_FOUND`.
- Keyset pagination uses the monotonically increasing `ledger_entries.id`, newest first.
- Default page size is 20; maximum page size is 100.
- The opaque URL-safe cursor encodes the last returned ledger-entry position. It does not contain a wallet ID.
- Every page request is independently scoped to the requested wallet after ownership validation.
- Invalid cursors and invalid limits return `400 BAD_REQUEST`.
- A joined statement query retrieves ledger entries, transaction details, and counterparty information. There are no per-entry transaction or wallet lookups.
- SYSTEM wallet identifiers are hidden from the counterparty field and represented as null.
- The `status` field represents the transaction's current status, not a separate status belonging to the individual ledger entry.
- Reversals appear as separate ledger entries. The original transaction reflects its `REVERSED` status.
- The W2 GET endpoint is JWT-protected but is not included in the W1 POST rate-limiting rules.
- Pagination is not a database snapshot. Entries inserted after a page is read do not move the existing cursor; a fresh first-page request can show them.

### W2 database index verification

The existing `idx_ledger_wallet_cursor` index covers `(wallet_id ASC, id DESC)`. No new database migration was required.

Live MySQL 8.4.11 verification on 2026-11-02:

- `SHOW INDEX FROM ledger_entries` confirmed the composite index and its column order.
- First-page `EXPLAIN` selected `idx_ledger_wallet_cursor` with `ref` access.
- Cursor-page `EXPLAIN` selected the same index with `range` access.
- Neither execution plan reported `Using filesort`.
- Transaction and wallet joins used `eq_ref` primary-key lookups.

These are observed local execution plans, not a production performance guarantee.
## Automated reconciliation (W3)

WalletLedger includes a read-only SQL reconciliation process covering five financial integrity checks.

### Five reconciliation checks

1. **Transaction-to-ledger:** COMPLETED and REVERSED transactions must have at least two ledger entries, equal debit and credit totals, and debit total equal to transaction amount.
2. **Reversal consistency:** Detects invalid original/reversal status, missing or duplicate completed reversals, amount mismatches, reversal chains, and mismatched opposite ledger entries.
3. **Wallet-to-ledger:** Compares cached wallet balances with ledger-derived balances, including wallets without ledger entries.
4. **Negative USER wallet:** Detects negative USER wallet balances. SYSTEM wallets are excluded.
5. **Global balance:** Requires the sum of all wallet balances, including SYSTEM wallets, to equal zero.

### Consistent snapshot

All five checks use the same JDBC connection and REPEATABLE READ, read-only transaction. InnoDB establishes the consistent-read snapshot at the first consistent read.

A controlled concurrency test verifies that a concurrent wallet update after that read does not change the snapshot observed by the remaining checks. This demonstrates the tested scenario, not universal prevention of false positives.

### Scheduling configuration

Scheduling is disabled by default. The default cron schedule is hourly.

| Environment variable | Default |
|---|---|
| WALLETLEDGER_RECONCILIATION_ENABLED | false |
| WALLETLEDGER_RECONCILIATION_CRON | 0 0 * * * * |
| WALLETLEDGER_RECONCILIATION_LOCK_NAME | walletledger:scheduled-reconciliation |
| WALLETLEDGER_RECONCILIATION_LOCK_TIMEOUT_SECONDS | 0 |

Local Docker Compose, GitHub Actions CI, and the test profile keep scheduling disabled.

For EC2 connected to Amazon RDS, scheduling can be enabled using the application environment variables above. The RDS datasource endpoint and credentials must be configured separately.

### Execution outcomes

- SUCCESS: checks completed without violations.
- VIOLATIONS_FOUND: checks completed and detected violations.
- FAILED: reconciliation execution failed.

A MySQL named lock prevents overlapping scheduled runs across application instances.

### Limitations

- Detect-only: no automatic financial repair.
- No alerting or reconciliation results REST endpoint.
- Query runtime grows with ledger and transaction data size.
- Reconciliation history retention and automated cleanup are not implemented.
- The controlled snapshot test does not prove universal protection against false positives.

## Security and operational limitations

- JWT bearer authentication and Redis-backed API rate limiting are implemented; production hardening, including secret rotation, TLS enforcement, rate-limit monitoring and proxy configuration, and a security review, remains necessary.
- A shared system wallet can become a contention hotspot.
- The benchmarks ran on a single machine; they are not distributed production benchmarks.
- Redis supports distributed API rate limiting; MySQL remains authoritative for balances, ledger entries, and transaction state.
- Outbox events are recorded, but a production outbox publisher and delivery/retry workflow are not implemented.
- No fraud detection engine is included in this version.
- Transaction reversals are implemented in Phase 1; the owner-scoped wallet statement API is implemented in W2.
- Production deployment still requires proper identity, authorization, secrets management, monitoring, operational recovery procedures and security review.

## Next steps

1. Harden authentication and authorization for production deployment, including secret rotation, TLS, and security review.
2. Implement an outbox publisher with reliable delivery, retries and observability.
3. Harden and monitor the implemented API rate limiting in production.
4. Review and extend statement API observability and operational monitoring where needed.
5. Rerun the k6 scenarios in a dedicated environment using the packaged Docker application, and document the environment and limits.
6. Keep fraud detection as a separate future project that consumes published events; do not add synchronous fraud logic to WalletLedger.

## Project status

WalletLedger's current implemented scope includes transactional wallet operations, reversal-aware idempotent money movement, ledger/audit/outbox recording, bounded deadlock retry, JWT bearer authentication, Redis-backed token-bucket API rate limiting with tested fail-open behavior during Redis outages, owner-scoped W2 wallet statements with keyset pagination, and W3 automated read-only financial reconciliation using a consistent REPEATABLE READ snapshot.

The latest local full clean verification on 2026-11-28 passed 211 tests, with 0 failures, 0 errors, and 0 skipped. GitHub Actions CI also completed successfully for the release commit. These results provide verification evidence for the tested cases, not a guarantee of correctness under every production workload or infrastructure failure.

The repository is published on GitHub for review and demonstration. The implemented scope, verification evidence, and known limitations are documented above. Benchmark results are local observations and do not establish production capacity.
