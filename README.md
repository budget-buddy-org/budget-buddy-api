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

# Run with dev profile
./gradlew bootRun --args='--spring.profiles.active=dev'
```

The API will be available at `http://localhost:8080`.

## Running with Docker Compose

```bash
# Copy and fill in environment variables
cp .env.example .env

# Start all services
docker compose up -d

# View logs
docker compose logs -f app
```

### Environment Variables

| Variable                 | Description                                                            |
|--------------------------|------------------------------------------------------------------------|
| `BUDGET_BUDDY_API_IMAGE` | Docker image (e.g. `ghcr.io/username/budget-buddy-api:latest`)         |
| `SPRING_PROFILES_ACTIVE` | Spring profile (`prod`)                                                |
| `DB_NAME`                | PostgreSQL database name                                               |
| `DB_USER`                | PostgreSQL username                                                    |
| `DB_PASSWORD`            | PostgreSQL password                                                    |
| `OIDC_ISSUER_URI`        | OIDC issuer URI for JWT validation (e.g. `https://<auth-server-host>`) |
| `OIDC_AUDIENCES`         | Expected JWT audience(s) (e.g. `https://<your-oidc-audiences>`)        |

## API

### Authentication

Authentication is handled by an external OIDC provider. The API is a stateless resource server that validates JWTs using the JWKS endpoint discovered from `OIDC_ISSUER_URI`.

- **Issuer & audience validation** — JWTs are verified against the configured issuer and must contain an expected audience (`OIDC_AUDIENCES`).
- **Multi-issuer support** — The same `sub` claim from different issuers is treated as separate users (composite unique constraint on `oidc_subject + oidc_issuer`).
- **JIT provisioning** — On first authenticated request, a local user is automatically created by mapping the JWT `sub` and `iss` claims to a local user record.

### Delegated MCP reads

The optional `mcp-read` Spring profile enables delegated reads. Keep
`OIDC_AUDIENCES` limited to regular API audiences. Configure these additional
values before enabling the profile.

| Variable | Value |
|---|---|
| `MCP_OIDC_AUDIENCE` | Existing ZITADEL MCP project ID, separate from the API and Web App projects |
| `MCP_CALLER_CLIENT_ID` | ChatGPT's public client ID in the MCP project |
| `MCP_EXCHANGE_CLIENT_ID` | Confidential token exchange client ID in the same MCP project |

The API rejects direct tokens from the configured ChatGPT client. The exchange
client must present a signed, expiring JWT with the MCP project as its only
audience and a user subject. Other clients presenting that audience are rejected,
even if the token also contains the regular API audience. Web App tokens retain
their existing API access when they include the API audience and omit the MCP
audience. The exchange client can only use the seven category and transaction
GET routes listed below. All writes and user account routes are denied to that
client. Only the MCP server needs the exchange client's private key.

### Categories

| Method   | Endpoint                      | Description                      |
|----------|-------------------------------|----------------------------------|
| `GET`    | `/v1/categories`              | List categories                  |
| `GET`    | `/v1/categories/summary`       | Monthly spending by category     |
| `POST`   | `/v1/categories`              | Create category                  |
| `GET`    | `/v1/categories/{categoryId}` | Get category                     |
| `PUT`    | `/v1/categories/{categoryId}` | Replace category (full update)   |
| `DELETE` | `/v1/categories/{categoryId}` | Delete category                  |

### Transactions

| Method   | Endpoint                           | Description                         |
|----------|------------------------------------|-------------------------------------|
| `GET`    | `/v1/transactions`                 | List transactions (with filters)    |
| `GET`    | `/v1/transactions/summary`          | Monthly income, expense and balance |
| `GET`    | `/v1/transactions/summary/trend`    | Monthly totals over a range         |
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

## Health Check

```
GET /actuator/health
```

### Update behavior

`PUT` fully replaces writable fields, including clearing nullable fields when omitted
or explicitly set to `null`. PATCH endpoints are not supported.

### Error Responses (RFC 9457)

The API uses standardized Problem Details for HTTP APIs (RFC 9457) for all error responses.
When `type` is `about:blank`, the `title` field corresponds to the standard HTTP status phrase.

For validation errors (`400 Bad Request`), the response is extended with an `errors` array containing field-level details:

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
