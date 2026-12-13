# NetWorth — TODO / Living Work Log

This file tracks pending and in-flight work. Update statuses immediately upon completing a
milestone. Companion living docs: [requirements.md](requirements.md),
[architecture.md](architecture.md), [ERD.md](ERD.md).

Legend: ⬜ not started · 🚧 in progress · ✅ done · ⏸ deferred/blocked.

## Active Milestones

### 1. Production deployment cutover (Vercel + Coolify + Atlas) — ✅ deployed & E2E verified

Design in [`docs/plans/production-deployment-plan.md`](plans/production-deployment-plan.md).
Production is **live and end-to-end verified** (2026-12): sign-in, CORS, CAS upload, and
core flows confirmed against the deployed stack.

- [x] `deploy/coolify/docker-compose.yml` (backend + sidecar + mcp-server, prod profile, read-only MCP Atlas user)
- [x] `frontend/vercel.json` SPA rewrite; `VITE_API_BASE_URL` cross-origin support in `api.js`
- [x] Backend security live: Google OAuth2 + JWT + email allowlist, CORS allowlist, JSON 401s, Swagger gate
- [x] Ownership check on `GET /api/investments/{id}/transactions`
- [x] Configure `networth-api.duckdns.org` + `networth-mcp.duckdns.org` and TLS
- [x] Atlas Network Access locked to Oracle + home egress IPs (no `0.0.0.0/0`)
- [x] **E2E production verification**: sign-in with allowlisted Google account → profile data visible, zero CORS errors
- [x] **E2E production verification**: CAS PDF upload through Coolify to Atlas succeeds (incl. Traefik body limit)
- [ ] Revoke the Coolify API token shared during planning once setup is complete (if not already rotated)

### 2. MCP server & AI assistance — ⚙️ core implemented, client proof pending

Implemented: stateless Spring AI MCP server (`/mcp`), read-only tools
(`getFinancialSummary`, `getPortfolioHoldings`, `getNetworthHistory`), home-issued
hashed API keys with expiry/revocation (`/api/mcp-keys`), Settings UI. See
[`docs/plans/ai-portfolio-mcp-plan.md`](plans/ai-portfolio-mcp-plan.md).

- [x] MCP server reads `MCP_MONGO_URI` (read-only Atlas role) in Coolify compose
- [x] Hermes local-dev connection path documented (`docs/mcp-client-setup.md`)
- [ ] **Prove a real Hermes connection against the deployed Oracle endpoint** (tool discovery, key auth, no-write DB role)
- [ ] Interactive client proof (ChatGPT/Gemini) — blocked on client auth support / OAuth decision
- [ ] Remaining planned tools: `get_budget_and_liabilities`, `evaluate_financial_scenario`, `get_investment_transactions` (implement only if a validated question requires them)
- [x] `/api/mcp-keys` JWT-protected and owner-scoped in prod (verified Google identity required)
- [ ] Hermes shadow-mode monitoring (schedule, source allow-list, budgets, dedup, alert channel)
- [ ] Atlas Free capacity/limits rehearsal + backup-restore test before cutover

### 3. Zerodha sync — ✅ implemented & E2E verified

Design in [`docs/plans/zerodha-import-plan.md`](plans/zerodha-import-plan.md); per-user
credentials in [`docs/plans/zerodha-per-user-credentials-plan.md`](plans/zerodha-per-user-credentials-plan.md).

- [x] Login URL + sync endpoints; Kite Connect session; holdings/MF/cash mapping with symbol-based categorization
- [x] Clean-replace `source=ZERODHA` entries (manual + CAS untouched)
- [x] OpenAPI contract, frontend integration on Investments page, unit tests
- [x] E2E verification against a real Kite login (sync completes and imported entries appear on the Investments page)
- [x] Per-user credentials: `GET/PUT/DELETE /api/zerodha/credentials`, AES-256-GCM at rest in `zerodha_credentials` (masked key only returned), OpenAPI schemas/endpoints
- [x] Removed server-level `KITE_API_KEY`/`KITE_API_SECRET` env fallback; login-url/sync return 503 until the user saves credentials; decryption failures return 422; Kite 401/403 return 401 with a Settings hint
- [x] Demo guards: credential save/delete 403; demo credentials status fixed to `{configured:false}`; demo reset wipes stored credentials
- [x] Backend tests: `CredentialCryptoServiceTest`, per-user `ZerodhaServiceTest`, controller + security integration coverage (`mvn clean compile checkstyle:check test` green)
- [x] Frontend UI & setup guide: `ZerodhaCredentialsModal` (free Personal tier guide, copyable `/api/zerodha/callback`, show/hide secret), `ZerodhaIntegrationSection` in Settings, guided sync/recovery on Investments (`npm run lint && npx prettier --check . && npm run build` green)
- [x] Docker + browser E2E & visual verification (light/dark, 1440px & 390px mobile, MongoDB encrypted `v1:` ciphertext verified, demo guards verified)

