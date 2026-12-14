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

## 2. FIRE savings pace & formula alignment — ⬜ planned

Prominent Dashboard comparison of Current vs. Required Monthly Net Savings for FIRE, plus
Indian-context formula audit fixes. Design in
[`plans/fire-savings-pace-plan.md`](plans/fire-savings-pace-plan.md).

- [ ] OpenAPI (`backend/api/networth-api.yaml`) & `DashboardSummary`: add
  `fireRequiredMonthlySavings` and `fireMonthlySavingsSurplus`; align `runwayMonths` type
  (`double`) and `expensePA`/`savingsPA`/`monthlyExpenses`/`emergencyFundTarget`/`yearsToFire`
  descriptions
- [ ] `CalculationService`: add Coast-aware TVM `computeRequiredMonthlySavingsForFire` and align
  `computeYearsToFire` (compound existing `netWorth` at `realMonthly` using
  `currentMonthlyNetSavings = savingsPA / 12`)
- [ ] `CalculationService`: include `totalMonthlyEmi` in `expensePA` (`savingsPA`/`savingsRate`)
  and `monthlyExpenses` (`emergencyFundTarget`/`runwayMonths`), while keeping finite EMIs out of
  the perpetual `25×` `fireAmount`
- [ ] `CalculationService`: unify `emergencyFundTarget` and `runwayMonths` to filter
  `"NEED".equals(category) && (includeInRunway == null || includeInRunway)` + `totalMonthlyEmi`
- [ ] `SampleDatasetFactory`: keep latest canonical snapshot `savingsRate` and `runwayMonths` in
  sync with `CalculationService`
- [ ] Backend unit tests: `CalculationServiceTest` covering Coast FIRE, shortfall/surplus,
  `yearsToFire` symmetry, zero/negative real return, EMI exclusion from `25×` FIRE, and `NEED` +
  `includeInRunway` filtering (`mvn clean compile checkstyle:check test`)
- [ ] Frontend: fix `annualMultiplier` in `frontend/src/utils/formatCurrency.js` and reuse in
  `BudgetPage.jsx` (incl. `Liability EMIs` segment in `Gross-income allocation`)
- [ ] Frontend UI: add `FireSavingsPaceCard` below `.dashboard-top` and FIRE pace delta badge on
  the `Monthly net savings` KPI card in `DashboardPage.jsx` (dark/light parity, responsive
  375/768/1440 px, `npm run lint && npm run format:check && npm run build`)
- [ ] Sync living docs (`requirements.md`, `architecture.md`, `design.md` §§10/11.3/11.6/16,
  `TODO.md`, `README.md`) and verify E2E in Docker + browser

## 3. News analyzer — ✅ implemented, tuning ongoing

- [ ] Tune relevance thresholds/caps against real feed noise
- [ ] E2E verification with a live AI key (currently gracefully degrades without
  `NEWS_AI_API_KEY`)

## 4. Stitch light-parity & missing screens — ⏸ blocked on Stitch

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

## 5. Owner / ops actions

- [ ] Revoke the Coolify API token shared during planning once setup is complete (if not already
  rotated)
- [ ] Atlas M0 capacity/limits rehearsal + a backup-restore drill (manual `mongodump`/restore) to
  confirm recovery headroom

---

## Cross-cutting / quality debt

- [ ] **Contract-drift check**: confirm hand-written `model/document` classes and
  `backend/api/networth-api.yaml` stay aligned (OpenAPI models regenerate at build time but are
  not type-wired into the hand-written document classes today; align `runwayMonths` type and
  field descriptions in the FIRE savings pace milestone).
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

- ✅ Living-docs refresh (2026-12-14): removed 11 completed plans; `TODO.md` now tracks open work
  only; `README.md` lists just the two open plans; `architecture.md` §4.4/§8/§9, `design.md`
  §16/§17/§18, `requirements.md` USER-3, and `mcp-client-setup.md` synced to the code and the
  live deployment; canonical dataset reconciled to `SampleDatasetFactory`.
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
