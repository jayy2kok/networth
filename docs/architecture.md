# Personal Net Worth Calculator — Architecture

**Status:** living document, reflects the implemented system (2026-12; production deployed
and E2E verified). Only in-flight plans live under [`docs/plans/`](plans/); completed plans are
removed once their outcome is folded into this document and
[`TODO.md`](TODO.md) → *Recently completed*.

Companion living documents: [`requirements.md`](requirements.md) (functional scope & status),
[`ERD.md`](ERD.md) (data model), [`TODO.md`](TODO.md) (open work).

---

## 1. System Overview

A single-owner personal finance tracker: React SPA → Spring Boot API → MongoDB (Atlas),
with a CAS-parser sidecar for PDF imports, a standalone read-only Spring AI MCP server for
AI-assistant access, and a scheduled news analyzer.

```mermaid
flowchart LR
    subgraph Prod["Production (live: Vercel + Coolify/Oracle + Atlas)"]
        Vercel["Vercel<br/>React SPA"]
        Traefik["Coolify Traefik<br/>(Oracle ARM64, DuckDNS TLS)"]
        subgraph Coolify["Coolify stack"]
            Backend["backend<br/>Spring Boot 4.1.2 / Java 25<br/>:6060"]
            Sidecar["casparser-sidecar<br/>FastAPI :7070 (internal)"]
            McpSrv["mcp-server<br/>Spring AI MCP :8080"]
        end
    end
    Atlas[("MongoDB Atlas M0<br/>MONGO_URI read/write<br/>MCP_MONGO_URI read-only")]
    MfApi["api.mfapi.in"]
    FxApi["open.er-api.com"]
    Kite["kite.zerodha.com"]
    Rss["News feeds<br/>(RSS/HTML/NSE)"]
    Ai["AI API (OpenAI-compatible)"]
    Google["Google OAuth 2.0"]
    KiteDev["Kite Developer Console"]
    McpClient["MCP client (Hermes / AI assistant)"]

    User(["Owner"]) --> Vercel
    Vercel -->|"HTTPS + Bearer JWT<br/>VITE_API_BASE_URL (direct, CORS)"| Traefik
    McpClient -->|"HTTPS + Bearer MCP key"| Traefik
    Traefik --> Backend
    Traefik --> McpSrv
    Backend --> Sidecar
    Backend --> Atlas
    McpSrv -->|"read-only"| Atlas
    Backend -->|"NAV"| MfApi
    Backend -->|"FX"| FxApi
    Vercel --> Kite
    Backend -->|"Kite session"| KiteDev
    Backend -->|RSS/HTML/NSE| Rss
    Backend -->|AI analysis| Ai
    Vercel -->|OAuth redirect| Google
    Google -->|code → /login/oauth2/code/google| Backend
    Kite -->|callback → /api/zerodha/callback| Backend
```

Local development uses `docker-compose.yml` at the repo root with the same services; MongoDB
is external (`.env` → `MONGO_URI`); the local Mongo service is commented out but retained in
the compose file for reference.

**Mermaid diagrams for the subsystems** live in this document: authentication (§4.2),
the data model ([ERD.md](ERD.md)), and the topology diagram above. Operational guides live
under [`docs/`](README.md) (`docs/mcp-client-setup.md`; open plans in `docs/plans/`).

---

## 2. Tech Stack

| Layer | Technology | Version |
|---|---|---|
| Frontend | React + Vite | React 19, Vite 6, react-router-dom 7 |
| Charts | Recharts | 3.8.x |
| Styling | Tailwind CSS v4 (`@theme`), semantic design tokens per [`design.md`](design.md) | v4 |
| Backend | Spring Boot | 4.1.2 (Java 25) |
| Auth | Spring Security OAuth2 client + JWT (jjwt 0.12.6) | — |
| API contract | OpenAPI 3.0 + springdoc + openapi-generator-maven-plugin 7.26.0 | — |
| Database | MongoDB (Atlas M0 in prod) | 7.x |
| MCP server | Spring AI MCP server (webmvc starter) | Spring AI 1.1.2 on Spring Boot 3.5.8 |
| Sidecar | FastAPI + casparser (Python 3.12) | — |
| Infra | Docker Compose, Coolify, Vercel, DuckDNS, Traefik | — |

---

## 3. Repository Layout

```
backend/            Spring Boot API (controllers, services, security, model, repositories)
  api/networth-api.yaml   OpenAPI contract (single source of truth)
  src/main/java/com/networth/model/generated/  ← build-time generated from the spec
mcp-server/         Standalone read-only Spring AI MCP server
casparser-sidecar/  FastAPI wrapper around casparser (PDF → JSON)
frontend/           React SPA (pages, components, services, hooks)
deploy/
  coolify/          Coolify production compose (Oracle ARM64)
  oracle/           Sanitized Nginx/Docker deployment templates
docs/               Detailed docs + plans (see docs/README.md)
migration/          Data migration scripts
scripts/            Utility scripts
.trail/             Repo context graph + session learnings (run `trail build`)
```

Contract-first flow: `backend/api/networth-api.yaml` → `openapi-generator-maven-plugin`
(generate-sources phase) → `com.networth.model.generated` POJOs (never hand-edited).
Note: the generated POJOs are **not yet type-wired** into the hand-written
`model/document/` classes or controllers — the OpenAPI generator currently runs as a
contract/validation gate, and document models are hand-written. Controllers carry
springdoc `@Operation`/`@Tag` (7 of 10 do) so Swagger UI (`/swagger-ui.html`, gated by
`SWAGGER_ENABLED`) stays useful; closing the type-wiring gap is tracked in
[TODO.md](TODO.md).

---

## 4. Backend Architecture

### 4.1 Package Map (`backend/src/main/java/com/networth`)