### 4. TailAdmin theme — ✅ implemented

Design in [`docs/plans/tailadmin-theme-plan.md`](plans/tailadmin-theme-plan.md).

- [x] Theme tokens + adapted layout/dashboard styles; `nw-theme`/`data-theme` preserved
- [x] Light/dark across pages; attribution + MIT notice retained
- [ ] Final responsive/accessibility pass at 375/768/1440 px incl. keyboard, contrast, reduced motion (partially validated)

### 5. News analyzer — ✅ implemented, tuning ongoing

- [x] Feed ingestion (RSS/HTML/NSE), relevance matcher, optional AI analysis, retention/pin/refresh API + UI
- [x] Scheduled daily run (08:00 IST) + per-run caps + 7-day `expiresAt` cleanup
- [ ] Tune relevance thresholds/caps against real feed noise
- [ ] E2E verification with a live AI key (currently graceful-degrades without `NEWS_AI_API_KEY`)

### 6. UX design migration (Stitch → design.md) — 🚧 design locked, Stitch light-parity blocked

Design review of the Stitch UX against [`design.md`](design.md) (2026-12-06). Requirements
inconsistencies R1–R18 and visual inconsistencies V1–V12 are resolved in the spec; both
design systems (dark `Sikka Obsidian Wealth`, light `Sikka Daylight Wealth`) carry the
final tokens, shape language, metric-honesty rules, and canonical sample data.

- [x] `docs/design.md`: end-to-end spec (themes, tokens, IA, components, screen specs, metric/data contracts, DoD)
- [x] Both Stitch design systems updated to full dark/light parity
- [x] All 10 dark screens edited in Stitch: remove unsupported metrics (XIRR, qty/avg, sparklines, 50/30/20, risk buckets, auto-debit days), edge-to-edge nav, canonical data, as-of dates, FIRE labels — verified via `list_screens`/screenshots
- [x] Duplicate mobile Budget dark screen hidden on the Stitch canvas
- [x] Light pairs exist for: Dashboard desktop, Dashboard mobile, Budget mobile
- [ ] **Blocked** — light pairs for Investments (d/m), Budget desktop, News (d/m), Assets & Liabilities (d/m): Stitch `generate_screen_from_text`/`generate_variants` timing out (4 attempts, 0 screens landed, 2026-12-06). Design.md §17 holds the exact briefs to re-run when the creation endpoint recovers.
- [ ] **Blocked** — missing screens Liabilities, Profile, Settings/MCP keys, Login + callback, News detail, tablet layouts (both modes); specs in design.md §11/§17
- [x] Code follow-up: update OpenAPI `DashboardSummary` with §10 breakdown fields (logged 2026-12-06)
- [x] Local dev env: containerized MongoDB in root `docker-compose.yml` (dev), prod/Coolify/Atlas untouched
- [x] Code follow-up: replace TailAdmin tokens in `App.css` with semantic tokens (§3) preserving `nw-theme`/`data-theme`; add §9 components (Modal, Toast, EmptyState, Skeleton, SegmentedControl, CurrencySelect); rebuild all screens per design.md §11 (2026-12-07)
- [x] Dev seed: DataSeeder populates the §16 canonical dataset (incl. 36-month snapshots) and fills an auto-created empty profile (2026-12-07)
- [x] `DUMMY_AUTH_ENABLED=false` (dev only) lets the unauthenticated login flow be exercised locally (2026-12-07)
- [x] Review + fix waves: three independent reviews (`docs/plans/ui-review-w3-*.md`) → f1-shared/f2a/f2b fixes (2026-12-07)
- [x] Final E2E: all routes render both themes at 375/768/1440 in Orca's embedded browser; 44px touch targets measured on dashboard/investments/budget/news; route scroll-to-top, CurrencySelect chevron, `#settings-theme` and immediate donut render verified (2026-12-07)
- [x] Login flow: `DUMMY_AUTH_ENABLED=false` renders `/login`, redirects protected routes, and the API now returns 401 (SecurityConfig dev bypass is gated on the same flag) (2026-12-07)
- [x] Residual review fixes: f3 polish items from `docs/plans/ui-review-w3-*.md` (2026-12-07)
- [x] New-user usability pass (`docs/plans/user-test-ut-pass-1.md`): F1–F12 plus polish/copy items fixed and re-verified live at 1440/768/375 in both themes (2026-12-07)
- N/A Mobile emulator `Pixel_9a_jayraj`: this milestone is the web UI; no Flutter client changes were made.

