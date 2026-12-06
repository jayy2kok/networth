# Visual Review Report — w3-visual-a (Dashboard + Investments)

Reviewed live build at `http://localhost:5050` across **1440px, 768px, and 375px** in **Dark** and **Light** themes (`nw-theme` persistence verified across reload), against `docs/design.md` (§10, §11.3, §11.4, §12, §13, §14, §16) and `docs/requirements.md` (`CALC-*`, `DATA-*`, `UX-*`). Console errors: **0**. Failed network requests: **0**. Horizontal overflow (`scrollWidth > innerWidth`): **none** at any tested width.

## Per-Screen Verdict

| Screen | 1440px Dark | 1440px Light | 768px Dark | 768px Light | 375px Dark | 375px Light |
|---|---|---|---|---|---|---|
| Dashboard (`/`) | ISSUES | ISSUES | ISSUES | ISSUES | ISSUES | ISSUES |
| Investments (`/investments`) | ISSUES | ISSUES | ISSUES | ISSUES | ISSUES | ISSUES |

### Seeded Dataset Verification (Aarav Mehta)
- **Dashboard (`/`)**: Net worth `₹1,48,60,000`; Gross assets `₹1.82 Cr` (`₹1.12 Cr` investments + `₹70.40 L` physical assets); Liabilities `₹33.80 L`; Liquid assets `₹85.46 L`; Monthly net savings `₹1.43 L` (Savings rate `46.0%`); FIRE `49.5%` achieved, target `₹3.00 Cr`, still need `₹1.51 Cr`, Years to FIRE `7.2 yrs`; Runway `6.0 yrs` (`73 months`); Emergency target `₹7.07 L` (`₹7,06,800`), surplus `₹78.39 L`, coverage `1209%`. Category mix: Domestic `₹87.80 L` (`78.4%`), International `₹24.20 L` (`21.6%`), Liquid `₹85.46 L` (`76.3%`), Metals `₹0` (`0.0%`). Expense split: `₹37.20 L` (`Need 38.0%`, `Want 16.0%`, `Savings 46.0%`).
- **Investments (`/investments`)**: `12 holdings`, current value `₹1.12 Cr`, invested `₹84.20 L`, unrealised P&L `₹27.80 L` (`+33.02%`), Liquid `₹85.46 L` (`76.3%`) / Locked `₹26.54 L` (`23.7%`). Populated groups rendered: `Equity (5)`, `Bonds & debt (3)`, `Fixed deposits (2)`, `Cash equivalent (2)`; all 7 type filter chips present (`Equity`, `Mutual funds`, `ETFs`, `Bonds & debt`, `Fixed deposits`, `Cash equivalent`, `Retirals`).

---

## Numbered Defect List

1. **[Major] Broken `--color-primary` token makes active `All` chip nearly invisible in Transaction History modal; uses pill chips & emojis**
   - **Location**: Investments (`/investments`) → `Transaction History` modal (`#txn-history-modal`, `frontend/src/components/common/TransactionHistoryModal.jsx` lines 99, 119, 134–140, 160).
   - **Evidence**: `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\fe110954-6628-4b3e-afcc-1fb1a00ed358-screenshot.png`
   - **Expected**: Rectangular `6 px` filter chips (`design.md §9.1`) using defined semantic tokens (`--color-positive` / `--color-on-positive`) meeting WCAG AA ≥ 4.5:1 contrast (`§14`), `aria-label="Close"` on close button, and vector/clean iconography instead of emojis.
   - **Actual**: Active chip uses `background: var(--color-primary)` (undefined in `App.css`, resolving to transparent) with `color: '#1A1D27'`, making `All` nearly invisible against `#10131a`. Filter chips use `borderRadius: 20` (pills), `✕` lacks `aria-label`, and title/empty state use `📜` / `📋` emojis.

2. **[Major] Net worth over time X-axis labels overlap the chart legend on 375px mobile (Dark & Light)**
   - **Location**: Dashboard (`/`) → `Net worth over time` chart X-axis & `.dashboard-legend` (`frontend/src/pages/DashboardPage.jsx` lines 433–514, `frontend/src/pages/DashboardPage.css` lines 98–109).
   - **Evidence**: `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\e7a075c4-c1e8-41df-a322-10aba5c42fad-screenshot.png`, `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\cdf08312-b62e-4d61-b7e3-945284c5620f-screenshot.png`
   - **Expected**: X-axis tick labels (`Jan '26`, `Apr '26`, `Aug '26`, `Dec '26`) sit cleanly above the wrapped legend (`design.md §12`).
   - **Actual**: Month labels collide directly on top of `— Net worth  -- Gross assets  -- Liabilities` at 375px in both themes.

