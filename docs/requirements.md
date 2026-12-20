# Personal Net Worth Calculator — Requirements

Derived from the implemented system and the original product brief (Excel-tracker replacement).
Status markers: ✅ implemented · 🚧 partial · ⬜ pending.
UI behaviour follows the design contract in [`design.md`](design.md) (theme architecture,
tokens, components, screen specs, metric-honesty rules).

## 1. Product Goal

A full-stack web application that tracks personal net worth, investments, assets, liabilities,
budget expenses, and F.I.R.E. (Financial Independence, Retire Early) progress — replacing an
Excel-based workflow. Single-owner, self-hosted deployment with AI-assistant (MCP) read access
and automated portfolio-news monitoring.

## 2. Functional Requirements

### 2.1 Authentication & Identity

| ID | Requirement | Status |
|---|---|---|
| AUTH-1 | Sign in with Google OAuth 2.0 (authorization-code flow via Spring Security). | ✅ |
| AUTH-2 | Issue a stateless JWT (24 h) to the frontend after a one-time code exchange; frontend sends `Authorization: Bearer` on every API call. | ✅ |
| AUTH-3 | Reject logins from accounts whose email is not on the configurable allowlist (`AUTH_ALLOWED_EMAILS`); require verified emails. | ✅ |
| AUTH-4 | One-time migration of the seeded `dummy-local-dev` user to the real Google identity (`MIGRATE_DUMMY_USER_EMAIL`) preserving all linked records. | ✅ |
| AUTH-5 | Dev profile bypass: `dev` Spring profile permits all requests and seeds a dummy user; production (`prod`) never runs it. | ✅ |
| AUTH-6 | Logout endpoint clearing client token. | ✅ |
| AUTH-7 | Public Demo Account: `POST /api/auth/demo` (no auth) returns a demo-scoped JWT for the canonical sample persona; `GET /api/auth/config` (no auth) exposes the `demoEnabled` toggle (`DEMO_AUTH_ENABLED`, default true); demo user data is reset to the canonical sample dataset on every backend startup; demo mode blocks external/costly/credential actions — news refresh, MCP API key create/revoke, Zerodha login/sync/credential save/delete, and CAS import/NAV refresh — with HTTP 403 while standard CRUD and read endpoints stay enabled (demo `GET /api/zerodha/credentials` returns `{configured:false}`). | ✅ |

### 2.2 Financial Data Management (CRUD)

| ID | Requirement | Status |
|---|---|---|
| DATA-1 | Investments CRUD with type (EQUITY, BONDS, DEBT, ETF, RETIRALS, FIXED_DEPOSITS, CASH_EQUIVALENT), invested/current values, currency, and category tags (METALS, LIQUID, DOMESTIC, INTERNATIONAL — multi-tag allowed). | ✅ |
| DATA-2 | Assets CRUD with acquisition cost, current value, currency, % change. | ✅ |
| DATA-3 | Liabilities/loans CRUD with outstanding amount, EMI, ROI, loan type (OD/REGULAR), first EMI date, tenure, remaining EMIs. | ✅ |
| DATA-4 | Income sources CRUD with amount, currency, frequency (MONTHLY/YEARLY/...). | ✅ |
| DATA-5 | Expenses CRUD with Need/Want/Savings category, amount, frequency, server-computed monthly/annual INR amounts. | ✅ |
| DATA-6 | All monetary entries carry a currency with server-computed INR equivalents. | ✅ |
| DATA-7 | Liability amounts and FX-fallback totals may mix currencies; consolidated mixed-currency totals are a known limitation. | 🚧 |

### 2.3 Imports & Live Pricing