### 7. Public Demo Account — ✅ implemented & verified

Anonymous visitors can explore the app from the canonical §16 sample persona without Google
sign-in. Backend, frontend, Coolify env wiring, living docs, and live E2E verification are
complete.

- [x] OpenAPI: `demo` on `UserProfile`, `AuthConfigResponse`, public `GET /api/auth/config` + `POST /api/auth/demo`
- [x] Demo JWT (`demo` claim) + `isDemoUser` request attribute; standard CRUD/read endpoints enabled for demo
- [x] `DemoDataSeeder` resets the `demo-account` dataset on every startup (id preserved); `ensureSeeded()`/`resetDemoData()` `synchronized`
- [x] Demo-mode 403 guards: news refresh, MCP key create/revoke, Zerodha login/sync, CAS import/NAV refresh (`DemoModeException` → 403)
- [x] `SampleDatasetFactory` shared by dev seed and demo seed, including 4 aligned sample news articles
- [x] Schedulers (`NewsScheduler`, `SnapshotService`) skip the demo user
- [x] Tests: `SecurityIntegrationTest` demo flow/403/reset coverage + `DemoDisabledIntegrationTest`; backend `mvn clean compile checkstyle:check test` → 68 tests passing, 0 violations
- [x] Frontend: "Try Demo Account" button on `/login`, `.demo-banner` with "Sign in with Google", disabled restricted actions + inline notices, and store resets on session switch
- [x] Deploy: `DEMO_AUTH_ENABLED` env wired in `deploy/coolify/docker-compose.yml` and `docker-compose.yml`
- [x] E2E verification: verified `/login`, demo sign-in, interactive holding CRUD, news pinning, 403 guards, backend restart reset back to ₹1,48,60,000, and demo sign-out

### 8. FIRE savings pace & formula alignment — ✅ implemented & E2E verified

Prominent Dashboard comparison of Current vs. Required Monthly Net Savings for FIRE,
plus Indian-context formula audit fixes. Design in
[`docs/plans/fire-savings-pace-plan.md`](plans/fire-savings-pace-plan.md).
Backend, OpenAPI contract, frontend utility/UI, living docs, and Docker + browser E2E
verification are complete on `feature/fire-savings-pace`.

