# UI Rewrite per `design.md` — Orchestration Plan

**Status:** 🚧 in progress · **Branch:** `feature/ui-rewrite-designmd`
**Owner:** coordinator session (Claude Code) · spawned via Orca `/orchestration`
**Spec source of truth:** [`docs/design.md`](../design.md) · [`requirements.md`](../requirements.md)
**Contract source of truth:** [`backend/api/networth-api.yaml`](../../backend/api/networth-api.yaml)

---

## Objective

Rewrite the complete NetWorth UI so it implements `docs/design.md`:

- Full dark / light parity using semantic CSS custom properties (§2, §3, §13).
- Typography per §4 (Space Grotesk / Plus Jakarta Sans / JetBrains Mono), tabular numerals.
- Layout per §6/§8: 240 px desktop sidebar, edge-to-edge mobile bottom nav
  (Home · Invest · Budget · News · More) with a More bottom sheet.
- Component inventory §9 (both themes): Button, SegmentedControl, FilterChip,
  Input/Select/DatePicker, CurrencySelect, Switch, Badge/Tag, Tooltip, Toast,
  Modal/Drawer, ConfirmDialog, Skeleton/Spinner/Empty/Error states, Table,
  ChartShell, MetricCard, FIRE gauge, import strip, news card, MCP key row.
- Screen specs §11 for every route (login, callback, dashboard, investments,
  assets, liabilities, budget, news + article detail, profile, settings).
- Charts §12 (net-worth-over-time, expense donut, asset-class bars, FIRE arc)
  using semantic tokens only; every metric contract-honest per §10.
- Accessibility §14 (WCAG AA, keyboard, focus-visible, modals trap focus,
  touch targets ≥ 44 px, reduced-motion).

## Orchestration topology (Orca `/orchestration`)

Coding/bug-fixing → **Claude** agents. Visual testing / code review / critique →
**Antigravity** agents (`/ui-review`, `/frontend-design`, `/code-reviewer`,
`/orca-computer-use`).

| Wave | Worker | Agent | Scope (owns) | Parallel |
|---|---|---|---|---|
| 0 | coordinator (me) | — | local docker-compose dev env (Mongo on container), orchestrate | — |
| 1 | `w-backend` | Claude | `networth-api.yaml` `DashboardSummary` contract fix (§10), dev seeder with canonical dataset, backend green | parallel |
| 1 | `w-foundation` | Claude | `frontend/src/App.css` semantic tokens (dark+light), typography + `index.html`, layout (Sidebar/Navbar/PageContainer/mobile nav + More sheet), shared components §9, `useTheme` parity | parallel |
| 2 | `w-pages-a` | Claude | DashboardPage (hero, net-worth chart, FIRE gauge, KPI, category/asset-class/expense breakdowns, emergency fund) | parallel |
| 2 | `w-pages-b` | Claude | InvestmentsPage + import strip + TransactionHistoryModal | parallel |
| 2 | `w-pages-c` | Claude | AssetsPage + LiabilitiesPage | parallel |
| 2 | `w-pages-d` | Claude | BudgetPage + NewsPage (+ news detail) | parallel |
| 2 | `w-pages-e` | Claude | LoginPage, AuthCallbackPage, ProfilePage, SettingsPage (MCP keys) | wave 3 |
| 3 | `w-review` | Antigravity | visual verify + `/ui-review` + `/frontend-design` + `/code-reviewer` + `/orca-computer-use` on running app | parallel |
| 4 | `w-bugfix-*` | Claude | fix review findings, re-verify | as needed |

## Local dev environment (per user request)

- Root `docker-compose.yml` gains a **`mongodb`** service (image `mongo:8.3` — already
  pulled locally) with a named volume + healthcheck; backend & mcp-server default
  `MONGO_URI` / `MCP_MONGO_URI` to `mongodb://mongo:27017/networth` (overridable).
- **Isolation for live users:** `deploy/coolify/docker-compose.yml` (Oracle/Coolify
  prod, Atlas) and `frontend/vercel.json` (Vercel) are **untouched** — prod continues
  to use Atlas via Coolify env. Only the root *dev* compose changes.
- Dev profile seeds the dummy user; a dev-only seeder adds the canonical sample
  dataset (design.md §16) so dashboards/charts can be visually verified.
- Compose invocation on this host: standalone `docker-compose` (v5.8.1) — the
  `docker compose` plugin is absent.

## Contract drift fixes (§10 "Contract actions")

The hand-written `DashboardSummary` model already computes all §10 fields, but the
OpenAPI `DashboardSummary` schema is stale:

- Missing: `totalInvestments`, `totalAssetValue`, `totalRealEstate`, `savingsRate`,
  `monthlyExpenses`, `totalMonthlyEmi`, `emergencyFundTarget`, `emergencySurplus`,
  `currentAge`, `retirementAge`, `yearsToRetirement`, `investmentByCategory`,
  `investmentByType`, `expenseByCategory`, `liabilitiesBreakdown`.
- Stale/wrong in schema: `asOnDate`, `emergencySurplusDeficit`, `investmentSIP`
  (not in model) — reconcile schema to the model, delete or align these.
- Keep `Snapshot.savingsRate` (already present) for the "vs last snapshot" delta.
- Verify `mvn clean compile` passes under JDK 25 after the YAML change.

## Screen metric-honesty (§10) — must hold

Every rendered metric maps to a field the API actually returns. Dashboard widgets
use these fields from `DashboardSummary`:

`netWorth`, `totalAssets` (label "Gross assets"), `totalAssetValue` (physical),
`totalInvestments`, `totalLiabilities`, `savingsPA/12` ("monthly net savings"),
`savingsRate`, `liquidAssets`, `runwayYears`/`runwayMonths`,
`emergencyFundTarget`/`emergencySurplus`, `fireAmount`, `fireDiff`, `fireProgress`,
`yearsToFire` (hide when null), `currentAge`/`retirementAge`/`yearsToRetirement`,
`totalMonthlyEmi`, `investmentByCategory`, `investmentByType`, `expenseByCategory`.

Removed from design (unsupported): XIRR, risk buckets, per-holding qty/avg price,
1-yr holding sparklines, 50/30/20 target comparison, auto-debit day,
target US exposure, affected-holding daily change.

## Definition of Done

- [ ] Both themes on every route; no hard-coded hex in JSX/component CSS.
- [ ] Theme toggle persists `nw-theme`, target-mode icon, present on all screens.
- [ ] All screens render real API data with loading/empty/error states.
- [ ] Local stack (backend + mongo + sidecar + frontend) runs from `docker-compose`.
- [ ] `openapi.yaml` matches the model; backend compiles.
- [ ] Claude workers implement; Antigravity workers visually verify + review.
- [ ] `npm run build`, `npm run lint`, `prettier --check` green.
- [ ] Visual E2E on Pixel_9a_jayraj + desktop browser, dark AND light, 375/768/1440 px.
- [ ] Living docs updated: `design.md` §17 status, `TODO.md`, `requirements.md` §2.8.