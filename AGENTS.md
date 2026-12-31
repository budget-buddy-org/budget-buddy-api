# Agent Conventions & Guidance

This file provides guidance for AI agents (Claude Code, Junie, etc.) when working with this repository.

---

## Quick Start

**Stack:** Java 25, Spring Boot 4.2.1, Spring Data JDBC, PostgreSQL, Liquibase, MapStruct, Lombok

**Prerequisites:** Gradle resolves `budget-buddy-gradle-conventions` and `budget-buddy-contracts` from GitHub Packages. Set these before building:

```bash
export GITHUB_ACTOR=your-github-username
export GITHUB_TOKEN=your-personal-access-token   # needs read:packages scope
```

Or add `gpr.user` / `gpr.key` to `~/.gradle/gradle.properties`.

**Run locally:**

```bash
# Automatically starts PostgreSQL via Docker Compose (dev profile)
./gradlew bootRun --args='--spring.profiles.active=dev'
```

**Test:** (the `test` suite is unit-only; integration tests run via `integrationTest` and require Docker)

```bash
./gradlew test                                          # unit tests
./gradlew integrationTest                               # integration tests (requires Docker)
./gradlew check                                         # unit + integration tests + JaCoCo coverage report
./gradlew test --tests "com.budget.buddy.api.category.CategoryServiceTest"          # single unit test
./gradlew integrationTest --tests "com.budget.buddy.api.category.CategoryIntegrationTest"  # single integration test
```

See [TESTING.md](TESTING.md) for how to write tests — naming & structure, unit vs. integration policy, and the coverage
that's mandatory before a change is done (notably auth + cross-user ownership-isolation tests for every ownable
endpoint).

**Build:**

```bash
./gradlew build
```

**Pre-PR verification checklist** — run these before opening a pull request:

1. **Tests pass**
   ```bash
   ./gradlew test integrationTest
   ```
2. **100% code coverage on changed files** — every new or modified production class must be fully covered (lines + branches). Check via Sonar on the open PR:
   ```
   Tool: mcp__MCP_DOCKER__search_files_by_coverage
   Args: { "projectKey": "budget-buddy-org_budget-buddy-api", "pullRequest": "<PR number>", "maxCoverage": 100 }
   ```
   For any file below 100%, get the exact uncovered lines:
   ```
   Tool: mcp__MCP_DOCKER__get_file_coverage_details
   Args: { "key": "<file key from above>", "pullRequest": "<PR number>" }
   ```
   Add tests until all files report 100% line and branch coverage. Generated code (MapStruct mappers, Lombok) and `package-info.java` are excluded automatically via `sonar.coverage.exclusions`.

3. **No open Sonar issues** — if the `MCP_DOCKER` MCP server is available, query it directly:
   ```
   Tool: mcp__MCP_DOCKER__search_sonar_issues_in_projects
   Args: { "projects": ["budget-buddy-org_budget-buddy-api"], "issueStatuses": ["OPEN"] }
   ```
   Resolve any `OPEN` issues before merging. Project key: `budget-buddy-org_budget-buddy-api`.

---

## Agent Conventions

### Error Handling

- Keep MVC and domain mappings in `GlobalExceptionHandler`, which extends `ResponseEntityExceptionHandler`.
  Override protected MVC handlers only for API-specific behavior. Preserve framework statuses and headers.
- **RFC 9457 (Problem Details)**: All error responses must follow the Problem Details for HTTP APIs specification.
- **Standardized Titles**: When `type` is `about:blank`, the `title` SHOULD be the same as the HTTP status phrase (
  e.g., "Bad Request" for 400).
- **Field-Level Errors**: Validation exceptions (`MethodArgumentNotValidException`, `ConstraintViolationException`) must
  return a `Problem` containing an `errors` array with `field` and `message` properties.
- **Request URI**: The `instance` field should contain the current request URI, retrieved using `ServletWebRequest` in
  `GlobalExceptionHandler`.

### Logging

- **Always use `@Slf4j`**: Declare loggers via Lombok `@Slf4j` on the class — never use `LoggerFactory.getLogger()` manually.
- **Log levels**:
  - `ERROR` — unexpected failures that need immediate attention; always include the exception as a second argument (`log.error("...", ex)`).
  - `WARN` — recoverable issues the system can handle but that need visibility: auth failures, access-denied, data integrity violations.
  - `INFO` — significant business events: entity created (`id=…`), entity deleted (`id=…`). Visible in all environments.
  - `DEBUG` — request flow detail: reads, updates, list/count calls, validation steps. Off in production by default.
  - `TRACE` — fine-grained internals; reserved for framework-level diagnostics.
- **No PII in logs**: Never log OIDC subjects, raw JWTs, or personal data at any level. Internal UUIDs (our own generated IDs) are safe to log. Use DEBUG for anything that might be user-identifying.
- **No full-object logging**: Never pass a full request/response/entity to a log statement — log only IDs and counts to avoid inadvertently leaking user data.
- **MDC correlation**: Every request carries two MDC keys populated automatically:
  - `requestId` — set by `RequestCorrelationFilter` (propagated from `X-Request-ID` header or generated); echoed back in the response header.
  - `userId` — set by `OidcUserMdcFilter` after JWT authentication resolves to a local user UUID.
  - Both keys appear in every log line. Do not clear or overwrite them; let the filters manage the lifecycle.