- [x] OpenAPI (`backend/api/networth-api.yaml`) & `DashboardSummary`: add `fireRequiredMonthlySavings` and `fireMonthlySavingsSurplus`; align `runwayMonths` type (`double`) and `expensePA`/`savingsPA`/`monthlyExpenses`/`emergencyFundTarget`/`yearsToFire` descriptions
- [x] `CalculationService`: add Coast-aware TVM `computeRequiredMonthlySavingsForFire` and align `computeYearsToFire` (compound existing `netWorth` at `realMonthly` using `currentMonthlyNetSavings = savingsPA / 12`)
- [x] `CalculationService`: include `totalMonthlyEmi` in `expensePA` (`savingsPA`/`savingsRate`) and `monthlyExpenses` (`emergencyFundTarget`/`runwayMonths`), while keeping finite EMIs out of perpetual `25×` `fireAmount`
- [x] `CalculationService`: unify `emergencyFundTarget` and `runwayMonths` to filter `"NEED".equals(category) && (includeInRunway == null || includeInRunway)` + `totalMonthlyEmi`
- [x] `SampleDatasetFactory`: keep latest canonical snapshot `savingsRate` (35.6) and `runwayMonths` (`liquid / 149800`) in sync with `CalculationService`
- [x] Backend unit tests: `CalculationServiceTest` covering Coast FIRE, shortfall/surplus, `yearsToFire` symmetry, zero/negative real return, EMI exclusion from `25×` FIRE, and `NEED` + `includeInRunway` filtering (`mvn clean compile checkstyle:check test`)
- [x] Frontend: fix `annualMultiplier` in `frontend/src/utils/formatCurrency.js` and reuse in `BudgetPage.jsx` (incl. `Liability EMIs` segment in `Gross-income allocation`)
- [x] Frontend UI: add `FireSavingsPaceCard` as **slot 1** of the `.dashboard-kpis` grid (Current vs Needed monthly savings + status badge + compact comparison bars), replacing the standalone full-width panel and the `Monthly net savings` KPI pace-badge card in `DashboardPage.jsx` (user-testing edit 2026-12-14; dark/light parity, responsive 375/768/1440px, `npm run lint && npx prettier --check . && npm run build`)
- [x] Sync living docs (`requirements.md`, `architecture.md`, `design.md` §§10/11.3/11.6/16, `TODO.md`, `README.md`)
- [x] **E2E verification in Docker + browser**: API contract check on `GET /api/dashboard/summary` (Coast FIRE ₹0 required, EMI-inclusive `savingsPA`/`monthlyExpenses`/`emergencyFundTarget`/`runwayMonths`, `25×` `fireAmount`), FIRE savings pace card + KPI badge at 375/768/1440 px in dark/light, ahead/shortfall/negative-savings & missing-DOB states, and Budget `Gross-income allocation` reconciliation (verified on `feature/fire-savings-pace`)

### 9. CAS import guide & free automation — ✅ implemented & E2E verified

Design in [`docs/plans/cas-import-guide-and-automation-plan.md`](plans/cas-import-guide-and-automation-plan.md).
Backend (2026-12-13): 10-minute per-user CAS import cooldown shared by manual + automated
imports; rolling failed-attempt lockout (429 + `Retry-After`); PAN-lowercase auto-retry,
blank-password rejection, and sidecar 5xx/outage → 503 without burning burst guard; revocable
`nwc_...` auto-import tokens (hashed at rest) via `/api/cas/auto-keys` with least-privilege
`CasImportTokenFilter`; `POST /api/cas/import/auto` and `GET /api/cas/import/status`;
`DemoDataSeeder` resets `cas_auto_keys` and `cas_import_rate_limits`. Gate green:
`mvn clean compile checkstyle:check test` → 138 tests, 0 violations.
Frontend (2026-12-13): PDF pre-flight validation (`casPdfPreflight.js`), `ImportStrip` modal
opening fix, upgraded `CasDropZone` (`CasGenerationGuide.jsx` + `CasAutoSyncPanel.jsx`) with
step-by-step CAMS/KFintech free guide + show/hide password + wall-clock 10-min cooldown
countdown + optional Gmail Auto-Sync tab (`nwc_` tokens + `casAutoSyncScript.js`). Gates
green: `npm run lint && npm run format:check && npm run build`.

- [x] `CasRateLimitService` + `cas_import_rate_limits` (success cooldown; failed-attempt window lockout; `retryAfterSeconds` ≥ 1; `nextAllowedAt`)
- [x] `POST /api/cas/import` gated by the rate limiter; 429 body `{error, retryAfterSeconds, nextAllowedAt}` + `Retry-After` header; failure records attempts; sidecar outages return 503
- [x] `CasImportService`: lowercase-PAN auto-retry (`abcde1234f` → uppercase), blank-password 400, sidecar `detail` error surfaced
- [x] `CasAutoKeyService` + `cas_auto_keys`: create/list/revoke/delete; `nwc_<keyId>.<secret>`; SHA-256 secret hash only, constant-time verify, `lastUsedAt`
- [x] `CasImportTokenFilter`: valid `nwc_` token → `ROLE_CAS_IMPORT` on `POST /api/cas/import/auto`; 403 on every other route (least privilege); invalid/revoked → 401 (even in dev)
- [x] Demo-account 403 guards for import + auto-key management + demo reset cleanup
- [x] Tests: `CasImportServiceTest`, `CasRateLimitServiceTest`, `CasAutoKeyServiceTest`, `CasImportControllerTest`, `CasImportControllerOwnershipTest`, `SecurityIntegrationTest` (429/Retry-After, token auth/403/401, demo guards, missing multipart 400)
- [x] Frontend guide & UX: `CasDropZone` + `CasGenerationGuide` + `CasAutoSyncPanel` + `ImportStrip` + `casPdfPreflight.js` + `casAutoSyncScript.js`
- [x] Antigravity code review, automated gates (138 tests, 0 violations, lint/format/build), and live Docker API + Light/Dark Desktop/Mobile browser verification (`PASS`)