3. **[Major] Investments Type and Category chips clip abruptly at 768px tablet and Category collides with Sort select**
   - **Location**: Investments (`/investments`) → `Find and filter holdings` bar at 768px (`frontend/src/pages/InvestmentsPage.jsx`, `frontend/src/pages/InvestmentsPage.css`).
   - **Evidence**: `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\92c0a286-057c-4613-bc5f-64a9dbdfd58e-screenshot.png`, `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\2bbcef5b-48a3-481c-b0da-39f6e713d156-screenshot.png`
   - **Expected**: Fade edges on horizontally scrollable chip strips, or wrapped chips when fewer than 5 (`design.md §15.2 V8`), without clipping into adjacent controls.
   - **Actual**: At 768px, `Cash equivalent` is hard-clipped to `Cash` (`Retirals` off-edge) with no fade affordance, and `Metals` clips directly against the `Default order` select dropdown. (At 375px, fade edges work, though `Category` shows only ~1.5 chips next to Sort.)

4. **[Major] Mobile/interactive touch targets under 44×44 px**
   - **Location**: Dashboard (`/`) & Investments (`/investments`) at 375px → mobile header `Profile` (`40×40 px`) and `#theme-toggle-btn` (`40×40 px`), `?` tooltip buttons (`18×18 px`), Investments mobile `Close search` (`32×32 px`), group header buttons (`40 px` height), and filter chips (`32 px` height; `All`/`CAS` `27–38 px` wide).
   - **Evidence**: Live DOM `getBoundingClientRect()` measurements on `/` and `/investments` at 375px.
   - **Expected**: Touch targets ≥ 44 × 44 px (`design.md §14`).
   - **Actual**: 12 controls on `/` and 15 controls on `/investments` measure below 44 px in width or height.

5. **[Minor] Dashboard Snapshot button produces no confirmation toast**
   - **Location**: Dashboard (`/`) → Hero net-worth `Snapshot` button (`frontend/src/pages/DashboardPage.jsx` line 339, `frontend/src/hooks/useSnapshots.js` lines 33–43).
   - **Evidence**: `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\19174dec-b05f-463d-95fc-902f0970555e-screenshot.png` (`POST /api/snapshots` returned 200; `- region "Notifications"` stayed empty).
   - **Expected**: Toast `"Snapshot saved · <date>"` after success (`design.md §8.3`, `§11.11`).
   - **Actual**: No toast appears on snapshot creation.

6. **[Minor] Category mix "Liquid" bar uses `--color-warning` (amber) instead of `--color-info` (cyan/ocean)**
   - **Location**: Dashboard (`/`) → `Category mix` → `Liquid` bar (`frontend/src/pages/DashboardPage.jsx` line 52).
   - **Evidence**: `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\2d274149-9ffb-4b5b-bfb9-2f4eb1c7a018-screenshot.png`, `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\da8d17ca-7608-4456-8b3b-3e9e697968b4-screenshot.png`
   - **Expected**: `design.md §3.3` specifies cyan/ocean (`--color-info`) for `liquid` and reserves amber (`--color-warning`) for `caution / WANT / FIRE milestone`.
   - **Actual**: `Liquid` renders in amber, visually signaling caution for healthy liquidity.

7. **[Minor] Hero net-worth negative delta renders a double negative (`↓ -₹15.0K · -0.10%`)**
   - **Location**: Dashboard (`/`) → Hero net-worth delta badge (`frontend/src/components/domain/HeroNetWorth.jsx` lines 31–46).
   - **Evidence**: `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\da8d17ca-7608-4456-8b3b-3e9e697968b4-screenshot.png`, `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\4b8a9bf2-9e94-4bb9-b850-17b042a4fdc9-screenshot.png`
   - **Expected**: Arrow + unsigned delta (`↓ ₹15.0K`) matching the KPI cards below (`DashboardPage.jsx` line 130).
   - **Actual**: Displays both `↓` and `-₹15.0K`.

