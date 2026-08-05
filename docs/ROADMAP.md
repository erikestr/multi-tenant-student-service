# Roadmap — from Student CRUD to a secure multi-tenant SaaS

A self-paced build plan. Work top to bottom, tick the boxes, don't skip the "Verify" steps —
they are the point, not the ceremony.

**Stack:** Spring Boot 4.1.0 · Spring Security 7.0.8 · Hibernate 7.4.1 · Java 21 · PostgreSQL 16

---

## Table of contents

- [Why this project changes shape](#why-this-project-changes-shape)
- [Target architecture](#target-architecture)
- [Standing conventions](#standing-conventions)
- [Phase 0 — Solid ground](#phase-0--solid-ground)
- [Phase 1 — Real JWT](#phase-1--real-jwt)
- [Phase 2 — Multi-tenancy](#phase-2--multi-tenancy)
- [Phase 3 — Real authorization](#phase-3--real-authorization)
- [Phase 4 — Multiple authentication mechanisms](#phase-4--multiple-authentication-mechanisms)
- [Phase 5 — Advanced security](#phase-5--advanced-security)
- [Phase 6 — Production readiness](#phase-6--production-readiness)
- [Gotchas already paid for](#gotchas-already-paid-for)
- [Command reference](#command-reference)

---

## Why this project changes shape

The starting point was a `Student` CRUD behind HTTP Basic. The foundation was solid —
package-by-feature, constructor injection, records as DTOs, deny-by-default filter chain, custom
401/403 handlers, a `GlobalExceptionHandler` that already reasons about account enumeration and the
register race condition.

The ceiling wasn't missing features. It was that **a `Student` belongs to nobody**. With no
ownership model, the only expressible authorization is `hasRole('ADMIN')` over an entire endpoint —
which is exactly why `@EnableMethodSecurity` was switched on without a single `@PreAuthorize` to
justify it. There was nothing interesting to authorize.

Multi-tenancy fixes that at the root. Once every row belongs to an organization and every user has
a *different role in each organization they belong to*, authorization stops being a boolean and
becomes a real design problem: the one Spring Security was actually built for.

**End state:** a multi-tenant SaaS with real JWT, tenant isolation enforced at two independent
layers, machine-to-machine auth, a test suite that proves isolation holds, and the operational
scaffolding to run it.

---

## Target architecture

```
User (global identity, unique email + username)
  └─ Membership (user_id + organization_id + OrgRole)   ← authorization lives HERE
       └─ Organization (the tenant: id, slug, name)
            ├─ Project (organization_id)                 ← replaces Student
            ├─ Invitation (single-use, hashed token)
            └─ ApiKey (machine-to-machine credential)
```

### The central conceptual shift

The existing `Role { USER, ADMIN }` becomes a **platform** role — `PLATFORM_ADMIN` vs `USER` —
and it answers exactly one question: "can this person administer the *product*?" It has nothing to
do with business data.

The role that actually matters is `OrgRole { OWNER, ADMIN, MEMBER, VIEWER }` and it lives on
`Membership`, not on `User`. One human is `OWNER` of their own org and `VIEWER` in a client's org,
simultaneously. **A role is not a property of a person. It is a property of a relationship.**

Everything else in this roadmap follows from that sentence. If you internalize nothing else,
internalize that.

### Tenant strategy

**Shared database, shared schema, discriminator column** (`organization_id` on every tenant-scoped
table).

The alternatives and why not:
- *Schema per tenant* — solid isolation, but connection routing and migrating N schemas becomes an
  infrastructure problem, not a security one. Less to learn here.
- *Database per tenant* — strongest isolation, worst economics, and you learn devops instead of
  Spring Security.

Shared schema is also the **most dangerous** option, which is precisely why it's the most
instructive: one forgotten `WHERE organization_id = ?` is a data breach. You'll build two
independent layers so that forgetting isn't fatal.

### Tenant resolution

Explicit path prefix: `/api/v1/orgs/{orgSlug}/**`, validated against the memberships carried in the
JWT.

Rejected alternatives: subdomain-based (`acme.app.com` — realistic but needs local DNS and is
awkward in `MockMvc` tests), or implicit "current org" server state (invisible in the URL,
untestable, and a nightmare when a request is retried).

---

## Standing conventions

Decisions already made. Don't relitigate them mid-phase; if one turns out wrong, change it
deliberately and note it here.

| Area | Convention |
|---|---|
| Language | English — code, comments, commits, docs |
| Package layout | By feature (`auth/`, `student/`, `organization/`), not by layer |
| DI | Constructor injection, `final` fields, no `@Autowired`, no Lombok |
| DTOs | Java `record`s, suffix `Dto`, entities never cross the controller boundary |
| Schema | Flyway only. `ddl-auto: validate` permanently. Migrations are append-only once applied anywhere real |
| Errors | Every failure returns `ErrorResponseDto`; messages never leak whether an account exists |
| Tests | Real Postgres via Testcontainers. Never H2 |
| Commits | Conventional commits, one logical unit each |

### The append-only rule

Once a migration has run against **any** database you don't personally control, it is frozen.
Fixing it means writing `V4__fix_whatever.sql`, never editing `V3`. Flyway checksums applied
migrations and will refuse to start if one changed underneath it — that's a feature.

During Phase 0 this rule was suspended because `V1__init.sql` hadn't run anywhere yet. That window
is now closed.

---

## Phase 0 — Solid ground

*Nothing here is about security. All of it is about being able to change security code without fear.*

### 0.1 — Version control ✅ DONE

- [x] `git init`, baseline commit `aad6904`

### 0.2 — Flyway owns the schema ✅ DONE

- [x] `flyway-core` + `flyway-database-postgresql` + **`spring-boot-flyway`** in `pom.xml`
- [x] `V1__init.sql` under `src/main/resources/db/migration/`
- [x] `ddl-auto: validate`
- [x] `baseline-on-migrate` removed
- [x] `NOT NULL` on `enabled` / `account_non_locked`
- [x] DTO naming settled (`*Dto` across `auth/dto/`)
- [ ] **Commit this work** — still uncommitted as of this writing

**Verified state:** `flyway_schema_history` has V1 with `success = t`; `users` and `students` both
exist; app boots clean on `validate`.

**Still open from this phase:**
- [ ] Uncomment the `app.jwt` block in `application.yml` (Phase 1 needs it)
- [ ] `PasswordEncoderConfig` is annotated `@Component` — should be `@Configuration`

> **On that last one.** It works today. A `@Bean` method inside a `@Component` runs in what Spring
> calls *lite mode*. The difference: `@Configuration` (full mode) CGLIB-proxies the class, so if one
> `@Bean` method calls another directly, you get the singleton back instead of a fresh instance.
> You have no inter-bean calls, so behavior is currently identical — but it's a configuration class,
> so say so.

> **Why `PasswordEncoderConfig` exists at all:** `AuthConfig` was constructor-injecting
> `PasswordEncoder` while also *defining* the `passwordEncoder()` bean. That's a genuine circular
> dependency. Extracting the bean into its own class is the correct fix, not a workaround.

### 0.3 — Testcontainers ← YOU ARE HERE

Right now `V1__init.sql` is correct because somebody eyeballed it and ran the app by hand. That's
not a guarantee, it's a coincidence that has to be re-earned every time. A test container starts
**empty**, so the migrations become the only thing that can build the schema.

- [ ] Add test-scoped dependencies:

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-testcontainers</artifactId>
    <scope>test</scope>
</dependency>
<dependency>
    <groupId>org.testcontainers</groupId>
    <artifactId>testcontainers-postgresql</artifactId>
    <scope>test</scope>
</dependency>
<dependency>
    <groupId>org.testcontainers</groupId>
    <artifactId>testcontainers-junit-jupiter</artifactId>
    <scope>test</scope>
</dependency>
```

> ⚠️ Read those artifact IDs carefully. Boot 4.1 pins **Testcontainers 2.0.5**, and 2.x renamed
> every Maven module with a `testcontainers-` prefix. In 1.x these were `org.testcontainers:postgresql`
> and `org.testcontainers:junit-jupiter`. Every tutorial online still uses the 1.x names and they
> will not resolve. The Java *packages* are unchanged — `org.testcontainers.containers.*` — so your
> IDE will autocomplete imports fine while Maven can't find the artifact.

- [ ] Write a `@TestConfiguration(proxyBeanMethods = false)` exposing `PostgreSQLContainer` as a
      `@Bean` annotated `@ServiceConnection`
      (`org.springframework.boot.testcontainers.service.connection.ServiceConnection`)
- [ ] Use image `postgres:16-alpine` — the same one as `docker-compose.yml`
- [ ] Uncomment `SecurityApplicationTests`, import the test config, make `contextLoads` pass

**Verify — do not skip:**
1. Run the test. It passes.
2. Deliberately break `V1__init.sql` (drop the `users` table from it, misspell a column).
3. Run again. **It must fail.**
4. Restore it.

If step 3 passes, the test isn't touching the schema and you've built a decoration.

> **Why not H2?** It's faster and needs no Docker, which is why half the tutorials use it. But H2
> speaks a different SQL dialect, with different constraint and identity-column semantics. You'd be
> testing against a database you will never deploy to. Concretely: H2 would have accepted
> `V1__init.sql` happily and told you nothing about whether Postgres would.

### 0.4 — Profiles

- [ ] `application.yml` (shared) + `application-dev.yml` + `application-test.yml`
- [ ] Move the dev datasource credentials out of the base file
- [ ] Resolve the contradiction: `spring-boot-docker-compose` is on the classpath with
      `spring.docker.compose.enabled: false`. Either use it (drop the flag) or drop the dependency

### 0.5 — CI

- [ ] `.github/workflows/ci.yml` running `mvn verify` on push and PR
- [ ] Confirm Testcontainers works on the runner (it does out of the box — Docker is preinstalled)
- [ ] Cache `~/.m2` to keep builds fast

**Phase 0 done when:** a fresh clone + `mvn verify` produces a green build with zero manual setup.

---

## Phase 1 — Real JWT

`AuthService` currently returns the literal string `"dummy-jwt-token-placeholder"`. The jjwt
dependencies and the `app.jwt` config are already in place; only the engine is missing. Real auth
today is HTTP Basic.

### Build it

- [ ] `security/jwt/JwtService`
  - HS256, `SecretKey` derived from `app.jwt.secret` via `Keys.hmacShaKeyFor(Decoders.BASE64.decode(...))`
  - Claims: `sub` (username), `iat`, `exp`, `jti`
  - jjwt 0.12.x API: `Jwts.builder()...signWith(key)` / `Jwts.parser().verifyWith(key).build()`
- [ ] `security/jwt/JwtAuthenticationFilter extends OncePerRequestFilter`
  - Read the `Authorization: Bearer …` header
  - Validate; on success build a `UsernamePasswordAuthenticationToken` and set it on the
    `SecurityContextHolder`
  - On failure: **do nothing and continue the chain**
- [ ] Register with `.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)`
- [ ] `AuthService.login/register` return real tokens; delete the placeholder string
- [ ] Remove `httpBasic` from the main chain

**Decision to make:** keep HTTP Basic for debugging? If yes, it belongs in a *separate* chain with
`securityMatcher("/dev/**")` under the `dev` profile — not bolted onto the production chain.

### The three traps

**1. Never throw from the filter.** An invalid token means *continue unauthenticated*. Let
`ExceptionTranslationFilter` reach the end of the chain, discover an anonymous user hitting a
protected resource, and route to your `CustomAuthenticationEntryPoint`. If you throw instead, you
bypass your own error handling and leak a stack trace.

**2. Exceptions thrown inside a filter never reach `@RestControllerAdvice`.** Filters run *before*
`DispatcherServlet`; `@RestControllerAdvice` only wraps controller invocation. This is the single
most common Spring Security misconception, and it is exactly why `CustomAuthenticationEntryPoint`
and `CustomAccessDeniedHandler` exist as separate machinery from `GlobalExceptionHandler`.
**Write a test that proves it** — you'll never forget it afterwards.

**3. `SessionCreationPolicy.STATELESS` doesn't make you stateless.** It stops Spring Security from
*creating or reading* an `HttpSession` for the security context. Anything else in the app can still
create one. Stateless is a property of the whole application, not a config line.

### Tests

- [ ] `@WebMvcTest` slice + `@WithMockUser(roles = "ADMIN")` on `StudentController`
- [ ] Integration matrix against the real filter chain:

| Scenario | Expected |
|---|---|
| No `Authorization` header | 401 |
| Malformed token | 401 |
| Expired token | 401 |
| Valid signature, wrong secret | 401 |
| Valid token, insufficient role | 403 |
| Valid token, correct role | 200 |

> The 401 vs 403 distinction is the whole mental model: **401 = I don't know who you are.
> 403 = I know exactly who you are, and no.**

**Done when:** no protected endpoint responds to HTTP Basic, and every row of that table is covered.

---

## Phase 2 — Multi-tenancy

The heart of the project. Take it slowly.

### 2.1 — Domain

- [ ] `Organization` (id, slug unique, name, created_at)
- [ ] `Membership` (user_id, organization_id, OrgRole) with a **composite unique on
      `(user_id, organization_id)`**
- [ ] `OrgRole { OWNER, ADMIN, MEMBER, VIEWER }`
- [ ] `V2__multitenancy.sql` — real FKs, real indexes. Index `organization_id` on every
      tenant-scoped table; it's in the WHERE clause of literally every query from now on
- [ ] Repurpose the existing `Role` as the platform role (`PLATFORM_ADMIN` / `USER`)

### 2.2 — Migrate Student → Project

- [ ] `Project` with `organization_id NOT NULL`
- [ ] Reuse the existing shape: `StudentService` → `ProjectService`, and keep the
      `ResponseDto.fromEntity` static-factory pattern
- [ ] `V3__students_to_projects.sql`

> **Think about the backfill.** Adding `organization_id NOT NULL` to a table with existing rows
> fails unless you give those rows a value first. The pattern is three steps in one migration: add
> the column nullable → backfill (create a default org, assign orphans to it) → `SET NOT NULL`.
> This is the exact thing `ddl-auto` cannot do, and why Phase 0.2 came first.

### 2.3 — Package cleanup

- [ ] Move `User` out of `security.security.user` into `identity/` or `iam/`

> Identity is domain, not security infrastructure. That doubly-nested package is the one genuinely
> awkward spot in an otherwise clean structure.

### 2.4 — Memberships in the token

- [ ] Add an `orgs` claim: `[{ "slug": "acme", "role": "ADMIN" }, …]`

> **The trade-off, stated honestly.** Claims in the token mean zero DB hits per request, but the
> token is stale until it expires — revoke someone's membership and they keep access for up to an
> hour. Reading from the DB per request is always fresh but costs a query on every call.
> Neither is *correct*; pick based on how fast revocation must take effect. Write your choice and
> your reasoning in a comment. Phase 4's refresh tokens will give you a third option.

### 2.5 — Layer one: application-level tenant resolution

- [ ] `TenantContext` — a `ThreadLocal<Long>` (or the slug)
- [ ] A filter running **after** `JwtAuthenticationFilter` that extracts `{orgSlug}` from the path,
      checks it against the token's memberships, and sets the context — or returns 403
- [ ] **Clear it in a `finally` block. Always.**

> ⚠️ **This is the most dangerous code in the entire project.** Servlet containers pool threads. If
> you don't clear the `ThreadLocal`, the next request on that thread inherits the previous request's
> tenant — a cross-tenant data leak that appears only under concurrency, never in manual testing,
> and only in production. `try { chain.doFilter(...) } finally { TenantContext.clear(); }`.
> No early returns that skip the clear.

### 2.6 — Layer two: ORM-level enforcement

- [ ] Annotate `organization_id` with Hibernate's `@TenantId` on every tenant-scoped entity
- [ ] Register a `CurrentTenantIdentifierResolver` reading from `TenantContext`

> Verify the exact wiring against the Hibernate 7.4 docs when you get here — this is the one API in
> this roadmap I haven't hands-on confirmed on your specific version.

> **Why both layers — defense in depth.** Layer 2.5 is an application check: a human has to
> remember to apply it, and humans forget. Layer 2.6 is enforcement inside the ORM: Hibernate
> appends `WHERE organization_id = ?` to every query whether you asked for it or not. A
> `findById(42)` that completely forgets about tenancy still returns empty for the wrong org.
>
> That is the difference between *secure* and *accidentally secure*. Every real breach in this
> category came from a single query that forgot the filter.

### 2.7 — The tests that matter most

- [ ] A parameterized isolation suite. For **every** endpoint: user from org A touches an org B
      resource → **404**
- [ ] Cover the guessed-ID case explicitly (IDOR)
- [ ] Cover write operations, not just reads — `PUT /projects/42` on someone else's project
- [ ] A test that fails if `@TenantId` is removed from an entity

> **Why 404 and not 403?** A 403 confirms the resource exists — you've just told an attacker that
> project 42 is real and belongs to someone. A 404 is indistinguishable from "never existed." Leak
> nothing, including existence.

**Done when:** deleting `@TenantId` from any entity turns the build red.

---

## Phase 3 — Real authorization

Only now does the `@EnableMethodSecurity` you enabled on day one start earning its keep.

- [ ] An `@orgAccess` bean, used as `@PreAuthorize("@orgAccess.hasRole(#orgSlug, 'ADMIN')")`
- [ ] A custom `AuthorizationManager<RequestAuthorizationContext>` for rules SpEL can't express
      cleanly
- [ ] **Invitation flow:**
  - 256 bits from `SecureRandom`, base64url-encoded
  - **Stored hashed** — same reasoning as a password. Your DB is not a safe place for a live
    credential, and an invite token *is* a credential
  - Single use, with an expiry
  - Accepting it creates the `Membership`
- [ ] Bootstrap: whoever creates an org becomes its `OWNER`
- [ ] A `dev`-profile `CommandLineRunner` to seed a `PLATFORM_ADMIN` — today every user is born
      `USER` with no path to admin
- [ ] Extract the duplicated "Access Denied" message from `CustomAccessDeniedHandler` and
      `GlobalExceptionHandler`, and understand why both code paths exist (see Phase 1, trap 2)

**Done when:** there's a test for every meaningful role × operation pair — MEMBER can't invite,
ADMIN can, only OWNER can transfer ownership or delete the org.

---

## Phase 4 — Multiple authentication mechanisms

The phase that teaches you how Spring Security is actually assembled.

### API keys

- [ ] `ApiKey` entity: visible prefix (`ak_live_a1b2c3…`) + **hashed** secret, scoped to one org,
      with `last_used_at` and revocation
- [ ] A custom `AuthenticationProvider` / filter
- [ ] Shown in full exactly once, at creation. Never again

> The visible prefix isn't decoration — it lets you identify a key in logs and in the UI without
> ever storing the secret. Same reason git shows short SHAs.

### Two filter chains

- [ ] `@Order(1)` + `securityMatcher("/api/machine/**")` → API key auth
- [ ] Default chain → JWT auth

```java
@Bean
@Order(1)
SecurityFilterChain machineChain(HttpSecurity http) throws Exception {
    return http.securityMatcher("/api/machine/**")
               // …api key auth
               .build();
}

@Bean
SecurityFilterChain userChain(HttpSecurity http) throws Exception {
    return http // …jwt auth
               .build();
}
```

> Order matters and *first match wins* — same rule as `authorizeHttpRequests`, one level up. A chain
> with no `securityMatcher` matches everything, so it must always be last. Confirmed current for
> Spring Security 7.

### Refresh tokens

- [ ] Dedicated table, hashed, with a `family_id`
- [ ] Rotate on every use — old token dies the moment a new one is issued
- [ ] **Reuse detection:** an already-rotated token being presented means it was stolen. Invalidate
      the entire family and force re-login
- [ ] Revisit the comment in `application.yml` claiming expiry is the only thing that retires a
      stolen token — that stops being true here

---

## Phase 5 — Advanced security

- [ ] **Migrate to `oauth2ResourceServer().jwt()`** and delete your custom filter
- [ ] Move HS256 → RS256 with a JWKS endpoint

> The lesson is deliberate: build it by hand in Phase 1 to understand every moving part, then throw
> it away for the battle-tested implementation. Knowing *why* the standard thing exists is worth
> more than either writing it yourself forever or cargo-culting it from day one.
>
> RS256 also solves a real problem HS256 can't: with a shared secret, anything that can *verify* a
> token can also *forge* one. Asymmetric keys let you hand out the public key freely.

- [ ] Optional: your own Spring Authorization Server
- [ ] **MFA / TOTP** as a second login factor
- [ ] **Rate limiting** on `/api/v1/auth/login` — today it's an unbounded brute-force oracle.
      Bucket4j is the usual choice; verify Boot 4 compatibility before committing to it
- [ ] Explicit CORS configuration (not `*`)
- [ ] Security headers: HSTS, `X-Content-Type-Options`, CSP

---

## Phase 6 — Production readiness

- [ ] Actuator + Micrometer, sensitive endpoints behind `PLATFORM_ADMIN`
- [ ] Structured JSON logs with `traceId` **and `organizationId`** in the MDC

> In multi-tenant, a log line without a tenant is nearly useless — you can't answer "what did this
> customer experience?", which is the first question in every support escalation.

- [ ] OpenAPI docs with `securitySchemes` declared for both bearer and apiKey

> ⚠️ Check springdoc's Spring Boot 4 support status before adding it. Boot 4 is recent and the
> ecosystem is still catching up; this is exactly the kind of thing that bit us with
> `spring-boot-flyway`.

- [ ] Multi-stage `Dockerfile`; extend `docker-compose.yml` to run app + db
- [ ] ArchUnit rules: controllers may not import entities; controllers may not call repositories
      directly

---

## Gotchas already paid for

Hard-won, don't re-learn them.

### Spring Boot 4 modularized autoconfiguration

Boot 3 shipped one giant `spring-boot-autoconfigure` jar containing every `AutoConfiguration`
class. Put a library on the classpath and `@ConditionalOnClass` did the rest.

**Boot 4 split autoconfiguration into per-technology modules** — `spring-boot-jdbc`,
`spring-boot-hibernate`, `spring-boot-jpa`, `spring-boot-security`, `spring-boot-flyway`, and so on.
Having the *library* no longer implies having the *integration*.

This cost us an hour. Symptom: the app failed at boot with
`SchemaManagementException: Schema validation: missing table [students]` while `flyway-core` and
`flyway-database-postgresql` were both present and `V1__init.sql` existed. Flyway never ran, because
nothing autoconfigured it. Fix: add `org.springframework.boot:spring-boot-flyway`.

**Flyway now needs three dependencies:**

| Artifact | Role |
|---|---|
| `org.flywaydb:flyway-core` | the library |
| `org.flywaydb:flyway-database-postgresql` | the dialect (split out in Flyway 10) |
| `org.springframework.boot:spring-boot-flyway` | the Boot 4 autoconfiguration |

**Generalized rule:** when a Boot 4 integration silently does nothing, check for a missing
`spring-boot-<tech>` module *before* debugging anything else.

### Testcontainers 2.x renamed every Maven module

Boot 4.1 pins Testcontainers 2.0.5. All artifacts gained a `testcontainers-` prefix
(`postgresql` → `testcontainers-postgresql`). Java packages are unchanged, so the compiler is happy
and Maven isn't.

### Reading a stack trace: "who complains" ≠ "who is at fault"

The Flyway failure surfaced as a `entityManagerFactory` bean creation error pointing at Hibernate.
The actual fault was three layers away in `pom.xml`. Chase the chain backwards: *why* was the table
missing? → Flyway didn't run → *why?* → nothing triggered it → *why?* → no autoconfiguration module.

### `ddl-auto: validate` paid for itself in under an hour

With `none`, that same misconfiguration would have booted green, passed a smoke test, and died on
the first user registration with `relation "users" does not exist`. Instead the app refused to start
and named the problem. **Fail loudly at boot, not quietly at 2am.** Never go back to `none`.

---

## Command reference

```bash
# Database
docker compose up -d
docker compose down -v                        # nuke volumes — full schema reset

# Run
./mvnw spring-boot:run
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# Test
./mvnw verify
./mvnw test -Dtest=SecurityApplicationTests

# Inspect Flyway state
docker exec students_db psql -U dev -d students \
  -c "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;"

# Inspect schema
docker exec students_db psql -U dev -d students -c "\dt"
docker exec students_db psql -U dev -d students -c "\d users"

# Debug the Spring Security filter chain (add to application-dev.yml)
# logging.level.org.springframework.security: DEBUG
```

### The invariant

After **every** change from Phase 2 onward, re-run this:

> A user from organization A requests a resource belonging to organization B — by direct ID, by
> list endpoint, by update, by delete — and receives **404** every single time.

That's the property the whole system exists to guarantee. Everything else is a feature.