| ID | Requirement | Status |
|---|---|---|
| IMP-1 | CAS PDF import: upload consolidated account statement to a FastAPI sidecar (`casparser`), parse MF holdings and transactions, deduplicate on re-import, and link transactions to investments. | ✅ |
| IMP-2 | Zerodha Kite Connect sync with **per-user credentials**: each user saves their own API Key/Secret in Settings (`GET/PUT/DELETE /api/zerodha/credentials`), stored AES-256-GCM encrypted in `zerodha_credentials` with only a masked key preview returned. No server-level `KITE_API_KEY`/`KITE_API_SECRET` fallback — login-url and sync fail with HTTP 503 until the user configures credentials. Import equities, ETFs, SGBs, Coin MF holdings, and trading cash balance; clean-replace previous `source=ZERODHA` entries only. Re-syncs **preserve stable `InvestmentEntry.id`s** via a natural key (`type:isin:<isin>`, else `type:folio:<folio>:<name>`, else `type:<name>`) so goal allocation links keep resolving, and prune dangling `(INVESTMENT, soldId)` goal allocations atomically with the investments write (Issue #37). E2E verified against a real Kite login. | ✅ |
| IMP-3 | Live MF NAV pricing from mfapi.in, cached in `mf_nav_cache`; scheduled refresh every 6 h plus on-demand refresh endpoint. | ✅ |
| IMP-4 | FX rates for INR conversion from open.er-api.com with 1 h cache; fallback to stored value on failure. | ✅ |
| IMP-5 | CAS import rate limiting: per-user 10-minute cooldown shared across manual (`POST /api/cas/import`) and automated (`POST /api/cas/import/auto`) imports; a rolling window of failed parse attempts (default 3) locks further imports; blocked attempts return 429 with `Retry-After` + `nextAllowedAt`. | ✅ |
| IMP-6 | Optional hands-free CAS automation: revocable scoped `nwc_<keyId>.<secret>` tokens via `GET/POST/DELETE /api/cas/auto-keys`, secret hashed (SHA-256) at rest, token validated by `CasImportTokenFilter` on `POST /api/cas/import/auto`, least-privilege 403 on all other routes, plus guided UI + copy-ready Google Apps Script. | ✅ |

### 2.4 Dashboard & Calculations

| ID | Requirement | Status |
|---|---|---|
| CALC-1 | Net worth = assets + investments − liabilities (INR-normalized where possible). | ✅ |
| CALC-2 | KPIs: total assets, total liabilities, income PA, savings PA (income minus NEED, WANT and loan EMIs), emergency fund (6 × `monthlyExpenses` vs liquid assets), runway (`liquidAssets ÷ monthlyExpenses`, months/years), liquid assets — where `monthlyExpenses = NEED(includeInRunway) + totalMonthlyEmi`. | ✅ |
| CALC-3 | F.I.R.E. amount (25× annual non-SAVINGS expenses flagged `includeInFIRE`; **finite loan EMIs excluded**), FIRE gap, Coast-aware `yearsToFire` plus `fireRequiredMonthlySavings` / `fireMonthlySavingsSurplus` from Coast-aware TVM (net worth compounded at the real monthly rate with monthly net savings `savingsPA / 12`). | ✅ |
| CALC-4 | Investment category breakdown with per-category share of total (filter-independent denominator). | ✅ |
| CALC-5 | Retirement countdown from configurable retirement age and DOB. | ✅ |
| CALC-6 | Dashboard charts: net-worth-over-time line, category pie, expense breakdown, FIRE gauge. | ✅ |
| CALC-7 | Dashboard FIRE savings pace (compact `FireSavingsPaceCard` in slot 1 of the `.dashboard-kpis` grid): Coast-aware required monthly net savings (`fireRequiredMonthlySavings`) vs. current (`savingsPA / 12`) shown side-by-side with a status badge (`✓ FIRE achieved` · `✓ Coast FIRE` · `On pace` · `↑ Ahead` / `↓ Short` · `Setup needed`), and Coast-aware `yearsToFire` symmetry (`current == required ⇔ yearsToFire == yearsToRetirement`). | ✅ |
| CALC-8 | Cash-flow & runway EMI alignment: include `totalMonthlyEmi` in `savingsPA`/`savingsRate` and `monthlyExpenses` (`NEED` with `includeInRunway` + EMIs, raising `emergencyFundTarget` and tightening `runwayMonths`) while excluding finite EMIs from perpetual `25×` `fireAmount`. | ✅ |

### 2.5 Historical Tracking

| ID | Requirement | Status |
|---|---|---|
| HIST-1 | Manual snapshot endpoint and snapshot listing for the net-worth-over-time chart. | ✅ |
| HIST-2 | Monthly auto-snapshot (1st of month at 00:05). | ✅ |

### 2.6 Portfolio News Analyzer

| ID | Requirement | Status |
|---|---|---|
| NEWS-1 | Scheduled daily ingestion (cron, Asia/Kolkata) from configured RSS/HTML/NSE feeds with per-run article caps and retention-based expiry (7 days). | ✅ |
| NEWS-2 | Relevance matching of articles against the user's holdings and macro topics, with relevance scoring and matched-holding/topic tags. | ✅ |
| NEWS-3 | Optional AI analysis (configurable OpenAI-compatible endpoint) producing summary, sentiment, affected holdings with stance/hypothesis/horizon, evidence, and caveats. Graceful degradation when no API key is configured. | ✅ |
| NEWS-4 | News listing UI with pin/unpin, manual refresh, and per-article detail. | ✅ |

### 2.7 AI Assistant Access (MCP)

| ID | Requirement | Status |
|---|---|---|
| MCP-1 | Standalone, stateless Spring AI MCP server (Streamable HTTP, port 8080) reading the same MongoDB with a separate (read-only) URI. | ✅ |
| MCP-2 | Bounded, read-only tools: `getFinancialSummary`, `getPortfolioHoldings`, `getNetworthHistory` with owner-scoped queries. | ✅ |
| MCP-3 | Home-issued API keys (`mcp_api_keys`): show-once plaintext, hashed storage, `keyId.secret` bearer format, expiry, revocation, scopes validated at creation; management UI in Settings. | ✅ |
| MCP-4 | Additional tools (`get_budget_and_liabilities`, scenario evaluation) from the MCP plan. | ⬜ |
| MCP-5 | Interactive client (ChatGPT/Gemini) connection proof and Hermes shadow-mode monitoring. | ⬜ |

### 2.8 User Profile & Settings

| ID | Requirement | Status |
|---|---|---|
| USER-1 | Profile page: Google avatar, editable first/last name; email read-only. | ✅ |
| USER-2 | Settings: DOB, currency code, retirement age, expected return rate, inflation rate. | ✅ |
| USER-3 | Light/dark theme toggle persisted as `nw-theme`, built on the semantic design tokens in [`design.md`](design.md) §3. | ✅ |

### 2.9 Usage & Adoption Analytics

| ID | Requirement | Status |
|---|---|---|
| ANA-1 | Owner-visible adoption metrics (unique logins, CAS/Zerodha importers, returning logins, repeat importers, month-over-month retention) via **self-hosted Umami** on the Coolify stack. | 🚧 code ✅ · deploy + live verification pending |
| ANA-2 | Server-side `login`, `cas_import_completed`/`_failed`, `zerodha_sync_completed`/`_failed` events forwarded to Umami's `/api/send`, fire-and-forget (an analytics outage never breaks login/import/sync) and disabled when `ANALYTICS_UMAMI_URL`/`ANALYTICS_UMAMI_WEBSITE_ID` are unset. | ✅ |
| ANA-3 | Pseudonymous stable identity: each user maps to a deterministic UUID derived from their `userId` (SHA-256) so events chain across days with no email or financial data leaving the app. | ✅ |
| ANA-4 | Demo/private exclusion: the public demo account (login, imports, sync) and demo frontend sessions produce **no** analytics events. | ✅ |
| ANA-5 | Frontend tracker (`VITE_UMAMI_URL`/`VITE_UMAMI_WEBSITE_ID` gated) adds page-view/visitor context for authenticated real users only. | ✅ |

### 2.10 Public Calculators

Seed calculators for `fire`, `emi` and `sip-growth` behind a versioned, unauthenticated API
plus a public web surface. FIRE maths is shared with the dashboard via `FinancialMath` — no
duplicated formulas; `emi`/`sip-growth` are genuinely new, unit-tested formulas.

| ID | Requirement | Status |
|---|---|---|
| PUB-1 | Code-driven calculator registry: `{id, displayName, category, description, inputSchema, assumptions, compute}` as a single config/provider per calculator (`CalculatorDefinition` + `@Configuration` bean providers), pure and deterministic. | ✅ |
| PUB-2 | Seed calculators `fire` (25× corpus + Coast-aware years), `emi` (amortised monthly payment) and `sip-growth` (step-up monthly SIP future value). FIRE maths extracted from `CalculationService` into `FinancialMath` without duplicating formulas. | ✅ |
| PUB-3 | Contract-first public API in `backend/api/networth-api.yaml`: `GET /api/v1/calculators`, `GET /api/v1/calculators/{id}`, `POST /api/v1/calculators/{id}` — unauthenticated (`security: []`), responses carry `inputs`, `result`, `assumptions` and `calculator_url`. | ✅ |
| PUB-4 | Dynamic public calculator page `/calculators/:slug` (form rendered from `input_schema` → POST → result + assumptions) and `/calculators` index grouped by category — public, no login, light/dark via the existing tokens, mobile-first, loading/error states, unknown slug → friendly not-found. | ✅ (E2E verified) |
| PUB-5 | Navigation entry "Calculators" in the sidebar and mobile More sheet. | ✅ |
| PUB-6 | RFC 9457 `application/problem+json` errors with stable codes `BAD_REQUEST` (also for a missing/empty `inputs` body), `UNKNOWN_CALCULATOR`, `INVALID_ARGUMENTS` (with per-field `errors`), `CALCULATION_UNAVAILABLE`, `RATE_LIMITED`, `METHOD_NOT_ALLOWED` (405), `UNSUPPORTED_MEDIA_TYPE` (415); `Retry-After` on 429. | ✅ |
| PUB-7 | Unversioned `/api/calculators` aliases maintained for convenience; `/api/v1` is canonical. | ✅ |
| PUB-8 | Per-IP rate limiting (default 30 req/min per the `public-api.rate-limit.*` env), returning 429 with `Retry-After` when exceeded; trusted **right-most** `X-Forwarded-For` token (nginx appends the real client IP last), bounded in-memory map that evicts expired one-minute windows beyond `max-tracked-ips`; test seams (injected `Clock`, `reset()`, `trackedWindowCount()`). | ✅ |
| PUB-9 | Input validation per `input_schema`: required checks, numeric range (min/max), enum membership for `select`, boolean coercion, ISO `date` — 422 with per-field errors. | ✅ |
| PUB-10 | Compute edge cases unit-tested: zero/negative inputs, 1-month horizon, 0 interest rate, unreachable FIRE, already-at-FIRE returns 0 years, NaN/±Infinity rejected (422 per-field "must be a finite number"), fractional years/tenure round to whole months. | ✅ |
| PUB-11 | No new MongoDB collections — the registry is code-driven; `docs/ERD.md` unchanged. | ✅ |
| PUB-12 | Security: public paths permitAll (`/api/**/calculators/**`), Swagger documents the public surface, rate limit protects unauthenticated abuse. | ✅ |
| PUB-13 | Phase 2 (catalogue expansion 30+, tax rule versioning, zero-auth sandbox, public MCP endpoint, CLI) is explicitly deferred — documented, not implemented. | ⏸ deferred |

### 2.11 Goals & Planning

User-defined savings goals embedded in `financial_profiles.goals[]` (Issues #34 & #37): target amount,
target date, category, currency, funded %, required monthly contribution, on-track/behind status,
and projected completion — surfaced on the `/goals` page, the Dashboard Goals card, and the
read-only MCP tool. Derived metrics are computed server-side from **INR-normalized amounts**
(never persisted). Issue #37 adds **linked-asset attribution** — goals may pin specific
`investments[]`/`assets[]` with a percentage split, and unallocated investments are auto-assigned
into goals by an **auto-assign maturity waterfall** (profile-level `autoAssignGoals` toggle, on by
default) — with an effective corpus (`manualAllocatedInr + autoAllocatedInr`) driving the derived
metrics unless the goal falls back to its tracked `currentValue`.

| ID | Requirement | Status |
|---|---|---|
| GOAL-1 | **Goal CRUD.** `goals[]` embedded in `FinancialProfileDocument`: `id` (UUID), `name` (required, trimmed, ≤ 80), `targetAmount` (> 0), `currency` (defaults to profile currency/INR, strict ISO `^[A-Z]{3}$`, INR equivalent per DATA-6), `currentValue` (≥ 0, default 0), `targetDate` (required ISO date, strictly future), `category` (EMERGENCY · EDUCATION · WEDDING · HOME · CAR · VACATION · RETIREMENT · CUSTOM, default CUSTOM), `notes` (≤ 500); derived fields never persisted; JSON 400 validation; userId-scoped ownership. | ✅ |
| GOAL-2 | **Contract-first endpoints** in `networth-api.yaml`: `GET /api/profile` returns `goals[]`; `POST /api/profile/goals`, `PUT /api/profile/goals/{id}`, `DELETE /api/profile/goals/{id}`; DELETE → 204; unknown/foreign `{id}` → 404. | ✅ |
| GOAL-3 | **Funded percentage.** `fundedPct = clamp(currentValue / targetAmount × 100, 0, 100)` rounded to 1 decimal, computed in `CalculationService` and shared by API summary, dashboard card, `/goals` page and MCP tool. With Issue #37 the numerator is the **effective corpus** (`effectiveCurrentInr` = manual + auto allocated INR) when the goal is allocated; in `MANUAL_FALLBACK` (auto-assign off, no manual links) it stays on the raw stored `currentValue`/`targetAmount` values (FX-invariant ratio). | ✅ |
| GOAL-4 | **Required monthly contribution** from the compound annuity `FV = P·((1+r)^n − 1)/r + currentValue·(1+r)^n` (`n` = whole months to target, `r = expectedReturnRate/12`, solve for `P`, 0 when already funded/coast-funded, `(target−current)/n` when `r ≈ 0`, null when the target date passed or target ≤ 0, rounded to the nearest rupee). | ✅ |
| GOAL-5 | **Status & projection:** `COMPLETED` when funded; `ON_TRACK` when `currentValue·(1+r)^n ≥ targetAmount`; else `BEHIND` (also for corrupt non-positive targets); `projectedCompletion` = ISO `YYYY-MM` when the corpus alone compounds to target (null when unreachable or > 1200 months); `monthsRemaining` returned. | ✅ |
| GOAL-6 | **Aggregate in dashboard:** `GET /api/dashboard/summary` gains `goalsSummary` `{total, onTrack, behind, completed, totalTargetInr, totalCurrentInr, items[]}` computed inside `CalculationService.calculate(userId)`. | ✅ |
| GOAL-7 | **Frontend `/goals` page:** route + nav item; goal cards (name, category badge, target date + months-left countdown incl. «< 1 month left», progress bar, INR amounts shown as effective/allocation-aware, status chip, required monthly contribution, projected completion, resolved allocation breakdown with collapse after 4); create/edit modal (name, category, target amount, current value, target date ≥ tomorrow, notes ≤ 500, **allocations editor** that links holdings/assets to the goal and excludes already-linked assets from the select); auto-assign toggle; delete with confirmation; empty state; light/dark + mobile; loading/error states. | ✅ |
| GOAL-8 | **Dashboard card:** "Goals" panel from `goalsSummary` — total goals, aggregate progress bar (green when nothing behind or ≥ 100%), on-track vs behind counts, top-3 progress bars (progress driven by the effective corpus where allocated), "View all goals →" link, empty-state CTA. | ✅ |
| GOAL-9 | **MCP read tool:** `getFinancialGoals` in `mcp-server` (owner-scoped, bounded, INR-normalized metrics, `findById` owner lookup, default 12% expected return; sibling camelCase tools `getFinancialSummary` / `getPortfolioHoldings` / `getNetworthHistory`), documented in `docs/mcp-client-setup.md`. Issue #37 parity: returns profile `autoAssignGoals`, `unallocatedInvestmentsInr`, and per-goal `manualAllocatedInr`, `autoAllocatedInr`, `effectiveCurrentInr`, `fundingMode`, `allocations[]` resolved items. | ✅ |
| GOAL-10 | **Docs & contract sync:** `requirements.md` GOAL tables, `ERD.md` `GoalEntry` subsection + relationship note, `architecture.md` goals endpoints/formulas, `TODO.md`, and OpenAPI `networth-api.yaml`. | ✅ |
| GOAL-11 | **Manual allocation links (Issue #37).** `GoalEntry.allocations: GoalAllocation[]` pins `investments[]`/`assets[]` by `(assetType, assetId)` with `0 < allocationPct ≤ 100`. Validated on goal create/update: `assetType ∈ {INVESTMENT, ASSET}`, `assetId` belongs to the owner's profile (else 400), finite positive `allocationPct`, no duplicate `(assetType, assetId)` within a goal, and the cross-goal manual total per source asset never exceeds 100% (1e-6 epsilon). | ✅ |
| GOAL-12 | **Auto-assign toggle & settings.** Profile-level `autoAssignGoals` (default `true`, legacy documents read as true) persisted on `FinancialProfileDocument`; `PUT /api/profile/goals/settings` `{autoAssignGoals}` toggles the maturity waterfall, returns the updated profile, JSON `null` body/flag → 400. Manual links are never replaced by the toggle. | ✅ |
| GOAL-13 | **Two-pass waterfall** (`GoalAllocationEngine`): Pass 1 resolves manual links (locked first) as INR slices off each asset's current INR value (negative balances clamped to 0); Pass 2, when `autoAssignGoals`, sorts goals by nearest `targetDate` (nulls last, then `createdAt`, then `id`) and spills remaining unallocated `investments[]` (**never physical `assets[]`**) into each goal's remaining `needInr = max(0, targetAmountInr − manualAllocatedInr)` liquidity-first — Tier 1 LIQUID/CASH_EQUIVALENT/FIXED_DEPOSITS → Tier 2 DEBT/BONDS → Tier 3 MF/ETF/EQUITY/METALS/CRYPTO/other → Tier 4 RETIRALS, largest remaining pool first, `id` as final tie-break. Deterministic, in-memory, `O(goals × holdings)`, no extra DB calls. | ✅ |
| GOAL-14 | **Effective corpus & funding modes.** When `autoAssignGoals` is true, or a manual link resolves to a positive slice, `effectiveCurrentInr = manualAllocatedInr + autoAllocatedInr` and drives `fundedPct`, `requiredMonthlyContribution`, `status`, and `projectedCompletion`. Otherwise `MANUAL_FALLBACK` uses the tracked `currentValueInr` (a goal carrying only dangling/zero-value allocations — sold holdings, ₹0 assets — with auto-assign off falls back to its tracked value, never ₹0). `fundingMode` reports `MANUAL_LINKS` · `AUTO_ASSIGNED` · `MIXED` · `MANUAL_FALLBACK`. | ✅ |
| GOAL-15 | **Resolved allocation items & leftover pool.** `GoalSummaryItem` (API/dashboard/MCP) exposes `manualAllocatedInr`, `autoAllocatedInr`, `effectiveCurrentInr`, `fundingMode`, and `allocations: GoalAllocationItem[]` (`assetType`, `assetId`, `name`, `allocationMode` MANUAL/AUTO, `allocationPct`, `allocatedAmountInr`, `assetCurrentValueInr`) in Pass-1-then-Pass-2 order; `GoalsSummary` adds `autoAssignGoals` and `unallocatedInvestmentsInr` (investment INR left after manual links and the waterfall). | ✅ |
| GOAL-16 | **Sync & deletion safety (Issue #37).** Zerodha re-sync preserves stable `InvestmentEntry.id`s via natural-key matching (IMP-2) and prunes dangling `(INVESTMENT, soldId)` goal allocations atomically with the investments write when nothing was sold; deleting an `InvestmentEntry` or `AssetEntry` removes orphaned `GoalAllocation` entries. | ✅ |

Issue #34/#37 follow-ups **explicitly deferred** (documented, not implemented): goal
photo/vision cards; recurring-contribution transactions & reminders; retirement-goal ↔ FIRE
coupling (`retirement_summary`); MCP **write** tools (`save_goal` / `update_goal`) gated on the
MCP OAuth 2.1 / write-consent decision (the MCP server stays strictly read-only). (Linked asset
attribution + Auto-assign — formerly deferred — is implemented as Issue #37, GOAL-11..16.)

## 3. Non-Functional Requirements

| ID | Requirement | Status |
|---|---|---|
| NFR-1 | **Security**: JWT-protected `/api/**` (JSON 401, not redirects), stateless sessions, CORS restricted to configured origins, Swagger toggleable via env for prod. | ✅ |
| NFR-2 | **Contract-first API**: `backend/api/networth-api.yaml` is the source of truth; build-time OpenAPI model generation; springdoc Swagger UI. | ✅ |
| NFR-3 | **Self-hosted / $0 infra**: Vercel Hobby (UI) + Coolify on Oracle Free ARM64 (backend, sidecar, MCP) + MongoDB Atlas M0 + DuckDNS TLS. | ✅ (deployed; E2E verified 2026-12) |
| NFR-4 | **Stack currency**: backend Java 25 / Spring Boot 4.1.x; mcp-server Spring Boot 3.5.8 (Spring AI 1.1.2 requirement); React 19 / Vite 6 / Tailwind v4 / MongoDB 7.x — no deprecated APIs. | ✅ |
| NFR-5 | **Testing**: high-signal unit/integration tests for security, ownership, sync mapping, MCP keys, news matching; E2E verification before completion claims. | ✅ (backend suites) |
| NFR-6 | **Documentation**: living docs under `docs/` (`requirements.md`, `architecture.md`, `ERD.md`, `TODO.md`; plans in `docs/plans/`) kept in sync with code, with Mermaid diagrams. | ✅ |
| NFR-7 | **Secrets hygiene**: no secrets in git; env-driven configuration (`.env` / Coolify env). | ✅ |
| NFR-8 | **Responsive UI**: desktop/tablet/mobile layouts, keyboard-accessible modals, light/dark themes. | ✅ |