- **Dev vs prod output**: Dev uses Spring Boot's default human-readable console pattern extended with `[requestId] [userId]`. Prod emits structured JSON (ECS format via `logging.structured.format.console: ecs`) — all MDC keys appear as top-level fields automatically.
- **Parameterized messages**: Always use SLF4J placeholders (`log.debug("id={}", id)`) — never string concatenation.

### Security & OIDC

- **Stateless resource server**: The API validates JWTs from an external OIDC provider. No sessions, no server-side
  token storage.
- **JIT user provisioning**: `JwtAuthenticationConverter` resolves JWT `sub` + `iss` claims to a local user via an
  atomic upsert (`UserService.findOrCreateByOidcSubject`, cached) after the resource-server decoder validates the
  token. It puts a `LocalUserPrincipal` carrying the resolved local user UUID and original JWT claims on the
  `JwtAuthenticationToken` in the `SecurityContext` — the UUID lives in the security context, **not** a request
  attribute, so it propagates to any context-aware thread. `OidcUserMdcFilter` manages request-scoped user ID logging
  separately and always clears the MDC value.
- **Caching**: Caffeine caches local user IDs for one hour. Keep both OIDC arguments in the default cache key.
  Use Spring Security’s default five-minute JWKS cache on the Boot-configured decoder.
  Verify changes to that policy in `JwksCacheIntegrationTest` with signed tokens and Spring’s mock HTTP server.
  The MVC test key selector bypasses JWKS retrieval.
- **Multi-issuer support**: Users are identified by the composite `(oidc_subject, oidc_issuer)` unique constraint. The
  same `sub` from different issuers creates separate users.
- **Audience validation**: JWTs must contain an expected audience configured via `OIDC_AUDIENCES`.
- **Ownership isolation**: All ownable entities are scoped to the authenticated user via `OwnerIdProvider<UUID>` (
  `OidcOwnerIdProvider`), which reads the local user UUID from the `LocalUserPrincipal` on the
  `SecurityContextHolder`. `OwnableEntityService` applies this owner id to every query and stamps it on create —
  subclasses inherit isolation with no extra wiring.
- **No PII in logs**: Never log OIDC subjects or other user-identifying claims at INFO level or above. Use DEBUG.

### Code Patterns

- **Problem Details Extension**: Use Spring’s `ProblemDetail` with `setProperty("errors", errors)` for nonempty lists
  of generated `FieldError` records. Check the serialized response against the generated `Problem` in MVC tests.
- **Validation Handling**:
    - Use the generated `java.util.Currency` fields and parameters. Jackson and Spring MVC convert ISO codes before mapping.
    - Bean Validation failures on request bodies/params surface as `MethodArgumentNotValidException` /
      `ConstraintViolationException` → field-level `errors[]`. Prefer `ex.getBindingResult().getFieldErrors()` and
      `ex.getConstraintViolations()` respectively.
    - **Domain rules** that need lookups or context (e.g. "category must exist and belong to the caller" in
      `TransactionValidator`) throw `ValidationException` (`base.exception`), mapped to **400** by
      `GlobalExceptionHandler`. Use it instead of `IllegalArgumentException` so business-rule failures are distinct from
      programming errors. The message is surfaced to the client as `detail`, so keep it free of internal state.
- **Transactional Methods**:
    - **Read-Only Operations**: All service-level read operations (e.g., `read`, `list`, `count`) MUST be marked with
      `@Transactional(readOnly = true)`.
    - **Class-Level Default**: Prefer setting `@Transactional(readOnly = true)` at the class level and overriding it
      with `@Transactional` on specific write methods (create, update, delete).

### Feature Architecture (CRUDL framework)

Domain features (`category`, `transaction`) are **package-by-feature** and extend a shared generic CRUDL hierarchy in
`base/crudl/`. The contract is:

- **Entity** — extend `OwnableEntity<UUID>` (inherits `id`, `version`, `createdAt`, `updatedAt` from `BaseEntity` and
  adds `ownerId` for per-user isolation). Identity is assigned by `BaseEntityListener` on insert.
- **Repository** — extend `OwnableEntityRepository<E, UUID>` (gives `findByIdAndOwnerId`, `findAllByOwnerId`,
  `existsByIdAndOwnerId`, `countByOwnerId`, `deleteAllByOwnerId`). Add derived-query methods as needed.
- **Service** — extend `OwnableEntityService<E, ID, C, R, U, L>`. All CRUDL operations are auto-scoped to the current
  owner; you inherit isolation with no extra code. When a subclass needs the concrete repository/mapper type, **override
  the getter covariantly** rather than re-declaring a field:
    ```java
    @Override
    private TransactionRepository getRepository() { return (TransactionRepository) super.getRepository(); }
    ```
