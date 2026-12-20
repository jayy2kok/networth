# NetWorth — TODO / Living Work Log

This file tracks **open** work only. Completed work is summarised under
[Recently completed](#recently-completed) and detailed in git history. Update statuses
immediately upon completing an item.

Companion living docs: [requirements.md](requirements.md), [architecture.md](architecture.md),
[design.md](design.md), [ERD.md](ERD.md).

Legend: ⬜ not started · 🚧 in progress · ✅ done · ⏸ deferred/blocked.

---

## 1. MCP server & AI assistance — 🚧 core implemented, client proof pending

Implemented: stateless Spring AI MCP server (`/mcp`), read-only tools
(`getFinancialSummary`, `getPortfolioHoldings`, `getNetworthHistory`), home-issued hashed API
keys with expiry/revocation (`/api/mcp-keys`), Settings UI. Design in
[`plans/ai-portfolio-mcp-plan.md`](plans/ai-portfolio-mcp-plan.md).

- [ ] **Prove a real Hermes connection against the deployed Oracle endpoint** (tool discovery,
  key auth, no-write DB role)
- [ ] Interactive client proof (ChatGPT/Gemini) — blocked on client auth support / OAuth decision
- [ ] Remaining planned tools: `get_budget_and_liabilities`, `evaluate_financial_scenario`,
  `get_investment_transactions` (implement only if a validated question requires them)
- [ ] Hermes shadow-mode monitoring (schedule, source allow-list, budgets, dedup, alert channel)

## 2. News analyzer — ✅ implemented, tuning ongoing

- [ ] Tune relevance thresholds/caps against real feed noise
- [ ] E2E verification with a live AI key (currently gracefully degrades without
  `NEWS_AI_API_KEY`)

## 3. Stitch light-parity & missing screens — ⏸ blocked on Stitch

The UX is locked in [design.md](design.md); the remaining work is design-tool rendering only.
Both design systems carry the final tokens. Blocked since 2026-12-06: Stitch
`generate_screen_from_text`/`generate_variants` timed out (4 attempts, 0 screens landed).
[design.md §17](design.md#17-stitch-update-plan-already-applied--to-apply) holds the exact briefs
to re-run when the creation endpoint recovers.

- [ ] Light pairs for Investments (desktop/mobile), Budget desktop, News (desktop/mobile),
  Assets & Liabilities (desktop/mobile)
- [ ] Missing screens (both modes): Liabilities, Profile, Settings/MCP keys, Login + auth
  callback, News article detail, tablet layouts
- [ ] Regenerate any screen still using the old risk/XIRR/pill vocabulary

## 4. Owner / ops actions

- [ ] Revoke the Coolify API token shared during planning once setup is complete (if not already
  rotated)
- [ ] Atlas M0 capacity/limits rehearsal + a backup-restore drill (manual `mongodump`/restore) to
  confirm recovery headroom

## 5. Analytics (self-hosted Umami) — ✅ deployed & verified in prod

Code landed via PR #31 (squash-merged, CI green): `AnalyticsEventService` (fire-and-forget
`/api/send`, pseudonymous session) + `AnalyticsProperties`; `login`/CAS/Zerodha events wired in
`OAuth2SuccessHandler`/`CasImportController`/`ZerodhaService`; frontend tracker
(`src/utils/analytics.js`) gated by env + demo; Umami services + env in the Coolify compose;
docs runbook in [`analytics.md`](analytics.md). Build gates green: `mvn clean compile
checkstyle:check test` (159 tests, 0 violations) and `npm run lint && npx prettier --check . &&
npm run build`.

**Deployed 2026-12-16**: Umami live at `https://networth-analytics.duckdns.org` (Coolify route
→ `umami` :3000, TLS via Traefik), website "NetWorth" created, admin password rotated (stored
at `C:\tmp\umami\umami-admin-pw.txt` — move to a password manager). Coolify env
(`ANALYTICS_UMAMI_URL=http://umami:3000`, `ANALYTICS_UMAMI_WEBSITE_ID`) and Vercel env
(`VITE_UMAMI_URL`, `VITE_UMAMI_WEBSITE_ID`) set; both redeploys verified.

- [x] Deploy Umami on the stack; DuckDNS host `networth-analytics` created under the
  `jayraj.miniyar@gmail.com` account (primary account hit the 5-domain free cap).
- [x] Set `VITE_UMAMI_URL` / `VITE_UMAMI_WEBSITE_ID` in Vercel and redeploy.
- [x] **Live prod spike (E2E)**: real Google login fires `login` (verified in Umami Events + DB);
  demo login (fresh session, and real→sign-out→demo in one SPA tab) sends **no** events — fixed
  in PR #32 (`before-send` veto, merged as 6d19d0b) after E2E caught demo pageview leakage.
- [ ] CAS import → `cas_import_completed` and Zerodha sync → `zerodha_sync_completed` on prod
  (needs a real import/sync run by the owner; handlers verified by unit/integration tests).
- [ ] Repeat login on a **2nd day** → Returning visitors metric (can't verify same-day; check
  tomorrow).
- [ ] Decision checkpoint: confirm Umami answers the retention/repeat questions, or start
  Option B (in-app `user_events` + owner-gated `/api/admin/analytics` — design-only until then).

## 6. Public calculators (Issue #35) — ✅ implemented & E2E verified

Phase 1 (P0): code-driven registry (`CalculatorDefinition` + `compute`), seed calculators
`fire` / `emi` / `sip-growth` (FIRE formulas extracted into `FinancialMath` from
`CalculationService`, no duplication), contract-first public API in `networth-api.yaml`
(`GET/POST /api/v1/calculators[/{id}]` + unversioned `/api/calculators` aliases, unauthenticated),
RFC 9457 `application/problem+json` errors, per-IP rate limit (429 + `Retry-After`), public
`/calculators` + `/calculators/:slug` React pages on `PublicShell` (no auth dependency),
sidebar/mobile nav entry. Docs: `requirements.md` §2.10 (PUB-1..13),
`architecture.md` §4.4. No new persistence (ERD unchanged).

**E2E verified 2026-12-17** (completion gate per AGENTS.md): Docker Compose backend on 6060 +
dev server on 5051. Catalogue/definition/execute consistent across all three HTTP endpoints
(EMI ₹10L@8.5%/20y → ₹8,678.23/mo; FIRE → 30L target, 22.45y; SIP → ₹23.2L future); in-browser
execution matches curl exactly (₹8,678 / 240 / ₹30 Cr / 3.33% / 22.45 yrs); error paths 404
unknown slug, 422 invalid inputs with per-field errors, 400 malformed JSON, 429 rate limit with
`Retry-After` (window resets); unversioned aliases return the v1 shape; guest visitor is never
redirected to `/login`; unknown slug → friendly not-found; light/dark toggle and mobile layout
(no horizontal overflow, single-column at 390px) verified in Orca browser. Two real bugs found
and fixed during E2E: the catalogue endpoint now returns the contract's `{"calculators":[...]}`
envelope (was a bare array the frontend expected per contract), and the Vite dev-server origin
(`http://localhost:5051`) was added to the dev-stack CORS allowlist so browser POSTs are not
rejected as 403. Backend `mvn clean compile checkstyle:check test` green (212 tests, 0
violations); frontend `npm run lint && npx prettier --check . && npm run build` green.

**Code-review hardening 2026-12-17** (`antigravity` review worker, findings verified then fixed):
F1 rate limiter — client IP now the trusted right-most `X-Forwarded-For` token (nginx appends the
real client last) instead of the spoofable left-most, and the in-memory map is bounded
(`max-tracked-ips`) with periodic eviction of expired windows; F2 NaN/±Infinity inputs rejected by
validation ("must be a finite number") and `money()` guards non-finite values; F3 fractional years/
tenure round to whole months (`emi` no longer truncates via `(int)`); F4 protocol errors — missing/
empty `inputs` body → 400, unsupported verb → 405, wrong Content-Type → 415, all `problem+json`; F5
frontend omits blank optional fields from the payload instead of sending `""`, and number inputs
are uncontrolled (`value ?? ''`, `step: any`); F6 dark-mode brand-mark contrast uses
`--color-on-positive`; F7 `calculator-base-url` falls back to `FRONTEND_URL`; F8 stale form errors
reset on slug navigation. `trail check` and gates re-run after fixes: backend now 228 tests, 0
violations; frontend lint/prettier green.

---

## Cross-cutting / quality debt

- [ ] **OpenAPI-generated POJO wiring**: the contract regenerates models at build time, but the
  hand-written `model/document` classes are not type-wired to them; decide whether to align them
  (see [architecture.md](architecture.md) §3). Contract field descriptions themselves are already
  aligned (done during the FIRE savings pace milestone).
- [ ] **Indian FIRE multiplier (`25×` vs `30×`/`33×`)**: evaluate making the FIRE corpus
  multiplier configurable in User Settings (default `25×`, optional `30×`/`33×` for Indian early
  retirement horizons) and clarifying `Sidebar.jsx` `"Coast"` tier wording (`75%–99%`) vs. true
  TVM Coast FIRE.
- [ ] Confirm intended behavior: Zerodha `MON100`/`NASDAQ`/`S&P500` holdings set
  `investmentType = ETF` but never get the `INTERNATIONAL` category tag (see `ZerodhaService`);
  decide whether to add the tag.
- [ ] Expected-open questions requiring owner input: audit actual cross-currency totals in
  liabilities; decide whether to represent them as "unavailable" rather than mixed.
- [ ] Keep `trail build` current after code changes (index refresh), and keep the `docs/` living
  docs ([`requirements.md`](requirements.md), [`design.md`](design.md),
  [`architecture.md`](architecture.md), [`ERD.md`](ERD.md)) in sync with each migration.

## Recently completed

- ✅ Goals module implemented & review-hardened (2026-12-20, Issues #34/#37): goal CRUD
  (`POST/PUT/DELETE /api/profile/goals` over an embedded `GoalEntry[]`), contract-first
  `networth-api.yaml` schemas + paths, INR-normalized derived metrics (`fundedPct`,
  `requiredMonthlyContribution`, `status`, `projectedCompletion`, `monthsRemaining`), `/goals`
  page + Dashboard Goals card, read-only MCP `getFinancialGoals`. Antigravity code-review +
  visual-test findings fixed: foreign-currency INR parity for contribution/status/projection,
  corrupt `targetAmount ≤ 0` guards (`BEHIND` / null / 0%), strict `^[A-Z]{3}$` currency
  validation, null-`goals` legacy-document handling (add inits, update/delete → 404), error
  hygiene (400 `Malformed request body`, null-safe `invalidGoal`), MCP `findById` owner lookup +
  warn logging, dashboard `is-funded` progress fills, `< 1 month left` countdown + direct
  projected-month text, modal `currentValue` seeding + `min` target date, awaited
  `invalidateFinancialData()` after goal mutations. **Issue #37 (linked asset attribution &
  Auto-assign)**: manual `allocations[]` links + profile `autoAssignGoals` toggle
  (`PUT /api/profile/goals/settings`), deterministic two-pass maturity waterfall
  (`GoalAllocationEngine`), `effectiveCurrentInr`/`fundingMode` (`MANUAL_LINKS` ·
  `AUTO_ASSIGNED` · `MIXED` · `MANUAL_FALLBACK`) driving derived metrics, resolved
  `allocationPct`/`allocatedAmountInr` items + `unallocatedInvestmentsInr`, allocation-aware
  `/goals` cards + modal allocations editor, MCP parity, Zerodha stable-id reuse + orphaned
  allocation pruning, and delete-pruning of investment/asset links. Living docs synced
  (`requirements.md` GOAL-1..16, `ERD.md` GoalEntry + `autoAssignGoals`,
  `architecture.md` §4.5.1, `mcp-client-setup.md`, `TODO.md`). Gates (2026-12-20): backend
  `mvn clean compile checkstyle:check test` green; mcp-server
  `mvn clean compile checkstyle:check test` green; frontend `npm run lint` + `prettier --check`
  + `npm run build` green. BSON round-trip fix (GoalEntry `_id`/`id` fallback + BSON `ISODate`
  `targetDate`) regression-covered in `PortfolioReadServiceGoalsTest`. Follow-ups
  deferred (see `requirements.md` §2.11): goal vision cards, recurring-contribution reminders,
  retirement-goal ↔ FIRE coupling (`retirement_summary`), MCP **write** tools
  (`save_goal`/`update_goal`) gated on the MCP OAuth 2.1 / write-consent decision.
- ✅ Public calculators backend+frontend implemented, E2E verified and review-hardened
  (2026-12-17, Issue #35, Phase 1): registry, `fire`/`emi`/`sip-growth` calculators, versioned
  public API + RFC 9457 errors + per-IP rate limit, public React pages; `antigravity` review
  findings F1–F8 fixed (see §6) — 405/415/400 protocol handling, finite-number validation,
  right-most XFF + bounded rate-limit map, fractional-month rounding. Backend `mvn clean compile
  checkstyle:check test` green (228 tests, 0 violations); frontend `npm run lint && npx prettier
  --check .` green.
- ✅ Self-hosted Umami analytics in prod (2026-12-16, PRs #31 & #32): Umami +
  `umami-db` on the Coolify stack at `https://networth-analytics.duckdns.org`; backend events
  (`login`, `cas_import_*`, `zerodha_sync_*`) via fire-and-forget `AnalyticsEventService`;
  frontend tracker gated by env + per-send `before-send` demo veto; Coolify + Vercel env wired;
  E2E verified on prod (login events land, demo sessions send nothing).
- ✅ Living-docs refresh (2026-12-14): removed 12 completed/implemented plans (including FIRE
  savings pace once PR #28 merged); `TODO.md` tracks open work only; `README.md` lists just the
  open MCP plan; `architecture.md` §4.5/§8/§9, `design.md` §16/§17/§18, `requirements.md` USER-3,
  and `mcp-client-setup.md` synced to the code and the live deployment; canonical dataset
  reconciled to `SampleDatasetFactory`.
- ✅ FIRE savings pace & formula alignment (2026-12-13, PR #28): Coast-aware TVM
  (`yearsToFire`, `fireRequiredMonthlySavings`, `fireMonthlySavingsSurplus`), EMI-inclusive
  cash-flow savings & essential runway (`25×` FIRE excludes finite EMIs), unified
  `NEED + includeInRunway` filtering, `FireSavingsPaceCard` + KPI badge, Budget EMI allocation,
  `CalculationServiceTest`, OpenAPI/docs sync, and Docker + browser E2E verification.
- ✅ CAS import guide & free automation (2026-12-13): per-user 10-minute cooldown + failed-attempt
  lockout (`cas_import_rate_limits`), lowercase-PAN auto-retry, blank-password rejection, sidecar
  outage → 503, revocable `nwc_` auto-import tokens (`cas_auto_keys`), `POST /api/cas/import/auto`
  + `GET /api/cas/import/status`, PDF pre-flight, Gmail Auto-Sync guide; backend 138 tests, 0
  violations; live Docker + browser verification.
- ✅ UX design migration (Stitch → design.md): both design systems at dark/light parity, all 10
  dark screens edited, `App.css` rebuilt on semantic tokens, §9 components added, all screens
  rebuilt per design.md §11, dev seed = §16 canonical dataset, `DUMMY_AUTH_ENABLED=false` login
  flow, three independent review waves + new-user usability pass fixed, final E2E across all
  routes at 375/768/1440 in both themes (2026-12-07).
- ✅ Public Demo Account: `/api/auth/config`, `/api/auth/demo`, startup dataset reset, demo-mode
  403 guards, `/login` demo button + `.demo-banner`, and E2E verification.
- ✅ Per-user Zerodha Kite Connect credentials: encrypted-at-rest `zerodha_credentials`,
  `GET/PUT/DELETE /api/zerodha/credentials`, server-level env fallback removed (503 until
  configured), demo guards + reset.
- ✅ Zerodha sync: login URL + sync endpoints, Kite holdings/MF/cash mapping, clean-replace
  `source=ZERODHA` entries, OpenAPI contract, Investments UI, E2E verified against a real Kite
  login.
- ✅ Production deployment live & E2E verified: Vercel UI + Coolify (Oracle ARM64)
  backend/sidecar/mcp-server + Atlas; OAuth sign-in, CORS, CAS upload confirmed.
- ✅ Real Google OAuth2 login replacing the dummy-user-only design; dev profile retains the
  seeded dummy user.
- ✅ JWT (24 h) + one-time code exchange; email allowlist; dummy-user migration hook
  (`MIGRATE_DUMMY_USER_EMAIL`).
- ✅ CAS import pipeline + transaction dedup + 6 h NAV refresh scheduler.
- ✅ Ownership checks on financial data queries; JSON 401 for unauthenticated API calls.
- ✅ `deploy/oracle/` Nginx/Docker sanitized templates; `deploy/coolify/` production compose.
- ✅ CI: GitHub Actions `checkstyle.yml` enforcing `mvn ... checkstyle:check` on backend and
  mcp-server.