8. **[Minor] Expense split donut animation exceeds 200 ms motion budget**
   - **Location**: Dashboard (`/`) → `Expense split` Recharts `<Pie>` (`frontend/src/pages/DashboardPage.jsx` lines 592–605).
   - **Evidence**: `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\aa469411-d9f6-4ea1-8aab-b4cc114c8d5e-screenshot.png` (invisible right after load) vs `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\da8d17ca-7608-4456-8b3b-3e9e697968b4-screenshot.png` (visible after ~1s).
   - **Expected**: All transitions ≤ 200 ms (`design.md §2`, `§5`).
   - **Actual**: Recharts default ~1500 ms sweep animation leaves the donut blank immediately post-load.

9. **[Minor] Tablet 768px rail cramps `₹1.49 Cr` and Dashboard analytical cards collapse to 1 column**
   - **Location**: Global 72px tablet sidebar (`frontend/src/App.css` lines 1628–1639) & Dashboard analytical row (`frontend/src/pages/DashboardPage.css` line 489).
   - **Evidence**: `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\3cd1632c-eab8-4078-8ae6-3bcf546c8463-screenshot.png`, `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\2f0f62e4-9e94-4c1d-94e9-f5dff301f12d-screenshot.png`
   - **Expected**: Collapsible icon rail/drawer and 2-column bento for `768–1199 px` (`design.md §6`).
   - **Actual**: Rail has no expand toggle and wraps `₹1.49` / `Cr` tightly inside a narrow box; `.dashboard-analytics` drops to 1 column below 860px.

10. **[Minor] Hero net-worth card stretches to match FIRE card at 1440px, leaving empty bottom whitespace; chart sits below KPI row**
    - **Location**: Dashboard (`/`) at 1440px (`frontend/src/pages/DashboardPage.css` lines 15–31, `frontend/src/pages/DashboardPage.jsx` lines 330–411).
    - **Evidence**: `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\2d274149-9ffb-4b5b-bfb9-2f4eb1c7a018-screenshot.png`, `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\da8d17ca-7608-4456-8b3b-3e9e697968b4-screenshot.png`
    - **Expected**: Compact hero density and above-the-fold placement of Hero + Net worth chart + FIRE gauge above the KPI row (`design.md §11.3`).
    - **Actual**: `.dashboard-hero .hero-networth { flex: 1; }` creates ~160px of dead space inside the Hero card, while `Net worth over time` is pushed below the KPI row.

11. **[Nit] Redundant controls and minor spec drifts vs `design.md`**
    - Desktop shows two simultaneous theme toggles (sidebar footer + top sticky bar).
    - Sidebar footer omits FIRE tier (`§8.1`), showing a Net Worth mini-card instead.
    - Investments duplicates `Sync Zerodha` and `Import CAS PDF` in both the page header and the import strip immediately below the KPI cards.
    - Investments desktop table merges category tags into the `Holding` cell rather than a separate `Category` column (`§11.4`).
    - `Category mix` lacks a `?` tooltip button present on all sibling Dashboard cards.
    - **Evidence**: `2d274149-9ffb-4b5b-bfb9-2f4eb1c7a018-screenshot.png`, `8b830776-9085-4aff-85c2-f3c2423d5ae9-screenshot.png`, `b9a7f2af-58d9-42d0-b529-e38cc11b2d00-screenshot.png`

---

## Visual Fidelity Critique (`design.md`)

Overall visual fidelity to `design.md` ("Obsidian Precision" dark / "Daylight Wealth" light) is **strong**: semantic CSS tokens, Space Grotesk + Plus Jakarta Sans + JetBrains Mono typography with `tabular-nums`, rounded-square `4/6/8/12 px` geometry, hairline 1px borders, edge-to-edge mobile bottom nav with `more_horiz` More sheet, `:focus-visible` outlines, chart `aria-label` summaries, and metric honesty (no XIRR, no risk buckets, no 50/30/20 targets, no equity qty/avg-price) are faithfully implemented across both themes. The main gaps are isolated to one unmigrated legacy component (`TransactionHistoryModal` still referencing `--color-primary`, pill chips, and emojis), responsive spacing/clipping at 768px/375px (mobile chart legend overlap, tablet chip clipping, <44px touch targets), and minor polish items (Snapshot toast, Liquid bar semantic colour, double-negative hero delta, and Hero card vertical stretch at 1440px).