| Package | Contents |
|---|---|
| `controller/` | `AuthController`, `UserController`, `ProfileController`, `DashboardController`, `SnapshotController`, `CasImportController`, `CasAutoKeyController`, `ZerodhaController`, `McpApiKeyController`, `NewsController`, `HealthController`, `PublicCalculatorController` (versioned + unversioned public calculator API) |
| `calculator/` | Code-driven registry: `CalculatorDefinition` (+ `ComputeFunction`), `InputField`/`CalculatorField`, `CalculatorCategory`, `CalculatorInputs` (coercion), `CalculatorRegistry`, provider `@Configuration`s `FireCalculator`, `EmiCalculator`, `SipGrowthCalculator`, DTO records (`CalculatorSummary`, `CalculatorInfo`, `CalculatorExecution`, `CalculatorExecuteRequest`) — one config/provider per calculator |
| `math/` | `FinancialMath` — pure, deterministic FIRE/EMI/SIP formulas shared by `CalculationService` and the public calculators (no duplicated math) |
| `service/` | `ProfileService` (get-or-create user profile), `CalculationService` (all financial math), `GoalAllocationEngine` (two-pass linked-asset attribution + auto-assign maturity waterfall, Issue #37), `SnapshotService` (+ monthly auto-snapshot), `UserService`, `CasImportService`, `CasRateLimitService`, `CasAutoKeyService`, `MfPricingService`, `NavRefreshScheduler`, `ExchangeRateService`, `ZerodhaService`, `McpApiKeyService`, `NewsService`, `NewsScheduler`, `AnalyticsEventService` (fire-and-forget Umami events), `service/news/` (ingestion, feed clients, relevance matcher, AI analyzer), `PublicCalculatorService` (schema validation + execution), `PublicApiRateLimiter` (per-IP fixed 60 s window) |
| `security/` | `SecurityConfig`, `JwtService`, `JwtAuthenticationFilter`, `CasImportTokenFilter`, `OAuth2SuccessHandler`, `OneTimeCodeService`, `HttpCookieOAuth2AuthorizationRequestRepository`, `AuthConstants` |
| `filter/` | `DummyUserFilter` (`@Profile("dev")` only) |
| `init/` | `DataSeeder` (`@Profile("dev")` only) |
| `model/document/` | MongoDB documents incl. `GoalEntry` (`goals[]` in `FinancialProfileDocument` — see [ERD.md](ERD.md)) |
| `model/generated/` | OpenAPI-generated POJOs (build-time) |
| `repository/` | Spring Data MongoDB repositories |
| `exception/` | `GlobalExceptionHandler`, plus public-API problem+json handlers `PublicCalculatorExceptionHandler` (`@RestControllerAdvice(assignableTypes = PublicCalculatorController.class)` + `HIGHEST_PRECEDENCE`), `FieldError`, and `UnknownCalculatorException`, `InvalidArgumentsException`, `CalculatorUnavailableException`, `PublicRateLimitException` |
| `config/` | `SecurityConfig`-related CORS (`CorsConfig`), `WebConfig`, `MongoConfig`, `NewsProperties`, `AnalyticsProperties` (`app.analytics.*`; blank URL/website-id ⇒ disabled) |

All controllers resolve the current user from the request attribute
`AuthConstants.CURRENT_USER_ID_ATTR`, set by `JwtAuthenticationFilter` (prod) or
`DummyUserFilter` (dev).

### 4.2 Authentication Flow

Implemented (replaces the former dummy-user-only design). Google OAuth2 authorization-code
flow with a **one-time code exchange** so the JWT never transits the browser redirect:

```mermaid
sequenceDiagram
    autonumber
    actor U as Owner
    participant FE as React SPA (Vercel)
    participant BE as backend :6060
    participant G as Google
    participant DB as MongoDB

    U->>FE: Click "Sign in with Google"
    FE->>BE: GET /oauth2/authorization/google (full-page nav)
    BE->>G: Redirect to Google consent (state cookie)
    G-->>BE: GET /login/oauth2/code/google?code=...
    BE->>G: Exchange code for ID token
    G-->>BE: ID token (sub, email, email_verified, names)
    BE->>BE: Reject unless email_verified & in AUTH_ALLOWED_EMAILS
    BE->>DB: Find user by googleId (or migrate dummy user via MIGRATE_DUMMY_USER_EMAIL)
    BE->>BE: Issue one-time code (32-byte, 60 s TTL, single use)
    BE-->>FE: 302 → FRONTEND_URL/auth/callback?code=<one-time>
    FE->>BE: POST /api/auth/exchange {code}
    BE-->>FE: { token (JWT, 24 h), user }
    FE->>BE: API calls with Authorization: Bearer <JWT>
    BE->>BE: JwtAuthenticationFilter → CURRENT_USER_ID_ATTR
    Note over FE,BE: Demo login (no Google)
    FE->>BE: GET /api/auth/config → { demoEnabled }
    FE->>BE: POST /api/auth/demo (no auth)
    BE->>BE: DemoDataSeeder.ensureSeeded() (resets demo-account to canonical data)
    BE-->>FE: { token (JWT, 24 h, demo flag), user }
    FE->>BE: API calls with Authorization: Bearer <demo JWT>
    BE->>BE: JwtAuthenticationFilter → CURRENT_USER_ID_ATTR + isDemoUser
    Note over BE: 403 guard on restricted actions when isDemoUser
```

Key properties:

- **Stateless**: signed cookie carries OAuth state (no HTTP session); JWT carries `sub`=userId
  , `email`, and a `demo` claim; `SecurityContext` is populated per request.
- **Demo Account**: `GET /api/auth/config` (public) reports the `demoEnabled` toggle
  (`DEMO_AUTH_ENABLED`, default true); `POST /api/auth/demo` (public) returns a demo-scoped
  JWT for the canonical sample persona. `DemoDataSeeder` (`@Order(10)` `ApplicationRunner`)
  resets the `demo-account` user to the canonical sample dataset on every startup (preserving
  its MongoDB id so issued demo JWTs stay valid), and `ensureSeeded()` races are excluded by
  `synchronized`. The demo JWT authenticates all standard CRUD/read endpoints, but
  `DemoActionGuard` blocks external/costly/credential actions (news refresh, MCP API key
  create/revoke, Zerodha login/sync, CAS import/NAV refresh, CAS auto-key create/revoke) with
  HTTP 403.
- **Dev bypass**: with the `dev` profile, all requests are permitted and `DummyUserFilter`
  injects the seeded `dev@networth.local` user when no JWT is present. In `prod` the filter
  and `DataSeeder` are not loaded.
- **401 semantics**: unauthenticated API calls get JSON 401, never a login redirect.
- **Analytics events**: after a user is resolved, `OAuth2SuccessHandler` records a `login` event
  via `AnalyticsEventService` — a **fire-and-forget** POST to self-hosted Umami's `/api/send`
  with a deterministic pseudonymous session UUID (SHA-256 of userId, no PII); a failure or
  timeout can never break login. Demo `/api/auth/demo` logins never fire `login`.
- **Key management hardening**: `/api/mcp-keys` is JWT-protected and owner-scoped in all
  non-`dev` profiles (verified in `SecurityConfig` + `McpApiKeyService`), so a verified Google
  identity is already required. The remaining caveat is single-owner scope — key management is
  not designed for multi-user tenancy (see `docs/mcp-client-setup.md`).

### 4.3 REST API Surface

Authoritative contract: `backend/api/networth-api.yaml` (also serves Swagger UI). Summary:

| Area | Endpoints |
|---|---|
| Health | `GET /api/health` (unauthenticated, for Coolify/Traefik probes) |
| Auth | `GET /oauth2/authorization/google`, `GET /login/oauth2/code/google`, `POST /api/auth/exchange`, `POST /api/auth/logout`, `GET /api/auth/me`, `GET /api/auth/config`, `POST /api/auth/demo` |
| Profile & settings | `GET/PUT /api/users/profile`, `PUT /api/users/settings` |
| Financial data | `GET /api/profile`, CRUD under `/api/profile/{investments,assets,liabilities,incomes,expenses}`, goals CRUD under `/api/profile/goals` + `/api/profile/goals/{id}` (Issue #34), goal settings `PUT /api/profile/goals/settings` `{autoAssignGoals}` (Issue #37) |
| Dashboard | `GET /api/dashboard/summary` |
| Snapshots | `POST/GET /api/snapshots`, `GET /api/snapshots/latest` |
| CAS import | `POST /api/cas/import` (multipart PDF + password), `POST /api/cas/import/auto` (scoped `nwc_...` bearer), `GET /api/cas/import/status` (cooldown), CRUD under `/api/cas/auto-keys` (create/list/revoke/purge tokens), `GET /api/investments/{id}/transactions` (ownership-checked), `POST /api/investments/refresh-nav` |
| Zerodha | `GET/PUT/DELETE /api/zerodha/credentials` (per-user encrypted API key/secret), `GET /api/zerodha/login-url`, `GET /api/zerodha/callback`, `POST /api/zerodha/sync` |
| MCP keys | `POST/GET /api/mcp-keys`, `DELETE /api/mcp-keys/{id}` (revoke) |
| News | `GET /api/news`, `PATCH /api/news/{id}` (pin), `POST /api/news/refresh` |
| Public calculators | `GET /api/v1/calculators` (catalogue), `GET /api/v1/calculators/{id}` (schema/defaults/assumptions), `POST /api/v1/calculators/{id}` (execute); unversioned `/api/calculators` aliases |
| Swagger | `/swagger-ui.html`, `/v3/api-docs` (gated by `SWAGGER_ENABLED`) |

Public (no JWT) paths: `/api/health`, `/api/auth/exchange`, `/api/auth/config`, `/api/auth/demo`,
`/api/zerodha/callback`, `/oauth2/**`, `/login/oauth2/**`,
**`/api/v1/calculators` and `/api/v1/calculators/{id}` (`GET` + `POST`, plus the unversioned
`/api/calculators` aliases)**, Swagger (dev), `/error`.

Demo-mode guards (HTTP 403, `{"error": "<message>"}` via `DemoModeException`): when the
authenticated principal carries the `demo` JWT claim, `NewsController.refresh`,
`McpApiKeyController.create`/`revoke`, `ZerodhaController.loginUrl`/`sync`/
`saveCredentials`/`deleteCredentials`, `CasImportController.importCas`/`refreshNav`, and
`CasAutoKeyController.create`/`revoke` are rejected. The demo user's
`GET /api/zerodha/credentials` returns the fixed unconfigured status (`{configured:false}`)
rather than touching storage. All other CRUD and read endpoints remain enabled for the demo user.

### 4.4 Public Calculator Registry (Issue #35)

A code-driven registry of pure, deterministic calculators exposed through an unauthenticated,
rate-limited public API and public React pages (`/calculators`, `/calculators/:slug`).

```mermaid
flowchart LR
    FE["React public pages /calculators*<br/>(index grouped by category,<br/>form rendered from input_schema)"] -->|"GET /api/v1/calculators<br/>GET /api/v1/calculators/{id}<br/>POST /api/v1/calculators/{id}"| Ctrl["PublicCalculatorController"]
    Ctrl --> RL["PublicApiRateLimiter (per-IP<br/>30 req/min → 429 + Retry-After)"]
    Ctrl --> Svc["PublicCalculatorService<br/>(validate inputs vs input_schema → compute)"]
    Svc --> Reg["CalculatorRegistry<br/>(constructor-injected List<CalculatorDefinition>)"]
    Reg --> F["FireCalculator @Bean"]
    Reg --> E["EmiCalculator @Bean"]
    Reg --> S["SipGrowthCalculator @Bean"]
    F --> Math1["FinancialMath yearsToFire /<br/>requiredMonthlySavingsForFire"]
    E --> Math2["FinancialMath.emi"]
    S --> Math3["FinancialMath.sipGrowth"]
    Ctrl --> Ex["PublicCalculatorExceptionHandler<br/>(RFC 9457 problem+json; UNKNOWN_CALCULATOR 404,<br/>INVALID_ARGUMENTS 422, CALCULATION_UNAVAILABLE 503,<br/>RATE_LIMITED 429, BAD_REQUEST 400)"]
```

- **Registry** (`CalculatorDefinition` + `@FunctionalInterface compute`): each provider is a
  `@Configuration` class exposing a `<id>Definition()` `@Bean` (the bean name must not collide
  with the configuration class's own bean). `CalculatorRegistry` collects them via constructor
  injection and sorts by `category` then `id`.
- **Input model**: `InputField(name, label, type number/currency/percent/date/select/boolean,
  required, min, max, default, enum, unit)`; defaults are string-encoded. Coercion and range/
  presence/enum validation live in `CalculatorInputs`/`PublicCalculatorService` → 422 with
  per-field `errors`.
- **Shared math**: FIRE formulas were extracted from `CalculationService` into `FinancialMath`
  and reused by the `fire` calculator (no duplication). `emi` and `sip-growth` are new formulas
  in `FinancialMath`, unit-tested against known vectors (₹10L @ 8.5%/20y ≈ ₹8,678/mo; ₹10k/mo
  @ 12%/10y ≈ ₹23.2L future value).
- **Rate limiting**: in-memory per-IP fixed one-minute window
  (`public-api.rate-limit.enabled`, `public-api.rate-limit.max-requests-per-minute`, `public-api.rate-limit.max-tracked-ips`; env
  `PUBLIC_API_RATE_LIMIT_ENABLED`, `PUBLIC_API_RATE_LIMIT_MAX`); the 429 response carries
  `Retry-After` seconds. The client IP is the **right-most non-blank** `X-Forwarded-For` token
  (nginx appends the real client address last via `$proxy_add_x_forwarded_for`), falling back to
  `getRemoteAddr()`. Windows evict expired windows once the map exceeds `max-tracked-ips`, bounding
  memory under abuse. `PublicApiRateLimiter` has a `Clock` test seam and a `trackedWindowCount()`
  seam for the bound.
- **Error contract**: RFC 9457 `application/problem+json` with stable codes `BAD_REQUEST` (also a
  missing/empty `inputs` body via `@Valid @NotNull`), `UNKNOWN_CALCULATOR`, `INVALID_ARGUMENTS`,
  `CALCULATION_UNAVAILABLE`, `RATE_LIMITED`, `METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE`. The
  advice is scoped `@RestControllerAdvice(assignableTypes = PublicCalculatorController.class)`
  + `Ordered.HIGHEST_PRECEDENCE` so the generic `GlobalExceptionHandler` cannot shadow it
  (Spring resolves advice beans in `@Order` order — first matching handler wins), except 405:
  `HttpRequestMethodNotSupportedException` is raised during handler mapping with no controller
  selected, so the scoped advice cannot catch it — `GlobalExceptionHandler` answers calculator
  paths with `METHOD_NOT_ALLOWED` problem+json (path-guarded) and other paths with a plain
  405 + `Allow`.
- **Frontend**: `PublicShell` (standalone layout, no auth dependency), `CalculatorsIndexPage`
  (grouped by category), `CalculatorPage` (form from `input_schema` → `POST` → result +
  assumptions; unknown slug → friendly not-found; client + server validation mapped back onto
  the form). Routes live outside `RequireAuth`; "Calculators" appears in the sidebar and the
  mobile More sheet.
- **No new persistence**: the registry is code-only; `docs/ERD.md` unchanged.
- **Phase 2 (deferred)**: 30+ catalogue, tax-rule versioning, zero-auth sandbox, public MCP
  endpoint, CLI.

### 4.5 Financial Calculations (`CalculationService`)

- **Totals**: investments + assets (INR-normalized via `ExchangeRateService`, which falls back
  to the stored value when FX is unavailable) − liabilities (outstanding amounts).
- **Liquid assets** = investments tagged LIQUID.
- **Cash flow (EMI-aligned)**: `expensePA = annual non-SAVINGS expenses (NEED + WANT) +
  totalMonthlyEmi × 12`; `savingsPA = incomePA − expensePA`; `savingsRate = savingsPA / incomePA`.
  Liabilities are the sole source of truth for loan EMIs (never duplicated as Expense rows).
- **Essential runway**: `monthlyExpenses = NEED expenses with includeInRunway != false +
  totalMonthlyEmi`; `emergencyFundTarget = monthlyExpenses × 6`; `runwayMonths = liquidAssets ÷
  monthlyExpenses` (may be fractional). WANT/SAVINGS rows and NEED rows with
  `includeInRunway = false` are excluded from both.
- **FIRE (Coast-aware TVM)**: `fireAmount = 25 × annual non-SAVINGS expenses flagged
  `includeInFIRE` (**finite loan EMIs stay out** — loan principal is already deducted from
  netWorth); `fireDiff = max(0, fireAmount − netWorth)`;
  `yearsToFire`, `fireRequiredMonthlySavings`, and `fireMonthlySavingsSurplus` are solved from
  the Coast-aware TVM equation `W₀(1+r)ⁿ + PMT·((1+r)ⁿ−1)/r = F` with `PMT = savingsPA / 12`
  and real monthly rate `((1+expectedReturn)/(1+inflation))^(1/12) − 1`. `fireRequiredMonthlySavings`
  is `0.0` when FIRE or Coast FIRE is already achieved and `null` when uncomputable (no DOB,
  `fireAmount ≤ 0`, or retirement age passed); `fireMonthlySavingsSurplus = savingsPA/12 −
  fireRequiredMonthlySavings`.

- **Goals (Issue #34)**: each `goals[]` entry yields derived metrics on **INR-normalized
  amounts** (`targetAmountInr`/`currentValueInr`, falling back to the raw values when absent —
  a foreign-currency goal's contribution/status/projection are never off by the FX rate, while
  the ratio `fundedPct` stays on the stored values except in `MANUAL_FALLBACK`, see below).
  Formulas (also in `FinancialMath`, mirrored by the MCP `PortfolioReadService`):
  - `fundedPct = clamp(currentValue / targetAmount × 100, 0, 100)`, 1 decimal.
  - `requiredMonthlyContribution` from the compound annuity `FV = P·((1+r)ⁿ − 1)/r +
    currentValue·(1+r)ⁿ` with `n = max(1, whole months to target)` and `r =
    expectedReturnRate/12` — `0` when already funded/coast-funded, `(target − current)/n` when
    `r ≈ 0`, `null` when the target date passed or `targetAmount ≤ 0`, `0.0` when a huge
    horizon overflows `(1+r)ⁿ`, rounded to the nearest rupee.
  - `status` = `COMPLETED` when funded, `BEHIND` when `targetAmount ≤ 0` (corrupt) or the
    compounded corpus at `n` months falls short or `r ≈ 0`, else `ON_TRACK`.
  - `projectedCompletion` = ISO `YYYY-MM` at
    `months = ceil(ln(target/current) / ln(1 + r))`; `null` when the corpus is non-positive,
    `r ≈ 0`, months non-finite, or months > 1200.
  Aggregated into `GoalsSummary { total, onTrack, behind, completed, totalTargetInr,
  totalCurrentInr, autoAssignGoals, unallocatedInvestmentsInr, items[] }` on
  `GET /api/dashboard/summary`.

#### 4.5.1 Goal linked-asset attribution & auto-assign (Issue #37)

`GoalAllocationEngine` computes a deterministic, **two-pass** attribution of the owner's
holdings to goals — pure, in-memory (`O(goals × holdings)`), zero extra DB queries, and **never
persisted** (resolved at read time so NAV/FX/CAS/Zerodha changes can never leave stale links).

```mermaid
flowchart LR
    Profile["FinancialProfileDocument<br/>goals[].allocations (manual links)<br/>autoAssignGoals (default true)<br/>investments[] + assets[] (INR)"] --> Engine["GoalAllocationEngine.allocate(profile)"]
    subgraph Pass1["Pass 1 — manual links (locked first)"]
        M1["Resolve each GoalAllocation against its<br/>InvestmentEntry / AssetEntry INR value"]
        M2["INR slice = assetValueInr × pct / 100<br/>(negative balances clamped to 0)"]
    end
    subgraph Pass2["Pass 2 — auto-assign waterfall (if autoAssignGoals)"]
        A1["Goals sorted by targetDate asc<br/>(nulls last, then createdAt, then id)"]
        A2["Investment pools by liquidity tier: T1 Liquid/FD → T2 Debt/Bonds →<br/>T3 MF/ETF/Equity/METALS/CRYPTO → T4 Retirals<br/>(largest remaining pool first, id tie-break)"]
        A3["Spill into needInr = max(0, targetAmountInr − manualAllocatedInr)<br/>until goal fully funded or pool exhausted"]
    end
    Engine --> Pass1
    Pass1 --> Pass2
    Pass2 --> Out["GoalAllocated[]<br/>manualAllocatedInr, autoAllocatedInr, effectiveCurrentInr,<br/>fundingMode, allocations (manual then auto items)"]
    Out --> Calc["CalculationService / PortfolioReadService<br/>derive fundedPct, status, requiredMonthlyContribution,<br/>projectedCompletion from effectiveCurrentInr"]
```

- **Effective corpus**: when `autoAssignGoals` is on **or** a manual link resolved to a positive
  slice, `effectiveCurrentInr = manualAllocatedInr + autoAllocatedInr` drives `fundedPct`,
  `status`, `requiredMonthlyContribution` and `projectedCompletion`. Otherwise the goal is in
  **`MANUAL_FALLBACK`** and reads its tracked `currentValueInr` — a goal carrying only dangling
  or zero-value allocations (sold holdings, ₹0 assets) with auto-assign off falls back rather than
  showing ₹0.
- **Funding mode**: `MANUAL_LINKS` (manual only) · `AUTO_ASSIGNED` (waterfall only) · `MIXED` ·
  `MANUAL_FALLBACK`.
- **Validation & safety**: `ProfileService` validates `allocations[]` on goal create/update
  (owner-scoped `assetId`, `0 < allocationPct ≤ 100`, no duplicate `(assetType, assetId)` per
  goal, cross-goal manual total ≤ 100% per source asset). Deleting an investment or asset prunes
  orphaned `GoalAllocation` entries; `ZerodhaService` preserves stable ids across re-syncs and
  prunes dangling allocations for sold holdings (§7.2). `autoAssignGoals` is persisted on the
  profile and toggled via `PUT /api/profile/goals/settings`.

```mermaid
flowchart LR
    Profile["FinancialProfileDocument<br/>(incomes, expenses, investments, assets, liabilities, goals)"] --> Calc["CalculationService.calculate()"]
    Settings["UserSettingsDocument<br/>(DOB, retirementAge, expectedReturnRate, inflationRate)"] --> Calc
    Calc -->|"Cash flow: expensePA = non-SAVINGS + 12×EMI<br/>savingsPA = incomePA − expensePA"| Cash["savingsRate = savingsPA/incomePA<br/>monthly net savings = savingsPA/12"]
    Calc -->|"Runway: monthlyExpenses = NEED(includeInRunway) + totalMonthlyEmi<br/>emergencyTarget = 6 × monthlyExpenses<br/>runwayMonths = liquidAssets ÷ monthlyExpenses"| Run["Emergency fund & runway"]
    Calc -->|"FIRE: fireAmount = 25 × non-SAVINGS(includeInFIRE)<br/>Coast-aware TVM → yearsToFire, fireRequiredMonthlySavings,<br/>fireMonthlySavingsSurplus"| Fire["FIRE pace"]
    Calc -->|"Goals: GoalAllocationEngine two-pass (manual + auto-assign waterfall)<br/>→ effectiveCurrentInr → fundedPct,<br/>requiredMonthlyContribution, status,<br/>projectedCompletion, monthsRemaining"| Goals["goalsSummary<br/>(total/onTrack/behind/completed,<br/>autoAssignGoals, unallocatedInvestmentsInr)"]
    Cash --> Summary["DashboardSummary"]
    Run --> Summary
    Fire --> Summary
    Goals --> Summary
```

- **Category breakdown** for METALS / LIQUID / DOMESTIC / INTERNATIONAL (categories overlap;
  percentages use the full investment total as denominator regardless of filters).
- Known limitations: `yearsToFire` returns `null` when the real rate is ≤ 0 and savings can't
  close the gap, and `fireRequiredMonthlySavings` is `null` without a DOB or after retirement age;
  liabilities and FX-fallback totals may mix currencies, see [requirements.md](requirements.md) DATA-7.

### 4.6 Scheduled Jobs

| Job | Schedule | Purpose |
|---|---|---|
| `NavRefreshScheduler` | fixed delay 6 h (10 min startup delay) | Refresh cached NAVs for CAS-imported MF investments |
| `SnapshotService` | cron `0 5 0 1 * *` | Monthly auto-snapshot |
| `NewsScheduler` | cron `0 0 8 * * *` (Asia/Kolkata) | Daily news ingestion + relevance scoring + AI analysis |

### 4.7 Usage analytics (self-hosted Umami)

`AnalyticsEventService` (`service/`, driven by `config/AnalyticsProperties` under
`app.analytics.*`; **no-op when `umami-url`/`website-id` are unset**) forwards deterministic,
pseudonymous adoption events to Umami's tracking API on a virtual thread:

| Event | Fired from |
|---|---|
| `login` | `OAuth2SuccessHandler.onAuthenticationSuccess` (never for demo `/api/auth/demo`) |
| `cas_import_completed` / `cas_import_failed` | `CasImportController.importCasInternal` (manual + auto; no event on sidecar 503) |
| `zerodha_sync_completed` / `zerodha_sync_failed` | `ZerodhaService.syncPortfolio` (no event on 503 unconfigured / 422 decrypt) |

`payload.id` (`distinct_id`) = version-5 UUID from SHA-256(`"networth.analytics" + userId`) so
events chain per user across days without PII (`hostname` is normalized to the bare host and
delivery uses bounded 5 s timeouts on virtual threads). The frontend injects `{VITE_UMAMI_URL}/script.js`
(`src/utils/analytics.js`) only for authenticated, non-demo sessions — page views/visitors come
from there; the adoption numbers come from the server-side events. Full setup, metric mapping,
and the SQL/Atlas runbooks: [`analytics.md`](analytics.md).

---

## 5. Frontend Architecture

React 19 SPA, Tailwind v4 with the semantic design tokens from
[`design.md`](design.md) §3, React Router 7, Recharts 3, Axios. `App.css` holds `@theme`
tokens and component styles; dark mode via `data-theme` (`nw-theme` localStorage key).

```
frontend/src/
├── pages/        LoginPage, AuthCallbackPage, DashboardPage, InvestmentsPage, AssetsPage,
│                 LiabilitiesPage, BudgetPage, GoalsPage, NewsPage, ProfilePage, SettingsPage
├── components/
│   ├── common/   Modal, CasDropZone, TransactionHistoryModal, MobileAccordionRow,
│   │             GroupName
│   └── layout/   Navbar, Sidebar, PageContainer
├── context/      AuthContext (AuthProvider + useAuth)
├── hooks/        useUser, useProfile, useDashboard, useSnapshots, useIsMobile, useTheme
├── services/     api.js (axios + JWT interceptors), auth.js, profile.js, dashboard.js,
│                 user.js, news.js, zerodha.js
└── utils/        formatCurrency.js (formatINR / formatPercent / formatCompact),
                 analytics.js (Umami tracker injection, env + demo gated)
```

API base: `VITE_API_BASE_URL || '/api'` — relative in Vite dev and Docker Nginx; cross-origin
(`https://networth-api.duckdns.org/api`) on Vercel, with CORS locked to the Vercel origin.
`frontend/vercel.json` provides the SPA rewrite. Auth token lives in `localStorage`
(`networth_auth_token`) with a redirect-loop guard.

Pages mirror the Excel-tracker sections: Dashboard (FIRE savings pace KPI + asset KPIs in a four-card
`.dashboard-kpis` grid, charts, FIRE gauge, inline-editable retirement age, **Goals card** from
`goalsSummary` — aggregate progress + top-3 goal bars + "View all goals →"), Investments (CRUD + CAS
drop zone + Zerodha sync + category rollups),
Assets, Liabilities, Budget (income + expenses, Need/Want/Savings), **/goals** (Issues #34/#37:
goal cards with status chips, allocation-aware funded % bars and effective INR amounts,
`< 1 month left` countdown, allocation breakdown with collapse past 4 links, auto-assign toggle,
create/edit/delete modal incl. an allocations editor that links holdings/assets to the goal and
excludes already-linked assets, empty state), News (feed with pins and AI analysis), Profile,
Settings (incl. MCP key management).

---

## 6. MCP Server (`mcp-server/`)

Standalone Spring Boot app (Spring AI MCP server, webmvc/Streamable HTTP, port 8080).
Stateless and read-only: every request authenticates via `McpApiKeyFilter` (Bearer
`keyId.secret`), verifies the key against the `mcp_api_keys` collection (SHA-256 hash,
expiry, revocation), resolves the owner, then executes owner-scoped queries. Note: the
`scopes` recorded on a key are validated at key creation (`McpApiKeyService`); the
filter itself does not re-check scopes per request.

Tools exposed (camelCase — [`@Tool`](https://docs.spring.io/spring-ai/) does not set a
snake_case name):

| Tool | Inputs | Output |
|---|---|---|
| `getFinancialSummary` | — | `totalInvestments`, `totalAssets`, `totalLiabilities`, `netWorth` + metadata/warnings |
| `getPortfolioHoldings` | optional `investmentType`; limit ≤ 100 | `id`, `name`, `investmentType`, `currentValueINR`, `currency`, `valuationDate` (`navDate`) |
| `getNetworthHistory` | optional ISO date range; limit ≤ 100 | Snapshots: `snapshotDate`, `netWorth`, `totalAssets`, `totalLiabilities` + metadata/warnings |
| `getFinancialGoals` (Issues #34/#37) | owner-scoped; limit ≤ 100 | Response-level `autoAssignGoals`, `unallocatedInvestmentsInr`; per goal: `id`, `name`, `category`, `targetDate`, `targetAmount`/`currentValue` (+ INR), `manualAllocatedInr`, `autoAllocatedInr`, `effectiveCurrentInr`, `fundingMode`, `allocations[]` (resolved manual + auto items with `assetType`, `assetId`, `name`, `allocationMode`, `allocationPct`, `allocatedAmountInr`, `assetCurrentValueInr`), `fundedPct`, `requiredMonthlyContribution`, `status`, `projectedCompletion`, `monthsRemaining` — INR-normalized, effective-corpus aware; default 12% expected return |

No model key, no chat state, no caches, no write tools. Reads use `MCP_MONGO_URI`
(separate read-only Atlas user in prod). Deployment: Coolify service behind
`https://networth-mcp.duckdns.org`, hardened (`read_only`, tmpfs, no-new-privileges).

Planned-but-not-implemented tools and the Hermes monitoring workflow are tracked in
[docs/plans/ai-portfolio-mcp-plan.md](plans/ai-portfolio-mcp-plan.md) and [TODO.md](TODO.md).

---

## 7. Imports & External Integrations

### 7.1 CAS PDF import

`POST /api/cas/import` (multipart PDF + PAN password) → `CasImportService` →
`casparser-sidecar` (`POST /parse`, FastAPI + casparser) → scheme matching by AMFI/ISIN →
create/update `InvestmentEntry`s (`source=CAS_IMPORT`) + `MutualFundTransactionDocument`s in a
separate collection (dedup on `investmentId + date + amount + units + description`) → live NAVs
from mfapi.in. Transactions endpoint is ownership-checked.

Manual and automated imports share one **per-user rate limit** (`CasRateLimitService` +
`cas_import_rate_limits`: 1 successful import per 10 minutes plus a rolling 3-failed-attempt
burst guard). Blocked attempts return `429` with `Retry-After` + `nextAllowedAt`. When a
10-character PAN password contains lowercase letters and the sidecar rejects it with `4xx`
(→ `CasParseException`), the backend auto-retries once with the uppercase PAN. Sidecar
connectivity failures or `5xx` are a service outage (`CasSidecarUnavailableException` →
`503`), which does **not** retry the PAN and does **not** consume the failed-attempt budget.

The frontend `CasDropZone` modal runs a client-side **PDF pre-flight** first (rejects non-PDF
magic `%PDF-`, warns when `/Encrypt` is missing — a typical Print-to-PDF re-save) and shows a
live 10-minute cooldown countdown. An optional ₹0 **Gmail Apps Script flow** uses a revocable
scoped `nwc_<keyId>.<secret>` bearer token (`GET/POST/DELETE /api/cas/auto-keys`,
`CasImportTokenFilter`, SHA-256-hashed in `cas_auto_keys`) against `POST /api/cas/import/auto`;
the script keeps the user's own `CAS_TOKEN`/`CAS_PASSWORD` in its script properties, backs off
on `429`, and labels the email only on `200 OK`.

### 7.2 Zerodha Kite sync (per-user credentials)

Every user stores their own Kite Connect API key and secret via
`PUT /api/zerodha/credentials` (`{apiKey, apiSecret}`). The pair is validated (non-blank, no
whitespace), encrypted with AES-256-GCM, and upserted into `zerodha_credentials` (one document
per user, unique `userId`), storing only a masked key preview. `GET` reports
`{configured, apiKeyMasked, updatedAt}` (no secrets); `DELETE` removes the pair. The key is
SHA-256 of `"zerodha-credentials-v1:" + app.crypto.secret`, where `app.crypto.secret` resolves
`${APP_ENCRYPTION_KEY:${JWT_SECRET:<dev default>}}`; ciphertext carries a `v1:` prefix.
There is **no server-level fallback** — `.env` `KITE_API_KEY`/`KITE_API_SECRET` were removed.

Flow: `GET /api/zerodha/login-url` (decrypts the caller's stored credentials; 503 when
unconfigured, 422 when stored ciphertext cannot be decrypted) → Kite login (passing
`zerodha_state` and `zerodha_origin` in `redirect_params`) → Kite redirects to the stateless,
shared public `GET /api/zerodha/callback` → backend validates `zerodha_origin` against
`FRONTEND_URL` + `CORS_ALLOWED_ORIGINS` (falling back to `FRONTEND_URL`) and 302-redirects to
`{origin}/investments` with `request_token` and `zerodha_state` → `POST /api/zerodha/sync`
(decrypts the same user's credentials, 503/422 as above; Kite 401/403 maps to a 401 pointing
at Settings) → `KiteConnect.generateSession` → holdings, MF holdings, margins → clean-replace
`source=ZERODHA` investments (manual & CAS entries untouched) → ephemeral access token
discarded. Categorization: every Zerodha entry starts with `["LIQUID","DOMESTIC"]`; gold
securities (SGB*, *GOLD*, *SILVER*) additionally get `METALS`; `MON100`/`NASDAQ`/`S&P500`
symbols set `investmentType = ETF` but currently stay `["LIQUID","DOMESTIC"]` (no
`INTERNATIONAL` tag — see [TODO.md](TODO.md) quality debt).

**Stable identities & goal-link safety (Issue #37)**: re-syncs index the previous
`source=ZERODHA` entries by a natural key — `type:isin:<isin>`, else `type:folio:<folio>:<name>`,
else `type:<name>` — and reuse the matched entry's `id`/`createdAt` so `GoalAllocation.assetId`
links keep resolving across syncs without a fresh UUID. Ids from the last sync that did not
survive (sold/removed holdings) are computed and any dangling `(INVESTMENT, soldId)` goal
allocations are pruned in the **same** Mongo `Update` that replaces `investments` (when something
was actually sold), so a re-sync can never leave orphaned links behind.

The callback remains stateless and shared across all users; the user identity is proven only
by the JWT on `sync` (the callback merely relays the one-time `request_token` to the frontend).

### 7.3 News analyzer

Daily cron (Asia/Kolkata): fetch configured feeds (Zerodha Pulse HTML, NSE corporate actions) →
dedupe & rank by relevance score (`NewsRelevanceMatcher`) → drain any queued `PENDING` articles
and analyze top articles via an OpenAI-compatible endpoint (summary, sentiment, affected holdings
with stance/hypothesis/horizon, evidence, caveats) → store in `news_articles` with 7-day
retention. UI shows pinned + completed articles first, with manual refresh supported. Degrades
gracefully without `NEWS_AI_API_KEY`.

### 7.4 FX rates

`ExchangeRateService` converts non-INR amounts via open.er-api.com with a 1-hour cache and a
fail-open fallback (return the stored amount, warn in logs) — the source of the mixed-currency
limitation noted above.

---

## 8. Deployment

Two topologies:

- **Local dev** (`docker-compose.yml`): frontend :5050, backend :6060 (`SPRING_PROFILES_ACTIVE=dev` —
  dummy user, no OAuth required), sidecar :7070, mcp-server :8080 (loopback-bound), MongoDB
  external via `.env`.
- **Production — live & E2E verified** (`deploy/coolify/docker-compose.yml`): Coolify on
  Oracle Free ARM64 runs backend + sidecar + mcp-server + **umami + umami-db (self-hosted
  analytics)** with Traefik TLS on `*.duckdns.org`; frontend on Vercel (`https://networth.jm360.in`,
  with `https://networth-ui.vercel.app` also retained in `CORS_ALLOWED_ORIGINS`) with `VITE_API_BASE_URL`
  pointing at the API; Atlas M0 with `MONGO_URI`
  (read/write) and `MCP_MONGO_URI` (read-only). Backend runs `SPRING_PROFILES_ACTIVE=prod`,
  Swagger disabled, healthchecks on `/api/health`. Automated deploys on `master` run via
  [`.github/workflows/deploy-coolify.yml`](../.github/workflows/deploy-coolify.yml) over
  Tailscale (`tailscale/github-action`) once the `Tests` workflow succeeds. Verified end-to-end (2026-12): Google
  sign-in with the allowlisted account, zero CORS errors, and CAS PDF uploads through Coolify
  to Atlas.

Production artefacts and exposure: `deploy/coolify/docker-compose.yml` +
`deploy/coolify/.env.example` hold the stack and env matrix (`SPRING_PROFILES_ACTIVE`,
`MONGO_URI`, `MCP_MONGO_URI`, `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS`, `APP_ENCRYPTION_KEY`,
`DEMO_AUTH_ENABLED`, `NEWS_AI_*`, `CAS_IMPORT_*`, `ANALYTICS_UMAMI_URL`,
`ANALYTICS_UMAMI_WEBSITE_ID`, `UMAMI_APP_SECRET`, `UMAMI_DB_*`); `deploy/oracle/` holds sanitized Nginx/Docker
templates; `frontend/vercel.json` provides the SPA rewrite. Publicly reachable: the API, MCP,
and analytics (Umami, owner-login) hosts only. `casparser-sidecar` stays internal,
`SWAGGER_ENABLED=false` makes `/swagger-ui.html`
404, and unauthenticated `/api/**` returns a JSON 401.

Security posture: JWT-protected API, email allowlist, CORS allowlist, ownership checks on
transactions and per-owner queries everywhere, mcp-server hardened container, secrets only via
environment, and per-user Zerodha credentials encrypted at rest with AES-256-GCM
(`zerodha_credentials`, key derived from `APP_ENCRYPTION_KEY`/`JWT_SECRET`).

---

## 9. Testing & Verification

- Backend: JUnit + embedded MongoDB integration tests — security (`SecurityIntegrationTest`,
  JWT/OAuth2/one-time-code suites), ownership (`CasImportControllerOwnershipTest`),
  Zerodha mapping, MCP key lifecycle, news matching, Umami payloads (`AnalyticsEventServiceTest`
  via `MockRestServiceServer`). Run: `mvn test` (CI also enforces
  Checkstyle per GitHub Actions workflow).
- MCP server: `mcp-server/src/test` protocol/tool tests.
- Frontend: `npm run lint && npx prettier --check .`, `npm run build`.
- E2E: `docker compose up -d` local flows (login, CRUD, imports, news, MCP handshake).
- Production verification checklist (repeat after deployment or a security/env change):
  1. **Security gate** — `GET /api/profile` without a token → JSON `401`;
     `/swagger-ui.html` → `404`; the sidecar port is unreachable from the internet.
  2. **Google OAuth + allowlist** — a non-allowlisted account is rejected; an allowlisted
     account signs in, sees existing portfolio data, and logs zero CORS errors.
  3. **Core flows** — CAS PDF upload (up to 20 MB) reaches Atlas through Coolify; Zerodha sync
     returns to `/investments` and completes; an MCP key from **Settings → MCP access** is
     accepted by `POST /mcp` with a valid Bearer header and rejected without one.