- **Controller** — extend `BaseEntityController<ID, C, R, U, L>` **and** `implements <Domain>Api` (the generated
  interface). Delegate to the `*Internal` helpers (`createInternal`, `readInternal`, …) and **always override
  `createdURI()`**.
- **Mapper** — see MapStruct conventions below.
- **Validator** *(optional)* — implement `BaseEntityValidator<E>` as a `@Component`; it's auto-collected into the
  service's validator set and run before every save.

### API-First / Contracts

`budget-buddy-contracts` is the **single source of truth**. Controllers implement generated Spring interfaces and all
request/response DTOs (`Transaction`, `TransactionWrite`, `Problem`, `PaginationMeta`, …) come from the generated
package — **never hand-write or edit them here**. To change the API surface: update the OpenAPI spec in
`budget-buddy-contracts` first and publish a new version. The `com.budget.buddy.spring-service` plugin supplies the
default contracts version. Upgrade the plugin or declare an explicit contracts dependency in `build.gradle.kts`
to override it. Refresh `gradle.lockfile` before implementing the regenerated interfaces.

- **PUT is full replacement; there is no PATCH.** `updateEntity` overwrites every writable field, nulls included.
  Partial-update (PATCH) endpoints are intentionally not offered — do not reintroduce them.

### MapStruct Mappers

- Annotate mappers with `@Mapper(config = MapstructConfig.class)` — the shared config sets the Spring component model
  and constructor injection. Extend `BaseEntityMapper<E, C, R, U, L>`.
- **Never map onto immutable/identity fields**: `id`, `version`, `createdAt`, `updatedAt`, `ownerId` are `@Mapping(...,
  ignore = true)` on `toEntity`/`updateEntity` (the base interface already declares these — keep them when overriding).
- `toModel` / `toModelList` map entity → contract DTO; `toPage(Page<E>)` builds the paginated response, and
  `toPaginationMeta(Page<?>)` creates a `PaginationMeta` object.

### Persistence & Entities

- **Spring Data JDBC, not JPA.** Aggregates are mutable POJOs: `@Table` + `@Id` + `@Column`, with Lombok
  `@Getter @Setter @NoArgsConstructor @AllArgsConstructor`. Column names are string literals in `@Column` annotations —
  use Java property names (e.g. `"createdAt"`) in `Sort.by(...)` and let Spring Data JDBC map them to column names.
- **Optimistic locking** via the `@Version` field inherited from `BaseEntity`; **auditing**
  (`createdAt`/`updatedAt`) is automatic — never set these by hand.
- **Custom type conversion** lives in `JdbcConfig.jdbcCustomConversions()`. The currency writer marks
  `Currency` as a simple JDBC value and writes the ISO code. Spring handles string-to-currency reads.

### Database Migrations (Liquibase)

- Numbered SQL files under `src/main/resources/db/changelog/migrations/` (`NNN-short-description.sql`), registered in
  `db.changelog-master.yaml`.
- Each file starts with `--liquibase formatted sql` and a `--changeset <author-email>:<NNN-id>` header.
- **Every changeset must include a `--rollback`.** **Never edit an already-applied changeset** — add a new one.

### Configuration Properties

Bind external config with a `@Validated @ConfigurationProperties` **record** (constructor binding).
Profiles: `application.yaml` (shared) + `application-{dev,prod,test}.yaml`. Secrets/issuer come from env vars.
Use Boot defaults for the port, Liquibase activation and root logging. Production uses
`server.request.header.forwarded.strategy` behind the trusted reverse proxy.

### Null-Safety (JSpecify)

Every production package is `@NullMarked` (via a `package-info.java`), so references are **non-null by default**;
annotate only the genuinely nullable ones with `org.jspecify.annotations.@Nullable` (e.g.
`CategoryEntity.monthlyBudget`). **Do not write `@NonNull`** — it's redundant in a null-marked scope. Prefer JSpecify
over `jakarta`/Spring nullability annotations.

These annotations are **documentation + tooling hints**, not build-enforced: IntelliJ (and other JSpecify-aware tools)
reads `@NullMarked`/`@Nullable` and flags mismatches in the editor. There is intentionally **no NullAway / Error Prone
build gate** — keep the build simple and rely on the IDE plus the conventions below.

- **Adding a new package?** Add a `package-info.java` declaring `@NullMarked` so the package opts into non-null-by-default.
- **Framework-initialised fields**: Spring Data JDBC populates `@Column`-mapped entity fields after construction, so a
  no-arg constructor legitimately leaves them unset — that's expected and needs no annotation gymnastics.

### Summary queries

- Use Spring Data JDBC `@Query` with typed parameters for fixed aggregate SQL. Bind `Currency` directly
  and scope each query to the authenticated owner.
- Match SQL aliases to record components using snake case. Use `@Embedded` to reuse a group of columns
  such as the totals in `TransactionTrendBucket`.
- Map rows to API types in services. The trend service indexes rows by `YearMonth` and fills missing months.
- Reserve `JdbcClient` for queries that need manual binding or mapping. Its direct parameters bypass
  Spring Data JDBC custom conversions.
