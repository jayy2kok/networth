# NetWorth — TODO / Living Work Log

This file tracks pending and in-flight work. Update statuses immediately upon completing a
milestone. Companion living docs: [requirements.md](requirements.md),
[architecture.md](architecture.md), [ERD.md](ERD.md).

Legend: ⬜ not started · 🚧 in progress · ✅ done · ⏸ deferred/blocked.

## Active Milestones

### 1. Production deployment cutover (Vercel + Coolify + Atlas) — ✅ deployed & E2E verified

Design in [`docs/plans/production-deployment-plan.md`](docs/plans/production-deployment-plan.md).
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
[`docs/plans/ai-portfolio-mcp-plan.md`](docs/plans/ai-portfolio-mcp-plan.md).

- [x] MCP server reads `MCP_MONGO_URI` (read-only Atlas role) in Coolify compose
- [x] Hermes local-dev connection path documented (`docs/mcp-client-setup.md`)
- [ ] **Prove a real Hermes connection against the deployed Oracle endpoint** (tool discovery, key auth, no-write DB role)
- [ ] Interactive client proof (ChatGPT/Gemini) — blocked on client auth support / OAuth decision
- [ ] Remaining planned tools: `get_budget_and_liabilities`, `evaluate_financial_scenario`, `get_investment_transactions` (implement only if a validated question requires them)
- [x] `/api/mcp-keys` JWT-protected and owner-scoped in prod (verified Google identity required)
- [ ] Hermes shadow-mode monitoring (schedule, source allow-list, budgets, dedup, alert channel)
- [ ] Atlas Free capacity/limits rehearsal + backup-restore test before cutover

### 3. Zerodha sync — ✅ implemented & E2E verified

Design in [`docs/plans/zerodha-import-plan.md`](docs/plans/zerodha-import-plan.md).

- [x] Login URL + sync endpoints; Kite Connect session; holdings/MF/cash mapping with symbol-based categorization
- [x] Clean-replace `source=ZERODHA` entries (manual + CAS untouched)
- [x] OpenAPI contract, frontend integration on Investments page, unit tests
- [x] E2E verification against a real Kite login (sync completes and imported entries appear on the Investments page)

### 4. TailAdmin theme — ✅ implemented

Design in [`docs/plans/tailadmin-theme-plan.md`](docs/plans/tailadmin-theme-plan.md).

- [x] Theme tokens + adapted layout/dashboard styles; `nw-theme`/`data-theme` preserved
- [x] Light/dark across pages; attribution + MIT notice retained
- [ ] Final responsive/accessibility pass at 375/768/1440 px incl. keyboard, contrast, reduced motion (partially validated)

### 5. News analyzer — ✅ implemented, tuning ongoing

- [x] Feed ingestion (RSS/HTML/NSE), relevance matcher, optional AI analysis, retention/pin/refresh API + UI
- [x] Scheduled daily run (08:00 IST) + per-run caps + 7-day `expiresAt` cleanup
- [ ] Tune relevance thresholds/caps against real feed noise
- [ ] E2E verification with a live AI key (currently graceful-degrades without `NEWS_AI_API_KEY`)

## Cross-cutting / quality debt

- [ ] **Contract-drift check**: confirm hand-written `model/document` classes and
  `backend/api/networth-api.yaml` stay aligned (OpenAPI models regenerate at build time but
  are not type-wired into the hand-written document classes today).
- [ ] Confirm intended behavior: Zerodha `MON100`/`NASDAQ`/`S&P500` holdings set
  `investmentType = ETF` but never get the `INTERNATIONAL` category tag (see
  `ZerodhaService`); decide whether to add the tag.
- [ ] Expected-open questions requiring owner input: audit actual cross-currency totals in
  liabilities; decide whether to represent them as "unavailable" rather than mixed.
- [ ] Keep `graft build` current after code changes (index refresh), and keep the repo-root
  living docs ([`requirements.md`](requirements.md), [`architecture.md`](architecture.md),
  [`ERD.md`](ERD.md)) in sync with each migration.

## Recently completed (for history)

- ✅ Production deployment live & E2E verified: Vercel UI + Coolify (Oracle ARM64) backend/sidecar/mcp-server + Atlas; OAuth sign-in, CORS, CAS upload confirmed (2026-12)
- ✅ Zerodha sync E2E verified against a real Kite login
- ✅ Real Google OAuth2 login replacing the dummy-user-only design; dev profile retains the seeded dummy user
- ✅ JWT (24 h) + one-time code exchange; email allowlist; dummy-user migration hook (`MIGRATE_DUMMY_USER_EMAIL`)
- ✅ CAS import pipeline + transaction dedup + 6 h NAV refresh scheduler
- ✅ Ownership checks on financial data queries; JSON 401 for unauthenticated API calls
- ✅ `deploy/oracle/` Nginx/Docker sanitized templates; `deploy/coolify/` production compose
- ✅ CI: GitHub Actions `checkstyle.yml` enforcing `mvn ... checkstyle:check` on backend and mcp-server