## Cross-cutting / quality debt

- [x] **Contract-drift check**: `runwayMonths` type (`double`/`number`) and the
  `expensePA`/`savingsPA`/`monthlyExpenses`/`emergencyFundTarget`/`yearsToFire` field
  descriptions aligned in `DashboardSummary` + `networth-api.yaml` during the FIRE savings pace
  milestone. Broader wiring of the build-time generated POJOs into the hand-written
  `model/document` classes remains open (see [architecture.md](architecture.md) §3).
- [ ] **Indian FIRE multiplier (`25×` vs `30×`/`33×`)**: evaluate making the FIRE corpus
  multiplier configurable in User Settings (default `25×`, optional `30×`/`33×` for Indian early
  retirement horizons) and clarifying `Sidebar.jsx` `"Coast"` tier wording (`75%–99%`) vs. true
  TVM Coast FIRE.
- [x] **`design.md` §16 canonical dataset drift**: reconciled against the aligned
  `CalculationService` + `SampleDatasetFactory` (investments `₹1,12,00,000`, savings rate
  `35.6%`, monthly net savings `₹1,10,500`, runway `57.0 mo`, emergency target `₹8,98,800`,
  Coast FIRE `₹0/mo` required, `yearsToFire ≈ 6.0`) — see §16.
- [ ] Confirm intended behavior: Zerodha `MON100`/`NASDAQ`/`S&P500` holdings set
  `investmentType = ETF` but never get the `INTERNATIONAL` category tag (see
  `ZerodhaService`); decide whether to add the tag.
- [ ] Expected-open questions requiring owner input: audit actual cross-currency totals in
  liabilities; decide whether to represent them as "unavailable" rather than mixed.
- [ ] Keep `trail build` current after code changes (index refresh), and keep the `docs/`
  living docs ([`requirements.md`](requirements.md), [`design.md`](design.md),
  [`architecture.md`](architecture.md), [`ERD.md`](ERD.md)) in sync with each migration.

## Recently completed (for history)

- ✅ FIRE savings pace & formula alignment: Coast-aware TVM (`yearsToFire`, `fireRequiredMonthlySavings`, `fireMonthlySavingsSurplus`), EMI-inclusive cash-flow savings & essential runway (`25×` FIRE excludes finite EMIs), unified `NEED + includeInRunway` filtering, `FireSavingsPaceCard` + KPI badge, Budget EMI allocation, OpenAPI/docs sync, and Docker + browser E2E verification (2026-12)

- ✅ Per-user Zerodha Kite Connect credentials: encrypted-at-rest `zerodha_credentials`, `GET/PUT/DELETE /api/zerodha/credentials`, server-level env fallback removed (503 until configured), demo guards + reset (2026-12)
- ✅ Public Demo Account: `/api/auth/config`, `/api/auth/demo`, startup dataset reset, demo-mode 403 guards, `/login` demo button + `.demo-banner`, and E2E verification (2026-12)
- ✅ Production deployment live & E2E verified: Vercel UI + Coolify (Oracle ARM64) backend/sidecar/mcp-server + Atlas; OAuth sign-in, CORS, CAS upload confirmed (2026-12)
- ✅ Zerodha sync E2E verified against a real Kite login
- ✅ Real Google OAuth2 login replacing the dummy-user-only design; dev profile retains the seeded dummy user
- ✅ JWT (24 h) + one-time code exchange; email allowlist; dummy-user migration hook (`MIGRATE_DUMMY_USER_EMAIL`)
- ✅ CAS import pipeline + transaction dedup + 6 h NAV refresh scheduler
- ✅ Ownership checks on financial data queries; JSON 401 for unauthenticated API calls
- ✅ `deploy/oracle/` Nginx/Docker sanitized templates; `deploy/coolify/` production compose
- ✅ CI: GitHub Actions `checkstyle.yml` enforcing `mvn ... checkstyle:check` on backend and mcp-server