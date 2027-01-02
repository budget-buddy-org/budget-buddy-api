# Budget Buddy API

[![CI](https://github.com/budget-buddy-org/budget-buddy-api/actions/workflows/ci.yaml/badge.svg)](https://github.com/budget-buddy-org/budget-buddy-api/actions/workflows/ci.yaml)
[![Release](https://img.shields.io/github/v/release/budget-buddy-org/budget-buddy-api)](https://github.com/budget-buddy-org/budget-buddy-api/releases)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=budget-buddy-org_budget-buddy-api&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=budget-buddy-org_budget-buddy-api)

REST API for personal budget management. Built with Spring Boot 4 and PostgreSQL.

## Tech Stack

- **Java 25** / Spring Boot 4
- **Spring Data JDBC** + PostgreSQL
- **Spring Security** — stateless OIDC resource server with JWT validation
- **Liquibase** — database migrations
- **Budget Buddy Contracts** — external OpenAPI-based contracts
- **Testcontainers** — integration tests
- **Docker** — containerized deployment

## Prerequisites

- Java 25 (the default for the convention plugin and shared CI)
- Docker & Docker Compose
- GitHub Packages authentication (see [Building](#building))

## Running Locally

The project uses Spring Docker Compose — PostgreSQL starts automatically when you run the app.

```bash
# Clone the repository
git clone https://github.com/budget-buddy-org/budget-buddy-api.git
cd budget-buddy-api

# Set OIDC configuration (required for JWT validation)
export OIDC_ISSUER_URI=https://<your-auth-server-host>
export OIDC_AUDIENCES=https://<your-oidc-audiences>
export OIDC_ALLOWED_CLIENT_IDS="your-local-web-client-id"

# Run with dev profile
./gradlew bootRun --args='--spring.profiles.active=dev'
```

The API listens on `http://localhost:8080` by default. Set `SERVER_PORT` to change the local port.

## Running with Docker Compose

```bash
# Copy and fill in environment variables
cp .env.example .env

# Start all services
docker compose up -d

# View logs
docker compose logs -f app
```

The `prod` profile uses forwarded headers to resolve the external scheme and host. Only expose the API through a trusted proxy that overwrites these headers.

### Environment Variables

| Variable                 | Description                                                            |
|--------------------------|------------------------------------------------------------------------|
| `BUDGET_BUDDY_API_IMAGE` | Docker image (e.g. `ghcr.io/username/budget-buddy-api:latest`)         |
| `SPRING_PROFILES_ACTIVE` | Spring profile (`prod`)                                                |
| `DB_NAME`                | PostgreSQL database name                                               |
| `DB_USER`                | PostgreSQL username                                                    |
| `DB_PASSWORD`            | PostgreSQL password                                                    |
| `OIDC_ISSUER_URI`        | OIDC issuer URI for JWT validation (e.g. `https://<auth-server-host>`) |
| `OIDC_ALLOWED_CLIENT_IDS` | Required comma-separated OAuth client IDs allowed to call the API |
| `OIDC_AUDIENCES`         | Expected JWT audience(s) (e.g. `https://<your-oidc-audiences>`)        |

## API

### Authentication

Authentication is handled by an external OIDC provider. The API is a stateless resource server that validates JWTs using the JWKS endpoint discovered from `OIDC_ISSUER_URI`.

- **Issuer & audience validation** — JWTs are verified against the configured issuer and must contain an expected audience (`OIDC_AUDIENCES`).
- **Client validation** — The signed access token must contain a `client_id` from `OIDC_ALLOWED_CLIENT_IDS`. Missing or unlisted IDs return 401 before user provisioning. All listed clients have the same access to the signed-in user's data, including writes and account operations. Add only clients trusted with that access.
- **Multi-issuer support** — The same `sub` claim from different issuers is treated as separate users (composite unique constraint on `oidc_subject + oidc_issuer`).
- **JIT provisioning** — On first authenticated request, a local user is automatically created by mapping the JWT `sub` and `iss` claims to a local user record.

#### Signing key cache

Each API instance uses [Spring Security’s default five-minute JWKS cache](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html).
The first request after expiry fetches the keys. With steady traffic and a known key, this means about
12 fetches per hour, up from one with the former one-hour Caffeine policy. The shorter lifetime limits
how long a removed key can remain trusted. Both policies refresh immediately for an unknown key ID.
Replacing key material under the same ID can cause signature failures until the next refresh.

A DNS failure interrupted authentication in [#152](https://github.com/budget-buddy-org/budget-buddy-api/issues/152).
More frequent fetches increase exposure to such failures. A warm cache lets known keys work offline
until expiry. If a new key triggers a failed refresh, Nimbus retains the unexpired set, so existing
keys still work. The previous Spring cache integration cleared the set before fetching. Both policies
reject tokens that require a fetch while the endpoint is unavailable.

### Categories

| Method   | Endpoint                      | Description                      |
|----------|-------------------------------|----------------------------------|
| `GET`    | `/v1/categories`              | List categories                  |
| `POST`   | `/v1/categories`              | Create category                  |
| `GET`    | `/v1/categories/{categoryId}` | Get category                     |
| `PUT`    | `/v1/categories/{categoryId}` | Replace category (full update)   |
| `DELETE` | `/v1/categories/{categoryId}` | Delete category                  |

### Transactions

| Method   | Endpoint                           | Description                         |
|----------|------------------------------------|-------------------------------------|
| `GET`    | `/v1/transactions`                 | List transactions (with filters)    |
| `POST`   | `/v1/transactions`                 | Create transaction                  |
| `GET`    | `/v1/transactions/{transactionId}` | Get transaction                     |
| `PUT`    | `/v1/transactions/{transactionId}` | Replace transaction (full update)   |
| `DELETE` | `/v1/transactions/{transactionId}` | Delete transaction                  |

All endpoints require `Authorization: Bearer <access_token>` (JWT issued by the OIDC provider).

## Building

The `com.budget.buddy.spring-service` plugin supplies the Java toolchain, shared
Spring dependencies, contracts, test suites and quality checks. Use credentials
with read access to both `budget-buddy-gradle-conventions` and `budget-buddy-contracts`.
Set `GITHUB_ACTOR` and `GITHUB_TOKEN` or configure `gpr.user` and `gpr.key` in
`~/.gradle/gradle.properties`.

```bash
./gradlew build
```

### Java formatting

Spotless formats all Java source sets (production, unit tests, and integration tests)
with the default Google Java Format style. It also applies the default import ordering,
removes unused imports, and replaces fully qualified type references with imports where possible.

```bash
./gradlew spotlessApply         # Format Java sources
./gradlew spotlessCheck         # Check formatting without changing files
```

Formatting is also checked automatically by `./gradlew check` and `./gradlew build`.

### Build Docker image

```bash
./gradlew bootBuildImage --imageName=ghcr.io/your-username/budget-buddy-api:latest
```

### Releases

The shared `application` profile creates GitHub releases from commits on `main`. The release tag sets the production image version. Run CI manually with `dry-run-release` enabled to preview the next release.

## Tests

```bash
./gradlew test                  # Run unit tests
./gradlew integrationTest       # Run integration tests (requires Docker)
./gradlew check                 # Run all tests + quality checks
```

## Observability

The service imports `budget-buddy-observability.properties` from the shared
Spring service convention. Metrics, traces and logs have separate export
settings and default to off. Enable each signal only after its private Alloy
pipeline is ready.

Spring MVC handles incoming trace context for `budget-buddy-api`.

### OTLP logs

Set `MANAGEMENT_LOGGING_EXPORT_OTLP_ENABLED=true` and
`MANAGEMENT_OPENTELEMETRY_LOGGING_EXPORT_OTLP_ENDPOINT` to the private
collector URL ending in `/v1/logs`. The shared Logback appender exports
application WARN and ERROR events with formatted messages, logger names,
exception details and active trace IDs. MDC and structured key-value pairs
are excluded. Keep sensitive data out of messages and throwables. The global
exception handler logs the failure class and original frames for unexpected
errors without forwarding raw messages, causes or suppressed exceptions.
Collector filters may still replace messages and remove exception attributes.
Disable log export independently to roll back.

### OTLP metrics

Metrics export is disabled by default. To send Micrometer metrics to a private
OTLP/HTTP collector, set the following on the API service. Replace the example
hostname with one reachable from the API container.

```dotenv
MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED=true
MANAGEMENT_OTLP_METRICS_EXPORT_URL=http://collector:4318/v1/metrics
MANAGEMENT_OTLP_METRICS_EXPORT_STEP=60s
MANAGEMENT_METRICS_DISTRIBUTION_SLO_HTTP_SERVER_REQUESTS=25ms,50ms,100ms,250ms,500ms,1s,2s,5s
```

The last setting adds eight finite latency buckets per HTTP label combination
for percentile estimates. Omit it if you only need request counts and averages.

The service name is `budget-buddy-api`. Keep cloud credentials on the collector.
No additional Actuator endpoints are needed. Check for HTTP request counts,
JVM memory and HikariCP pool metrics after two export intervals. To stop
exporting, set the enabled flag to false and restart the API.

## Health Check

Only Actuator health is exposed over HTTP. Anonymous requests return status without
component details. The production reverse proxy makes only the aggregate check public.

| GET path | Purpose |
| --- | --- |
| `/actuator/health` | Aggregate health for the web app and monitoring |
| `/actuator/health/liveness` | Application liveness, independent of PostgreSQL |
| `/actuator/health/readiness` | Readiness to accept traffic, including PostgreSQL connectivity |

### Update behavior

`PUT` fully replaces writable fields, including clearing nullable fields when omitted
or explicitly set to `null`. PATCH endpoints are not supported.

### Error Responses (RFC 9457)

The API uses standardized Problem Details for HTTP APIs (RFC 9457) for all error responses.
When `type` is `about:blank`, the `title` field corresponds to the standard HTTP status phrase.

Invalid path or query parameter types return 400. Unsupported methods return 405 with an `Allow` header,
and unsupported request content types return 415. The `instance` field contains the request path without the query string.

Transaction and preference writes require a recognized uppercase ISO 4217 currency code. An unknown code
returns 400 with a field error for `currency`.

For field-level validation errors (`400 Bad Request`), the response is extended with an `errors` array containing field-level details:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "One or more fields are invalid",
  "instance": "/v1/transactions",
  "errors": [
    { "field": "amount", "message": "must be greater than 0" }
  ]
}
```
