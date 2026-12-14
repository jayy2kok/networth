# NetWorth — UX / UI Design System

**Status:** living document · spec locked 2026-12-07 (UI rebuilt from it) · Stitch project
[`NetWorth — Sikka Dark Mode Redesign`](https://stitch.google.com/projects/18250518793916475852)
reviewed 2026-12-06, Stitch light-parity rendering still blocked (§17)

**Companions:** [requirements.md](requirements.md) · [architecture.md](architecture.md) ·
[ERD.md](ERD.md) · [TODO.md](TODO.md) · OpenAPI contract
[`backend/api/networth-api.yaml`](../backend/api/networth-api.yaml)

**Design systems in Stitch**

| Mode | Stitch asset | Use |
|---|---|---|
| Dark | `Sikka Obsidian Wealth` (`assets/14913616815661752502`) | default theme; all dark screens |
| Light | `Sikka Daylight Wealth` (`assets/8935663586694356509`) | light-mode counterpart; all light screens |

> This document is the **single source of truth** for visual decisions. Stitch screens are
> illustrations of this document; when they disagree, this document wins until the screen is
> regenerated. All new screens must be generated against the matching design-system asset and
> must ship in **both dark and light** variants.

---

## 1. Product & Design Goals

NetWorth is a single-owner personal wealth command centre replacing an Excel tracker. The UI
must make **financial direction** legible at a glance — net worth, monthly delta, cash-flow
direction, FIRE trajectory, and portfolio composition — rather than presenting static account
tables.

Design goals, in priority order:

1. **Direction over inventory.** Every screen answers "which way is this moving?" before it
   lists entries.
2. **One dataset, two themes.** Dark and light are equal citizens. Every screen, state, chart,
   badge, and empty state must be designed in both modes with identical information and
   hierarchy.
3. **Contract-honest UI.** Never display a metric the API cannot produce. Where the design
   needs a field that does not exist, either add it to the OpenAPI contract and `ERD.md` first
   or remove it from the screen.
4. **Calm precision.** Deep matte surfaces, hairline borders, tabular numbers, restrained
   colour; colour carries semantic financial meaning (positive/negative/caution), not decoration.
5. **Small, accessible, keyboard-complete.** Every action reachable by keyboard; every modal
   traps focus; every icon button has an accessible name; targets ≥ 44 × 44 px on touch.

---

## 2. Theme Architecture (implementation contract)

The existing frontend already persists the user's choice as `nw-theme` and applies
`data-theme="dark"` on `<html>` ([`useTheme.js`](../frontend/src/hooks/useTheme.js)). Keep
that contract. The new visual language is delivered **only** through semantic CSS custom
properties defined in `frontend/src/App.css` under `@theme` (light) and
`[data-theme='dark']` (dark). Components must never hard-code hex values.

```mermaid
flowchart LR
    LS[localStorage nw-theme] --> Hook[useTheme]
    System[prefers-color-scheme] -. fallback .-> Hook
    Hook -->|"data-theme='dark'"| Root[html]
    Hook -->|"no attribute"| Root
    Root --> Tokens["CSS custom properties<br/>@theme (light) / [data-theme=dark]"]
    Tokens --> Components["Cards · charts · nav · forms · badges"]
    StitchDark[Sikka Obsidian Wealth] --> Tokens
    StitchLight[Sikka Daylight Wealth] --> Tokens
```

**Rules**

- Semantic token names only (`--color-surface-card`, `--color-text-secondary`,
  `--color-positive`, …). No raw `#hex` in JSX or component CSS.
- Charts read the same tokens via `currentColor` / CSS variables; no hard-coded chart palettes.
- The theme toggle shows the **target** mode: ☀ in dark mode ("Switch to light mode"), ☾ in
  light mode ("Switch to dark mode"). `aria-label` is mandatory.
- Light mode must not be a filter/inversion. Every colour is chosen for its light surface.
- Prefer system `prefers-reduced-motion`; all transitions ≤ 200 ms.

---

## 3. Colour Tokens

### 3.1 Dark — "Obsidian Precision" (default)

| Token | Value | Role |
|---|---|---|
| `--color-canvas` | `#0B0E14` | App viewport background |
| `--color-surface-card` | `#10131A` | Card / bento surface |
| `--color-surface-elevated` | `#191C22` | Hover, tooltip, segmented track, nav |
| `--color-surface-high` | `#1D2026` | Nested blocks, table header |
| `--color-border` | `#1E2633` | 1px hairline card/table border |
| `--color-border-strong` | `#2B3648` | Focused/active control border |
| `--color-text-primary` | `#E1E2EB` | Primary text |
| `--color-text-secondary` | `#BACBBE` | Secondary labels |
| `--color-text-muted` | `#8B95A7` | Captions, axis ticks |
| `--color-positive` | `#10E59A` | Gains, savings, primary CTA, active nav |
| `--color-positive-soft` | `rgba(16,229,154,.14)` | Positive badge fill |
| `--color-info` | `#38BDF8` | Secondary series, international, liquidity |
| `--color-warning` | `#F5A623` | WANT category, caution, FIRE ring mid |
| `--color-negative` | `#FF5A6E` | Losses, liabilities, over-budget |
| `--color-negative-soft` | `rgba(255,90,110,.16)` | Negative badge fill |

### 3.2 Light — "Daylight Wealth"

| Token | Value | Role |
|---|---|---|
| `--color-canvas` | `#F6F8FB` | App viewport background |
| `--color-surface-card` | `#FFFFFF` | Card / bento surface |
| `--color-surface-elevated` | `#EEF2F7` | Hover, segmented track, nav |
| `--color-surface-high` | `#E7EDF5` | Nested blocks, table header |
| `--color-border` | `#E2E8F0` | 1px hairline border |
| `--color-border-strong` | `#CBD5E1` | Focused/active control border |
| `--color-text-primary` | `#0F172A` | Primary text |
| `--color-text-secondary` | `#475569` | Secondary labels |
| `--color-text-muted` | `#64748B` | Captions, axis ticks |
| `--color-positive` | `#059669` | Gains, savings, primary CTA, active nav |
| `--color-positive-soft` | `#ECFDF5` | Positive badge fill |
| `--color-info` | `#0284C7` | Secondary series |
| `--color-warning` | `#D97706` | WANT, caution |
| `--color-negative` | `#E11D48` | Losses, liabilities |
| `--color-negative-soft` | `#FFF1F2` | Negative badge fill |

**Contrast:** all text/background pairs above meet WCAG AA (≥ 4.5:1 for body, ≥ 3:1 for
large text and UI boundaries). Positive/negative text is never the only signal: pair it with
an arrow, sign, or label.

### 3.3 Semantic colour rules

| Meaning | Dark | Light |
|---|---|---|
| Positive delta / savings / primary CTA | mint `#10E59A` | emerald `#059669` |
| Negative delta / liability / loss | coral `#FF5A6E` | crimson `#E11D48` |
| Caution / WANT / FIRE milestone | amber `#F5A623` | amber `#D97706` |
| Secondary series / international / liquid | cyan `#38BDF8` | ocean `#0284C7` |
| Neutral data series | `#8B95A7` | `#64748B` |

`NEED` uses info, `WANT` uses warning, `SAVINGS` uses positive consistently in every chart and
badge.

---

## 4. Typography

| Token | Family | Size / line | Weight | Use |
|---|---|---|---|---|
| `display-lg` | Space Grotesk | 40 / 48 px | 700, −0.03em | Hero amounts, page hero |
| `display-lg-mobile` | Space Grotesk | 32 / 38 px | 700, −0.03em | Mobile hero amounts |
| `headline-lg` | Space Grotesk | 28 / 34 px | 700, −0.02em | Section headlines |
| `headline-md` | Space Grotesk | 22 / 28 px | 600, −0.02em | Card titles |
| `headline-sm` | Space Grotesk | 18 / 24 px | 600, −0.01em | Sub-card titles |
| `body-lg` | Plus Jakarta Sans | 16 / 24 px | 500 | Body / inputs |
| `body-md` | Plus Jakarta Sans | 14 / 20 px | 400 | Default UI text |
| `body-sm` | Plus Jakarta Sans | 12 / 16 px | 400 | Captions, helper text |
| `label-lg` | JetBrains Mono | 13 / 18 px | 600 | Tickers, amounts in tables |
| `label-md` | JetBrains Mono | 12 / 16 px | 500 | Badges, axis ticks |
| `label-sm` | JetBrains Mono | 11 / 14 px | 500 | Dense metadata |

**Rules**

- All monetary and percentage figures use `font-variant-numeric: tabular-nums`.
- Display/hero figures use Space Grotesk; body copy never does.
- Mono is for numbers and codes only, never paragraphs.
- Currency: use the `₹` glyph with the compact Indian format (`₹1.48Cr`, `₹84.2L`,
  `₹1,10,500`) via the existing `formatINR` / `formatCompact` utilities.
- Dates and percentages use locale-stable formatting; never mix `Oct 2024` and `2024-10`.

---

## 5. Spacing, Radius, Elevation, Motion

**Spacing scale (px):** 4 · 8 · 12 · 16 · 20 · 24 · 32 · 40 · 48.
Page gutters: 16 px mobile, 24 px tablet, 24–32 px desktop. Bento gap: 16 px mobile,
20–24 px desktop.

**Radius**

| Token | Value | Use |
|---|---|---|
| `radius-sm` | 4 px | Tags, badges, table cells |
| `radius-md` | 6 px | Buttons, chips, inputs, segmented inner tabs |
| `radius-lg` | 8 px | Cards, modals, popovers |
| `radius-xl` | 12 px | Large feature panels (sparingly) |
| `radius-full` | 9999 px | **Only** status dots, avatars, progress tracks. Never on buttons, chips, nav tiles, or badges. |

**Elevation:** no heavy shadows. Depth comes from tonal surfaces + 1 px borders. Floating
popovers/tooltips may use a soft shadow (`0 8px 24px rgba(0,0,0,.28)` dark,
`0 8px 24px rgba(15,23,42,.10)` light).

**Motion:** 120–200 ms ease-out for hover/press; 200 ms for accordion; no parallax, no infinite
decoration. Respect `prefers-reduced-motion`.

---

## 6. Layout & Responsive Behaviour

| Breakpoint | Layout |
|---|---|
| `< 768 px` (mobile) | Single column; sticky compact header; edge-to-edge bottom navigation; cards stack with 16 px gutters; tables become accordion cards. |
| `768–1199 px` (tablet) | Collapsible icon rail (72 px) or drawer; 2-column bento; tables may scroll horizontally with a sticky first column. |
| `≥ 1200 px` (desktop) | 240 px collapsible left rail; sticky top bar; 12-column asymmetric bento; 24 px gutters. |

**Mobile header:** page title (max one line, 18 px), optional icon-only primary action (with
`aria-label`), theme toggle, avatar/More. Never let the title truncate with an ellipsis; use a
short page name (`Dashboard`, `Investments`, `Budget`, `News`, `Assets`, `Liabilities`,
`Profile`, `Settings`).

**Mobile navigation:** fixed, edge-to-edge bottom bar, `border-top: 1px solid border`, height
64 px + safe-area inset. Five destinations: **Home · Invest · Budget · News · More**. Active
destination is a rounded-square (`8 px`) tile filled with the positive colour and
`on-positive` text. **More** opens a bottom sheet containing Assets, Liabilities, Profile,
Settings, theme toggle, and Sign out. Desktop sidebar exposes all destinations directly.

**Data tables:** header in `label-md`, rows 56 px, right-aligned numeric columns, one primary
action per row + overflow menu. On mobile, each row becomes an accordion card with the same
data and actions.

---

## 7. Information Architecture

```mermaid
flowchart TD
    Login["/login<br/>Google sign-in"] --> Callback["/auth/callback<br/>one-time code exchange"]
    Callback --> Dashboard["/ Dashboard"]
    Dashboard --> Investments["/investments"]
    Dashboard --> Assets["/assets"]
    Dashboard --> Liabilities["/liabilities"]
    Dashboard --> Budget["/budget"]
    Dashboard --> News["/news"]
    Dashboard --> Profile["/profile"]
    Dashboard --> Settings["/settings"]
    Investments -->|CAS / Zerodha| Imports["Import flows<br/>drop zone · sync · review"]
    Investments --> Transactions["Transaction history modal"]
    News --> Article["Article detail<br/>(/news/:id or modal)"]
    Settings --> MCP["MCP API keys"]
    More["Mobile More sheet"] --> Assets
    More --> Liabilities
    More --> Profile
    More --> Settings
    More --> SignOut["Sign out"]
```

Routes already implemented: `/login`, `/auth/callback`, `/`, `/investments`, `/news`,
`/assets`, `/liabilities`, `/budget`, `/profile`, `/settings`
([`App.jsx`](../frontend/src/App.jsx)). The design must cover **all** of them.

---

## 8. Navigation

### 8.1 Desktop sidebar

Order: Dashboard · Investments · News Analyzer · Assets · Liabilities · Budget. Divider.
Profile · Settings. Footer: avatar, name, FIRE tier. Active item: 8 px radius, positive tint
(12 %), positive icon/text, 2 px left indicator.

### 8.2 Mobile bottom bar

Home (dashboard), Invest (investments), Budget, News, More. Active tile: 8 px radius, positive
fill. Never use a floating pill dock; the bar is edge-to-edge on every screen. More icon is
always `more_horiz`; never a hamburger/settings glyph.

### 8.3 Header actions

- **Snapshot** appears on Dashboard, Investments, Assets/Liabilities, Budget (HIST-1). It is a
  primary button with a camera/plus icon; on mobile it collapses to an icon button with
  `aria-label="Take snapshot"`. After success: toast "Snapshot saved · 12 Dec 2026".
- **Refresh** appears on News (NEWS-4). Shows a spinner and disables while running; error
  toast on failure.
- **Theme toggle** everywhere, target-mode icon.
- **Avatar/More** on mobile; profile menu on desktop footer.

---

## 9. Component Inventory (must exist in both themes)

### 9.1 Foundations

| Component | Variants / states |
|---|---|
| Button | primary (positive fill), secondary (surface + border), ghost, danger, icon-only; default/hover/active/focus-visible/disabled/loading. Radius 6 px. Min height 40 px (44 px touch). |
| Segmented control | 2–5 options; rectangular track 8 px, inner active 6 px; used for `3M/6M/1Y/ALL`, `/mo /yr`, `Expenses/Income`, `Assets/Liabilities`. |
| Filter chip | rectangular 6 px; active positive fill; horizontally scrollable on mobile with fade edges and `aria-pressed`. |
| Input / Select / Date picker | label, helper, error, required, prefix (`₹`), suffix (currency). 40 px height. |
| Currency selector | ISO code (INR default) with search; shows "converted to INR by server" helper. |
| Switch | theme/reduced-motion; 44 × 24 px track, 6 px radius. |
| Badge / tag | `NEED` (info), `WANT` (warning), `SAVINGS` (positive), `LIABILITY` (negative), source tags `MANUAL · CAS · ZERODHA`, type tags. 4–6 px radius. |
| Tooltip / info popover | explains FIRE, runway, savings rate, liquid vs locked. Keyboard-focusable, not hover-only. |
| Toast / inline alert | success / error / info; dismissible; `role="status"` or `role="alert"`. |
| Modal / drawer | focus trap, Esc to close, labelled title, scroll lock, mobile bottom-sheet variant. |
| Confirm dialog | replaces `window.confirm` for destructive actions. |
| Skeleton / spinner / progress | list, card, chart, and import variants. |
| Empty state | icon, one-line explanation, primary action. Required for every list and chart. |
| Error state | message, retry action, correlation-safe wording. |
| Table | sticky header, sortable columns, row hover, overflow menu, mobile accordion equivalent. |
| Chart shell | title, definition tooltip, range control, export? (no), empty/insufficient-data state. |

### 9.2 Domain components

- **Metric card** — label, primary value, delta badge, definition tooltip, optional sparkline
  (only where historical data exists).
- **Hero net-worth card** — display amount, delta vs previous snapshot, gross-assets and
  liabilities sub-line, "as of" date, snapshot action.
- **FIRE gauge** — progress arc, target, still-need, years-to-FIRE, runway, retirement age/age.
- **Holding group / holding row** — type group header with count and group value, expandable
  row, source badge, current value, invested, P&L, actions (history, edit, delete).
- **Investment form modal** — name, type, invested/current value, currency, category tags
  (multi-select), MF-only fields when type = Mutual Fund / source = CAS.
- **Asset form modal** — name, type (`REAL_ESTATE · VEHICLE · JEWELRY · GOLD · OTHER`),
  acquisition cost, current value, currency.
- **Liability form modal** — name, type, outstanding amount, EMI, ROI, loan type
  (`OD · REGULAR`), first EMI date, tenure years, remaining EMIs, currency.
- **Income form modal** — source, amount, currency, frequency.
- **Expense form modal** — name, category (`NEED · WANT · SAVINGS`), amount, currency,
  frequency, `includeInRunway`, `includeInFIRE`.
- **Import strip** — Sync Zerodha; `Import CAS PDF` opens the guided CAS import
  modal, and dropping a PDF on the strip pre-loads it. States: idle,
  connecting, uploading, parsing, success, partial, error, retry.
- **CAS import modal (CasDropZone)** — wide modal with an
  `Upload PDF` / `Auto-Sync via Gmail (Optional · Free)` segmented control.
  Upload: drag-drop or browse with a client-side PDF pre-flight (magic bytes +
  `/Encrypt` detection), show/hide PAN password, a collapsible free
  CAMS/KFintech generation guide, and a per-user 10-minute cooldown countdown.
  Auto-sync: scoped `nwc_...` tokens (show-once secret, revoke/delete) plus a
  copy-ready Google Apps Script that keeps the CAS password in the user's own
  Google account.
- **Transaction history modal** — date, description, amount, units, NAV, balance, type;
  paginated/scrollable; empty state.
- **News card** — source, time, title, matched-holding/topic tags, sentiment/stance badge,
  summary, affected-holdings block, evidence accordion, caveats, pin, open detail.
- **MCP key row** — label, scopes, created, expiry, last-used (if available), revoke; create
  modal with show-once secret and copy button.

---

## 10. Metric Dictionary & Data Contracts

Every displayed metric must map to a field that exists (or is scheduled to exist) in the API.
This table is the review of the current Stitch screens against
[`DashboardSummary`](../backend/src/main/java/com/networth/model/DashboardSummary.java),
[`Snapshot`](../backend/api/networth-api.yaml), and [ERD.md](ERD.md).

| UI metric | Source field | Status | Notes |
|---|---|---|---|
| Net worth | `netWorth` | ✅ | Dashboard + snapshots |
| Gross assets | `totalAssets` | ✅ | **Includes investments**; label must say so |
| Physical assets | `totalAssetValue` / `totalRealEstate` | ✅ | `totalAssetValue` is physical-only |
| Investments total | `totalInvestments` | ✅ | |
| Liabilities total | `totalLiabilities` | ✅ | |
| Monthly net cash flow | `savingsPA / 12` | ✅ | Label "monthly net savings"; `expensePA = non-SAVINGS (NEED + WANT) + totalMonthlyEmi × 12`, so savings are after loan EMIs |
| Monthly essential expenses | `monthlyExpenses` | ✅ | NEED with `includeInRunway` + `totalMonthlyEmi`; basis for emergency target & runway |
| Savings rate | `savingsRate` | ✅ | % of income kept after NEED, WANT and loan EMIs; SAVINGS-category commitments are invested, not counted as spending |
| Total liquidity | `liquidAssets` | ✅ | LIQUID-tagged investments |
| Runway | `runwayYears` / `runwayMonths` | ✅ | `liquidAssets ÷ monthlyExpenses` (fractional — `double`) |
| Emergency fund target/surplus | `emergencyFundTarget`, `emergencySurplus` | ✅ | `6 × monthlyExpenses` vs liquid assets; shown on the Dashboard `Emergency fund` panel |
| FIRE target | `fireAmount` | ✅ | 25 × annual non-SAVINGS expenses flagged `includeInFIRE`; **finite loan EMIs excluded** |
| FIRE still need | `fireDiff` | ✅ | |
| FIRE achieved | `fireProgress` | ✅ | netWorth ÷ fireAmount |
| Years to FIRE | `yearsToFire` | ✅ | Coast-aware TVM; nullable — hide when null |
| Required monthly savings for FIRE | `fireRequiredMonthlySavings` | ✅ | `0` = FIRE or Coast FIRE already achieved; `null` when uncomputable (no DOB / `fireAmount ≤ 0` / past retirement age) |
| FIRE monthly savings surplus | `fireMonthlySavingsSurplus` | ✅ | `savingsPA/12 − fireRequiredMonthlySavings`; positive = ahead of pace, negative = monthly shortfall |
| Retirement countdown | `currentAge`, `retirementAge`, `yearsToRetirement` | ✅ | Show separately from years-to-FIRE |
| Monthly EMI total | `totalMonthlyEmi` | ✅ | Sum of liability `emi` |
| Category breakdown | `investmentByCategory` | ✅ in model, ❌ in OpenAPI | Add to contract |
| Type breakdown | `investmentByType` | ✅ in model, ❌ in OpenAPI | Use for "asset class mix" |
| Expense split | `expenseByCategory` | ✅ in model, ❌ in OpenAPI | Need/Want/Savings |
| Investment P&L % | `(currentValueINR − investedValueINR) / investedValueINR` | ✅ | Computed; not XIRR |
| XIRR | — | ❌ | **Remove from design** |
| Per-holding quantity / average price | — | ❌ (equities); MF has `units`, `latestNav` | **Remove for equities**; show invested/current |
| Per-holding 1-year trend | — | ❌ | **Remove sparkline** |
| Risk profile buckets | — | ❌ | **Replace with `investmentByType` mix** |
| Target US exposure / 75:25 target | — | ❌ | **Remove**; no settings field |
| Auto-debit day / income day-of-month | — | ❌ | **Remove**; only frequency exists |
| 50/30/20 targets | — | ❌ | **Remove target comparison**; show actual Need/Want/Savings only |
| Affected holding daily change | — | ❌ | **Remove**; show weight/value instead |
| News relevance score | `relevanceScore` | ✅ | Use for "High impact" filter threshold |
| Article detail | `GET /api/news/{id}` | ✅ | Screen missing |
| MCP keys | `/api/mcp-keys` | ✅ | Screen missing |

**Contract actions required before implementation**

1. Add `investmentByCategory`, `investmentByType`, `expenseByCategory`,
   `totalMonthlyEmi`, `monthlyExpenses`, `savingsRate`, `yearsToRetirement` to the
   `DashboardSummary` schema in `networth-api.yaml` (keeps contract-first honest).
2. Add `totalAssetValue` explicitly to the contract (already returned by the model).
3. Keep `savingsRate` in `Snapshot` and use it for the "vs last snapshot" delta.

---

## 11. Screen Specifications

### 11.1 `/login` — Sign in

**Missing from Stitch.** Centred card 400 px max, brand mark, title "NetWorth", one-line value
proposition, **Continue with Google** primary button (Google mark + label), allowlist/error
message area, theme toggle, footer "Single-owner, self-hosted". States: idle, redirecting,
`error=not_allowed` ("This Google account is not on the allowlist"), OAuth failure, network
error. Both themes.

Demo Account (implemented): when `GET /api/auth/config` returns `demoEnabled: true`, the card
shows a **"Try Demo Account"** button separated by an **"or" divider** below the Google button.
Clicking it calls `POST /api/auth/demo` (no auth), exchanges the returned demo JWT for a
session, and redirects into the app. The "Try Demo Account" button and divider are hidden when
the `demoEnabled` toggle is `false` (visibility gated by `GET /api/auth/config`, enabled via
`DEMO_AUTH_ENABLED`). While signed in as the demo persona, an in-app **`.demo-banner`** sits at
the top of the layout ("Demo account — sample data resets on every deployment.") and the restricted
actions (news refresh, MCP keys, Zerodha sync, CAS import) disable with inline notices alongside
403 backend enforcement.

### 11.2 `/auth/callback` — One-time code exchange

Minimal full-screen loader: brand mark, "Securing your session…", spinner. On failure, show
error + "Back to sign in". No navigation chrome.

### 11.3 `/` — Dashboard (Hero: "Wealth Direction")

**Above the fold**

1. Hero net-worth card: "Net worth", display amount, delta vs previous snapshot
   (₹ and %), "Gross assets" and "Liabilities" sub-values, as-of date, Snapshot action.
2. Net-worth-over-time chart (`3M/6M/1Y/ALL`): net worth solid positive line, assets info
   dashed, liabilities negative dashed; crosshair tooltip shows date + three values; empty
   state "Take a snapshot to start your history".
3. FIRE gauge card: achieved %, target, still need, years-to-FIRE, cash runway, retirement
   age + age (inline edit opens Settings/ retirement-age modal). If DOB missing, show
   "Add your date of birth in Settings". Footnote:
   "Liquid assets cover X months of essential NEED expenses and loan EMIs."

**KPI row** (`repeat(4, minmax(0, 1fr))`, 2-col tablet ≤ 1199px, 1-col mobile ≤ 560px):
**FIRE savings pace** (`FireSavingsPaceCard`, slot 1 — the standalone full-width panel and the
`Monthly net savings` KPI are removed; user-testing edit 2026-12-14) · Total liquidity ·
Investments total · Physical assets. Each has a definition tooltip; delta only where a previous
snapshot exists.

**FIRE savings pace KPI card** (`FireSavingsPaceCard`, `.metric-card.fire-pace-kpi`):
   - Header: `.metric-card__label` "FIRE savings pace" + `<Tooltip />` + status badge
     (`.metric-card__delta` tone: `✓ FIRE achieved` · `✓ Coast FIRE · ₹0/mo needed` ·
     `✓ On pace · ₹0/mo needed` · `↑ Ahead by ₹X/mo` · `↓ Short by ₹X/mo` ·
     `↓ Exceeds income by ₹X/mo` · `Setup needed`; wrapping allowed on narrow widths).
   - Compact 2-column **Current vs Needed** strip (`.fire-pace-kpi__pair`): **Current / mo**
     (`savingsPA / 12`, `--color-negative` when < 0) and **Needed / mo**
     (`fireRequiredMonthlySavings` or `—`); both `tabular-nums`, Space Grotesk, tuned so the two
     `₹X.XX L/mo` figures fit at 375/768/1440 px.
   - Slim dual **comparison bars** (when computable, 6px tracks): `Current` fill
     (`--color-positive` on pace, else `--color-negative`) vs `Needed` (`--color-info`), both
     scaled to the larger of the two (width clamped ≥ 0) + concise meta
     (`Savings rate X% · Coast FIRE` or `Savings rate X% · Retire at N (X yrs)`).
   - Missing-input CTA (when `fireRequiredMonthlySavings == null`): concise note + action button
     (≥ 44px touch target) to `/settings` (missing DOB or past retirement age) or `/budget`
     (`fireAmount ≤ 0`).

**Analytical row**

4. Category mix (Domestic / International / Liquid / Metals) with shares and values,
   filter-independent denominator (CALC-4). Overlapping tags are allowed; note that shares
   can sum to > 100 %.
5. Asset-class mix (`investmentByType`: Equity, MF/ETF, Debt/Bonds, FD, Retirals, Cash) as
   crisp rounded-square bars. Replaces the unsupported "Risk profile".
6. Expense split donut: NEED / WANT / SAVINGS with monthly amounts and % (CALC-6).
7. **Emergency fund panel (CALC-2):** target `monthlyExpenses × 6` vs `liquidAssets` coverage
   bar; note "Target is six months of essential NEED expenses and loan EMIs. Coverage compares
   liquid assets against that target."

**Removals:** risk profile, target US exposure, XIRR, "Live" badge, unsupported sparklines.

### 11.4 `/investments` — Portfolio

- Header: title, subtitle, `+ Add holding`, Sync Zerodha, `Import CAS PDF`
  (opens the guided CAS import modal; dropping a PDF on the import strip
  pre-loads it).
- Summary: current value, invested, unrealised P&L (₹ and **P&L %**), liquid vs locked
  (value and %). Replace "XIRR" with P&L %.
- Controls: search (name/ticker), type/category chips, source filter, sort (value, P&L %,
  name). Mobile: search expands from an icon; compact `Type` / `Category` / `Sort` dimension pills
  toggle inline wrapped chip trays with zero text overflow or clipping.
- Groups: **Equity · Mutual Funds · ETFs · Bonds & Debt · Fixed Deposits · Cash Equivalent ·
  Retirals**, each with count, group value, group P&L %. Collapsed by default except the first.
- Desktop table columns: Holding (name + source + tags) · Invested · Current value ·
  Unrealised P&L (₹ / %) · Category · Actions. No quantity/avg-price/trend columns.
- Mobile card: name, source, current value, P&L badge; expand for invested, P&L, category
  tags, units/NAV (MF only), History/Edit/Delete.
- Import states: connecting, uploading, parsing, success ("14 equities, 8 funds"), partial,
  error with retry; never leave the user on a spinner without a message.
- CAS import modal: `Upload PDF` tab — drag-drop/browse with a client-side
  pre-flight (magic bytes + `/Encrypt` detection), show/hide PAN password,
  collapsible free CAMS/KFintech guide, per-user 10-minute cooldown countdown;
  `Auto-Sync via Gmail (Optional · Free)` tab — scoped `nwc_...` token +
  Google Apps Script copy workflow.
- Empty state: "No investments yet" + Add holding / Sync / Import.
- Currency: every form includes currency; display INR-normalised value with original
  currency in the edit form. Mixed-currency caveat (DATA-7) in a helper tooltip.

### 11.5 `/assets` and `/liabilities`

**Assets**

- Header: "Assets & Property"; segmented `Assets | Liabilities`; Add asset / Add liability
  changes with the tab.
- KPI: physical assets · liabilities · gross-assets-to-liabilities coverage
  (`totalAssets ÷ totalLiabilities`, e.g. 5.4×). Do **not** divide physical assets by
  liabilities and call it 5.4×.
- Asset types: `REAL_ESTATE · VEHICLE · JEWELRY · GOLD · OTHER`. Remove `METALS` and `CASH`
  as asset types; SGB and savings accounts belong to investments.
- Equity-vs-debt panel: property value, home equity, outstanding home loan. Only when an
  asset of type `REAL_ESTATE` and a `HOME_LOAN` liability exist; otherwise hide.
- Table/cards: name + type, acquisition cost, current value, appreciation (₹ / %), actions.
- Empty state and delete confirmation.

**Liabilities (missing from Stitch)**

- Summary: total outstanding, monthly EMI total, weighted average ROI, count.
- Table/cards: name, type, outstanding, EMI, ROI, loan type (OD/REGULAR), first EMI date,
  remaining EMIs, tenure, actions.
- Add/edit modal with all DATA-3 fields.
- Relationship note: **liabilities are the source of truth for EMIs.** Do not also create an
  editable "Home Loan EMI" expense row; Budget shows the derived EMI line from
  `totalMonthlyEmi` (read-only) to avoid double counting.

### 11.6 `/budget` — Cash Flow & Budget

- Header: "Cash Flow", `/mo | /yr` toggle, `+ Entry` → menu (Add income / Add expense).
- Hero: monthly net savings (delta text "Income minus NEED + WANT + EMIs", hint "Gross income
  minus NEED, WANT and loan EMIs per selected period; Savings / SIP commitments are excluded"),
  savings rate, gross income, Liability EMIs (`totalMonthlyEmi × period`, derived read-only from
  liabilities so it is never counted twice as an expense), emergency runway (delta "Liquid assets
  ÷ monthly NEED + EMI spending", hint "How long liquid assets would cover essential NEED expenses
  and loan EMIs").
- Gross-income allocation bar: NEED / WANT / Savings / SIP with amounts and %, plus a
  **`Liability EMIs`** segment (`totalMonthlyEmi × period`, shown when `totalMonthlyEmi > 0`) so
  the bar reconciles with `Net savings`. An over-allocation warning appears when allocated
  spending exceeds gross income.
- **Remove the 50/30/20 target comparison** unless product decides to add configurable
  targets (YAGNI). Show actual split only.
- Tabs `Expenses | Income`.
- Expense rows: name, category badge, amount, frequency; edit/delete in overflow. Remove
  auto-debit day and "1st/5th of month" (not in the data model). SAVINGS rows are investment
  commitments, labelled "Savings / SIP".
- Income rows: source, amount, frequency. Remove day-of-month.
- Empty states for both tabs; totals reconcile with dashboard.

### 11.7 `/news` — Portfolio News Analyzer

- Header: title, Refresh, last-updated time.
- Filters: All · Pinned · High impact (`relevanceScore ≥` defined threshold, e.g. 70) ·
  Sentiment (Bullish/Neutral/Caution). Chips wrap or scroll with fade; no clipped labels.
- Card: source · relative time · pin toggle · title · matched-holding/topic tags ·
  sentiment/stance badge · summary · affected holdings (holding, stance, hypothesis,
  horizon, portfolio weight) · evidence accordion · caveat · "Read full article".
- **Article detail (missing):** `/news/:id` or modal with full summary, all affected holdings,
  evidence links, caveats, source link, analysis status. Handle states:
  `PENDING` (spinner), `NOT_CONFIGURED` ("AI analysis is off — add an API key in Settings"),
  `PAYWALLED`, `FAILED` + retry/manual refresh.
- Remove per-holding daily change (unsupported).
- Empty state: "No signals yet. Refresh or check your feeds."

### 11.8 `/profile` — Profile

**Missing from Stitch.** Google avatar, editable first/last name, read-only email, sign-out,
theme preference, account metadata. Save/cancel with inline validation and toast.

### 11.9 `/settings` — Settings & MCP access

**Missing from Stitch.** Sections:

1. **Financial profile** — DOB (date picker), currency (searchable ISO select), retirement
   age, expected return rate (%), inflation rate (%). Inline help explaining FIRE inputs.
2. **Appearance** — theme (Light / Dark / System), reduced motion. Persist `nw-theme`.
3. **MCP API keys** — list (label, scopes, created, expiry, revoked), Create key, show-once
   secret modal with copy + warning, Revoke confirmation. Empty state.
4. **Data & imports** — link to Investments import strip; optional export (only if implemented).
5. **Sign out.**

### 11.10 Transaction history modal

Opened from a holding. Shows linked MF transactions: date, description, amount, units, NAV,
balance, type; scrollable, empty state, close button. Read-only.

### 11.11 Error, loading, and empty states (global)

- Route-level error boundary: "Something went wrong" + Retry + Go home.
- 401: clear token, redirect to `/login` with `session_expired` message; no redirect loop.
- List skeletons: 3–5 shimmer rows; chart skeleton with axis placeholder.
- Empty charts: axis + explanatory copy, never a blank card.
- Toasts for save/delete/snapshot/import; inline alerts for form errors.

---

## 12. Charts & Data Visualisation

- **Net worth over time:** area gradient under a 2.5 px positive line; assets info dashed;
  liabilities negative dashed; dashed horizontal gridlines at 6 % opacity; compact INR axis
  (`₹40L`, `₹1.2Cr`); crosshair + tooltip; no 3-D/pie-for-time.
- **Donut / ring:** expense split only; centre shows total; legend rows show value and %;
  never rely on colour alone — legend text carries the label.
- **Bars:** crisp rounded-square bars (`4 px`), not capsules; value labels above/beside;
  ordered by magnitude.
- **FIRE gauge:** 240° arc; progress in positive with warning near milestones; centre %
  and label; missing data → dashed empty arc + "Add DOB / expenses".
- **Mobile charts:** minimum 240 px height; legends wrap below; tooltips never clip; axis
  labels never overflow (use compact format).
- **Empty/insufficient data:** show the axis and one sentence; never fabricate a trend.
- **Accessibility:** every chart has a text summary (`aria-label` or adjacent table) with the
  current values; colour is redundant with labels/signs.

---

## 13. Dark / Light Parity Rules

1. Every screen listed in §11 ships in **dark and light**.
2. Same information, same order, same actions in both modes; only tokens change.
3. Never use dark-only surfaces or light-only borders; all from tokens.
4. Chart series use the semantic tokens above; verify gridlines and tooltips in both modes.
5. Images/avatars: no drop shadows that only work on dark; use a 1 px border in light.
6. Empty/error/loading states are designed in both modes.
7. The theme toggle appears on every screen and persists `nw-theme`.
8. Contrast check both modes before sign-off (AA).

**Current Stitch coverage**

| Screen | Dark | Light |
|---|---|---|
| Dashboard (desktop) | ✅ | ✅ |
| Dashboard (mobile) | ✅ | ✅ |
| Budget (desktop) | ✅ | ❌ |
| Budget (mobile) | ✅ (duplicate screen) | ✅ |
| Investments (desktop) | ✅ | ❌ |
| Investments (mobile) | ✅ | ❌ |
| Assets & Liabilities (desktop) | ✅ (assets tab only) | ❌ |
| Liabilities (desktop/mobile) | ❌ | ❌ |
| News (desktop) | ✅ | ❌ |
| News (mobile) | ✅ | ❌ |
| News detail | ❌ | ❌ |
| Profile | ❌ | ❌ |
| Settings / MCP keys | ❌ | ❌ |
| Login / auth callback | ❌ | ❌ |
| Tablet layouts | ❌ | ❌ |

**Project hygiene:** the project had two identical mobile Budget dark screens (`00ab6040…`
and `90ddc09c…`) stacked at the same canvas position. The second instance
(`1b527a38…`) is now **hidden** on the canvas (2026-12-06); keep it hidden, or delete
instance via Stitch UI, and never regenerate it.

---

## 14. Accessibility

- WCAG 2.1 AA: text 4.5:1, large text 3:1, UI boundaries 3:1.
- Visible `:focus-visible` ring (2 px positive/text-secondary at 2 px offset) on all controls.
- Modals: labelled title, focus trap, Esc, restore focus to trigger.
- Tables: real `<table>` semantics on desktop; row actions labelled ("Edit Reliance
  Industries", not "Edit").
- Icon-only buttons have `aria-label`; decorative icons `aria-hidden`.
- Charts have textual summaries; deltas include sign + colour.
- Touch targets ≥ 44 × 44 px; no hover-only actions.
- Forms: label + helper + error, `aria-describedby`, no placeholder-as-label.
- Motion: respect `prefers-reduced-motion`.
- Language: plain English, no jargon in primary labels; FIRE/runway definitions in tooltips.

---

## 15. Review Findings & Resolutions (Stitch → contract)

### 15.1 Requirements inconsistencies

| # | Finding | Resolution |
|---|---|---|
| R1 | Dashboard labels `totalAssets` (which includes investments) as "Total Assets"; CALC-1 treats assets and investments separately. | Rename to **Gross assets** and always show the investment/physical split. |
| R2 | Design shows XIRR, risk buckets, per-holding quantity/avg price, 1-year sparklines, target US exposure, auto-debit days, 50/30/20 targets — none exist in the data model or API. | Remove or replace with supported fields (P&L %, `investmentByType` mix, invested/current, frequency only, actual split). |
| R3 | Assets design uses `METALS` and `CASH`; `AssetEntry.type` allows `REAL_ESTATE · VEHICLE · JEWELRY · GOLD · OTHER`. SGB/gold bonds are investments, not assets. | Use the entity enum; move SGB to investments (BONDS/ETF) and savings accounts to `CASH_EQUIVALENT` investments. |
| R4 | Liabilities exist in requirements/DATA-3 and the API but have no Stitch screen; the Assets screen only toggles a tab with no designed content. | Add a Liabilities screen + add/edit modal for both modes. |
| R5 | Budget shows "Home Loan EMI" as an editable expense while the liability also stores `emi`, and EMI totals disagree across screens (₹32k / ₹48.5k / ₹68.5k). | Liabilities are the single source of truth; Budget shows a read-only `totalMonthlyEmi` line. Remove duplicate expense rows. |
| R6 | News requirement NEWS-4 includes per-article detail; no detail screen exists. | Add article detail view/modal with AI analysis states. |
| R7 | MCP-3 requires key-management UI in Settings; no Settings screen exists. | Add Settings with MCP key list/create/revoke. |
| R8 | USER-1/USER-2 require Profile/Settings; neither is designed. | Add both. |
| R9 | AUTH-1 requires Google sign-in; no login screen. | Add login + callback screens. |
| R10 | CALC-2 emergency fund (6-month target vs liquid) is missing from the dashboard; runway is shown instead. | Add emergency fund target/surplus to the KPI row. |
| R11 | CALC-3 retirement countdown is conflated with years-to-FIRE ("Retire at 52 · Age 34" next to "Est. horizon 8.4 yrs"). | Show **Retirement in 18 yrs** and **FIRE in 6.0 yrs** as separate facts. |
| R12 | CALC-4 requires a category breakdown; design shows only Domestic/International and omits Metals/Liquid. | Show all four category shares (overlap allowed). |
| R13 | DATA-1 investment types include BONDS, DEBT, FIXED_DEPOSITS, CASH_EQUIVALENT; design groups/filters omit them. | Add groups and filter chips. |
| R14 | DATA-6/DATA-7 multi-currency with server-computed INR; design shows INR only and no form currency field. | Add currency to every monetary form; show INR-normalised values and the mixed-currency caveat. |
| R15 | NFR-8 requires tablet layouts; none exist. | Add tablet specs (§6) and verify 768/1024 px. |
| R16 | `DashboardSummary` exposes breakdown fields not present in the OpenAPI contract. | Update `networth-api.yaml` before implementing the new cards. |
| R17 | Dark/light parity is a key requirement but 7 content screens have no light variant. | Generate light counterparts (§13). |
| R18 | Duplicate mobile Budget screen in Stitch. | Keep one; hide/remove the duplicate. |

### 15.2 Visual / component inconsistencies

| # | Finding | Resolution |
|---|---|---|
| V1 | Mobile screens use `rounded-full` pills for buttons, chips and the bottom nav while the design system mandates rounded-square geometry; desktop already uses 6–8 px corners. | Use `radius-md/lg`; keep `full` only for dots, avatars, progress tracks. |
| V2 | Two mobile bottom-nav treatments: edge-to-edge (Dashboard/Budget) vs floating pill dock (Investments/News); active Invest tile renders coral in one render. | One edge-to-edge bar, positive active tile, `more_horiz` for More. |
| V3 | Mobile Dashboard title truncates ("Wealth Dire…"); light variant wraps to two lines. | Use short page titles; icon-only secondary actions; never ellipsis. |
| V4 | Theme toggle icon semantics differ (sun/moon as current vs target mode). | Always show the target mode; same aria-label pattern in both themes. |
| V5 | "Live" badge implies realtime updates; the app fetches on load. | Replace with "As of <date/time>" or remove. |
| V6 | Light-mode cards use 16–20 px radii; dark uses 8–12 px. | One radius scale (cards 8 px, modals 8 px, large panels 12 px). |
| V7 | Mock data disagrees across modes/screens: liquid 25 % vs 76 %, savings split 38/16/46 vs 32/22/46, P&L values differ, liabilities EMI 32k/48.5k/68.5k. | Adopt the canonical sample dataset in §16 for every Stitch screen. |
| V8 | News/Investments mobile chips clip at the right edge with no affordance. | Horizontal scroll with fade edges + `aria-label`; wrap if fewer than 5. |
| V9 | Risk chart labels differ (High/Low/Stable vs Low/Mod/High/Spec). | Remove the unsupported chart; use asset-class mix. |
| V10 | "OnTrack" / "Moderate-High" / "Healthy Coverage" appear without defined thresholds. | Define thresholds in design copy: coverage ≥ 3× healthy, 1–3× watch, < 1× at risk; FIRE progress labels by % bands. |
| V11 | Delete uses native `window.confirm` in code; no confirmation design. | Add a confirm dialog component. |
| V12 | No focus/disabled/loading/error designs for controls. | Add states to the component inventory (§9) and screens. |

---

## 16. Canonical Sample Dataset (use in every Stitch screen)

Use these values verbatim so desktop/mobile and dark/light variants agree.

| Item | Value |
|---|---|
| User | Aarav Mehta · FIRE tier: Pro · Age 34 · Retire at 52 |
| Net worth | ₹1,48,60,000 |
| Gross assets | ₹1,82,40,000 (investments ₹1,12,00,000 + physical ₹70,40,000) |
| Liabilities | ₹33,80,000 (home loan ₹31,20,000 + car loan ₹2,60,000) |
| Monthly EMI | ₹32,000 (home ₹28,000 + car ₹4,000) |
| Investments | current ₹1,12,00,000 · invested ₹84,20,000 · P&L ₹27,80,000 (+33.0 %) |
| Liquid / locked | ₹85,46,000 (76 %) / ₹26,54,000 (24 %) |
| Liquid assets (KPI) | ₹85,46,000 |
| Monthly income | ₹3,10,000 (salary ₹2,60,000 · rent ₹38,000 · dividends ₹12,000) |
| NEED / WANT / SAVINGS | ₹1,17,800 (38 %) · ₹49,700 (16 %) · ₹1,42,500 (46 %) |
| Savings rate | 35.6 % (after ₹32,000 EMI) |
| Monthly net savings | ₹1,10,500 |
| Runway base expenses | ₹1,49,800 (NEED-with-runway ₹1,17,800 + EMI ₹32,000) |
| Runway | 57.0 months → **4.8 yrs** |
| Emergency target / surplus | ₹8,98,800 / ₹76,47,200 |
| FIRE target / still need / progress | ₹3,00,00,000 / ₹1,51,40,000 / 49.5 % |
| Required for FIRE | ₹0 /mo (**Coast FIRE** — corpus compounds to target by retirement) |
| FIRE pace surplus | +₹1,10,500 /mo |
| Years to FIRE | 6.0 (Coast FIRE — finite) |
| Years to retirement | 18.0 |
| Physical assets | apartment ₹58,00,000 · car ₹11,20,000 · gold ₹1,20,000 (total ₹70,40,000) |
| Category mix | Domestic 78.4 % (₹87.8L) · International 21.6 % (₹24.2L) |

Derived values reconcile with `CalculationService` + `SampleDatasetFactory`
(validated by `CalculationServiceTest.sampleDatasetLatestSnapshotMatchesComputedSummary`):
`expensePA = (₹1,17,800 + ₹49,700) × 12 + ₹32,000 × 12 = ₹23,94,000`; `savingsPA = ₹37,20,000 −
₹23,94,000 = ₹13,26,000` (₹1,10,500/mo, 35.645 %); `monthlyExpenses = ₹1,49,800`;
`emergencyFundTarget = 6 × ₹1,49,800 = ₹8,98,800`; `runwayMonths = ₹85,46,000 ÷ ₹1,49,800 ≈
57.0`; `fireAmount = 25 × 12 × ₹1,00,000 FIRE-eligible expenses = ₹3,00,00,000` (EMIs excluded);
net worth compounds to ≈ ₹4,00,34,798 by age 52 > ₹3,00,00,000, so `fireRequiredMonthlySavings =
₹0` and Coast-aware `yearsToFire ≈ 5.97 yrs`.

> If a screen needs a value not in this table (e.g., group-level P&L), derive it from this
> dataset and keep it consistent across variants.
>
> Values above are the current `SampleDatasetFactory` seed + `CalculationService` output
> (2026-12). They are asserted by
> `CalculationServiceTest.sampleDatasetLatestSnapshotMatchesComputedSummary` — update the seed,
> `CalculationService`, this table, and that test together in one change.

---

## 17. Stitch Update Plan (already applied / to apply)

**Design systems**

- [x] Dark design system `Sikka Obsidian Wealth` updated with this document's visual rules
  (rounded-square geometry, semantic tokens, supported metrics, navigation).
- [x] Light design system `Sikka Daylight Wealth` completed to full parity (palette,
  typography scale, radius, chart rules).
- [ ] Regenerate any screen still using the old risk/XIRR/pill vocabulary.

**Screens**

Status note (2026-12-06): all screen **edits** were applied via `edit_screens` — reliable for
the 10 dark screens. Creating **new** screens (the light counterparts and the missing core
screens below) requires `generate_screen_from_text` / `generate_variants`, which were timing
out at the service layer this session (4 attempts across both endpoints, 0 screens landed
server-side; verified by `list_screens`). The briefs below are ready to re-run verbatim when
the creation endpoint recovers.

- [x] Mobile Dashboard (dark/light): short title, as-of date instead of "Live", consistent
  FIRE labels, edge-to-edge nav, rounded-square controls.
- [x] Mobile Investments (dark): remove unsupported qty/avg-price/trend, fix liquid %, P&L %,
  edge-to-edge nav, search/sort affordance.
- [x] Mobile Budget (dark/light): remove auto-debit days and 50/30/20 targets, one EMI
  source, consistent sample data.
- [x] Mobile News (dark): edge-to-edge nav, full filters, article-detail affordance, remove
  daily-change data.
- [ ] **Blocked — generate light counterparts** (design system `Sikka Daylight Wealth`
  `assets/8935663586694356509`, one `generate_screen_from_text` at a time, NEVER parallel —
  parallel generation is what times out first): Investments (desktop + mobile), Assets &
  Liabilities (desktop), Budget (desktop), News (desktop + mobile). Each brief: replicate the
  dark screen 1:1, light tokens `#F6F8FB`/`#FFFFFF`/`#E2E8F0`/`#0F172A`/`#059669`, rounded-square,
  sun theme icon, canonical dataset per §16, metric-honesty rules per §10.
- [ ] **Blocked — generate missing screens** (each dark + light): Liabilities (desktop +
  mobile), Profile, Settings/MCP keys, Login + auth callback, News article detail, tablet
  layouts. Briefs reference §11 screen specs and §16 sample data.

**Code follow-ups — all applied (2026-12-07, tracked in [TODO.md](TODO.md) → *Recently completed*)**

- **Done:** OpenAPI `DashboardSummary` carries the §10 breakdown fields.
- **Done:** `App.css` runs on the semantic tokens in §3 (no TailAdmin colour survives) while
  preserving `nw-theme` and `data-theme`.
- **Done:** §9 components exist — Modal (incl. sheet mode), Toast, EmptyState, Skeleton,
  SegmentedControl, CurrencySelect.
- **Done:** both themes verified on every route at 375/768/1440 (Orca embedded browser), plus
  login/CRUD/imports/news/MCP-key flows.

---

## 18. Resolved Decisions

1. **50/30/20** — the target comparison was **removed** (YAGNI). Budget shows actual
   Need/Want/Savings split only, with "no target split is imposed" copy.
2. **Total assets naming** — **Gross assets** adopted everywhere, always with the
   investment/physical split.
3. **Risk profile** — **`investmentByType` / category mix** is used; no risk-classification
   model exists or is planned without a validated requirement.
4. **Per-holding history** — **out of scope**. No XIRR, sparklines, or price-history store; the
   Investments page labels P&L as "not XIRR".
5. **Mobile More** — implemented as a **bottom sheet** (`PageContainer.jsx` → `Modal sheet`) with
   Assets, Liabilities, Profile, Settings, theme, and Sign out.
6. **Article detail** — implemented as an **in-page modal** (`ArticleDetail` in `NewsPage.jsx`);
   a dedicated `/news/:id` route was not adopted.

---

## 19. Definition of Done for a Screen

- [ ] Dark and light variants exist and use only semantic tokens.
- [ ] Every number maps to a field in §10; no unsupported metric.
- [ ] Loading, empty, error, and permission/401 states designed.
- [ ] Keyboard path, focus ring, modal trap, and touch targets verified.
- [ ] 375 / 768 / 1440 px layouts verified.
- [ ] Copy reviewed for plain English and consistent labels.
- [ ] Stitch screen regenerated against the matching design system.
- [ ] Docs (`design.md`, `requirements.md`, `ERD.md`, OpenAPI) updated together.
