# Review Report — `w3-review-c` (Shell, Profile, Settings, Login & Cross-Cutting Frontend)

**Target:** http://localhost:5050 (Docker Compose dev auto-auth as Aarav Mehta)  
**Branch / Diff:** `jayy2kok/w3-review-c` (`fbe6d22..HEAD -- frontend/src`, 43 files)  
**Mode:** Read-only review (no repo files modified; live test mutations restored)

---

## 1. Per-Area Verdict

| Area | Verdict | Summary |
|---|---|---|
| **1. Navigation Shell** (`Sidebar`, `Navbar`, `PageContainer`, `Modal`, `App.css`) | **Needs Improvement** | Layout, active states, 72px tablet rail, mobile bottom nav, and More sheet Esc/focus trap work well with 0 console errors, but touch targets (<44px), redundant theme buttons, duplicate page headers, missing `ErrorBoundary`, and stale sidebar net-worth card violate `design.md` §1/§6/§8/§11.11/§14. |
| **2. Profile** (`/profile`) | **Needs Improvement** | Edit flow, dirty tracking, validation, Cancel, avatar fallback, and save toast work cleanly; however, duplicate header, raw `<input>` instead of `<Input>`, and stale validation error on typing need cleanup. |
| **3. Settings** (`/settings`) | **Fail** | Multiple functional & architectural defects: `System` theme is overwritten by `useTheme` on reload/navigation and desyncs from the navbar toggle; `Reduce motion` only initializes/applies when `/settings` is mounted; `CreateMcpKeyModal` and `McpKeyRow` were left as dead code while `SettingsPage` re-implements an inferior inline modal; Financial Profile lacks dirty tracking/Cancel. |
| **4. Login & Auth** (`/login`, `/auth/callback`, `api.js`) | **Needs Improvement** | Dev auto-auth redirects `/login` to `/` on direct navigation, though in-app Sign Out renders `/login` cleanly (verified visually). Missing `?error=session_expired` redirect & message (`design.md` §11.11) and `location.state.from` redirect support. |
| **5. Cross-Cutting Frontend** (`fbe6d22..HEAD`) | **Fail** | Critical frequency/currency contract mismatches (`BudgetPage`, `IncomeFormModal`, `ExpenseFormModal`, `AssetsPage`), raw hex/missing `--color-primary` CSS token & broken modal accessibility in `TransactionHistoryModal`, un-shared `useDashboard`/`useProfile` state causing stale KPIs, and uncleaned timers + wrong error key in `CasDropZone`. |

---

## 2. Numbered Defect List

### D1 — **High**: `System` theme preference is destroyed on reload/navigation and desyncs with global theme toggle
- **Location:** `frontend/src/hooks/useTheme.js:40,67-69`, `frontend/src/pages/SettingsPage.jsx:35-83`
- **Evidence:** On `/settings`, clicking `System` removes `localStorage.nw-theme` (`SettingsPage.jsx:63`). However, `useTheme()` runs `useEffect(() => { applyTheme(readTheme()) }, [])` on mount, and `applyTheme` unconditionally executes `localStorage.setItem(THEME_KEY, theme)`. Additionally, `useThemeSetting` keeps local `useState` unsubscribed from `useTheme`. Live browser test: after selecting `System` (`nwThemeLS: null`), clicking `#theme-toggle-btn` switched the document to light (`nwThemeLS: "light"`, `dataTheme: null`) while `SegmentedControl[aria-label="Theme"]` remained `aria-pressed="true"` on `System`.
- **Expected vs Actual:** Selecting `System` should persist across reloads/navigation and stay synchronized with all theme toggles; instead, `useTheme` overwrites `nw-theme` with `'dark'`/`'light'`, and Settings UI falls out of sync.

### D2 — **High**: `Reduce motion` preference is only applied and styled when `SettingsPage` is mounted/loaded
- **Location:** `frontend/src/pages/SettingsPage.jsx:85-112`, `frontend/src/pages/SettingsPage.css:174-180`
- **Evidence:** `useReducedMotion` (which sets `data-reduced-motion="true"` on `<html>`) and the CSS rule `html[data-reduced-motion='true'] *` only exist inside `SettingsPage.jsx` and `SettingsPage.css`.
- **Expected vs Actual:** Reloading `/` or any route after enabling Reduce Motion should suppress animations app-wide; instead, `data-reduced-motion` is absent from `<html>` until the user visits `/settings`.

### D3 — **High**: Budget frequencies (`HALF_YEARLY`, `BI_WEEKLY`, `WEEKLY`) and `/mo` income display corrupt cash-flow math
- **Location:** `frontend/src/components/domain/IncomeFormModal.jsx:18-25`, `frontend/src/components/domain/ExpenseFormModal.jsx:16-21`, `frontend/src/pages/BudgetPage.jsx:67-71,585-588`, `backend/src/main/java/com/networth/service/CalculationService.java:277-286`, `backend/src/main/java/com/networth/service/ProfileService.java:239-258`
- **Evidence:** `IncomeFormModal` offers `HALF_YEARLY`, `BI_WEEKLY`, `WEEKLY` and `ExpenseFormModal` offers `HALF_YEARLY`, but backend `CalculationService.freqMultiplier()` and `ProfileService.enrichExpense()` only handle `YEARLY` (×1) and `QUARTERLY` (×4), falling into `default -> 12` (`MONTHLY`). Furthermore, `BudgetPage.jsx:585-588` computes monthly income rows as `(income.amountInr ?? 0) * (period === 'mo' ? 1 : annualIncomeMultiplier(income.frequency))`, which shows the full yearly or quarterly amount in `/mo` mode instead of dividing by 12 or 3.
- **Expected vs Actual:** Supported frequencies and period normalizations should match backend math accurately across `/mo` and `/yr`.

### D4 — **High**: `TransactionHistoryModal` bypasses `<Modal>`, uses raw hex colors, and breaks active chip contrast via undefined `--color-primary`
- **Location:** `frontend/src/components/common/TransactionHistoryModal.jsx:10-24,79-149`
- **Evidence:** Uses a bespoke `.modal-overlay` instead of `<Modal>` (lacking focus trap, Escape key close, `aria-labelledby`, and scroll lock), omits `aria-label="Close"` on `.modal-close` (line 119), hardcodes 13 `#hex`/`rgba` colors (`#10b981`, `#ef4444`, `#6366f1`, `#fb923c`, `#22d3ee`, `#94a3b8`, `#1A1D27`), applies `borderRadius: 20` (violating `design.md` §5), and styles the active filter button with `background: var(--color-primary)` (undefined in `App.css` `@theme`) + `color: '#1A1D27'`, making active chip text invisible dark-on-dark in dark mode.
- **Expected vs Actual:** Should reuse `<Modal>` and `<FilterChip>` with semantic CSS tokens.

### D5 — **High**: Dead code (`CreateMcpKeyModal`, `McpKeyRow`) vs inferior inline MCP implementation in `SettingsPage`
- **Location:** `frontend/src/components/domain/CreateMcpKeyModal.jsx:35-205`, `frontend/src/components/domain/McpKeyRow.jsx:10-60`, `frontend/src/components/domain/index.js:16-17`, `frontend/src/pages/SettingsPage.jsx:362-619`
- **Evidence:** `graft callers` and grep confirm `CreateMcpKeyModal` and `McpKeyRow` have zero callers. `SettingsPage.jsx` re-implements an inline modal that hardcodes all 4 `MCP_SCOPES` (even though backend `McpApiKeyService` supports selective scopes, as shown by the existing `probe` key with `BUDGET:READ`), uses a raw `<select>` (`30/90/180 days`) instead of `DatePicker`, omits clipboard-failure feedback, and omits `lastUsedAt` display.
- **Expected vs Actual:** `SettingsPage` should compose `CreateMcpKeyModal` (and `McpKeyRow` or aligned table columns) rather than duplicating and degrading the flow.

### D6 — **Medium**: `AssetsPage` KPIs and `Sidebar` Net Worth card go stale on mutations (`useDashboard` / `useProfile` not shared)
- **Location:** `frontend/src/components/layout/Sidebar.jsx:150`, `frontend/src/pages/AssetsPage.jsx:55-56,102,116`, `frontend/src/hooks/useDashboard.js`
- **Evidence:** Every consumer of `useDashboard()` holds independent component state. `AssetsPage` reloads only `useProfile()` after adding/editing/deleting an asset (`lines 102, 116`), leaving its own KPI cards (`Physical assets`, `Liabilities`, `Coverage` sourced from `summary`) stale until full reload. Similarly, mutating entries or taking a snapshot on any page never updates `Sidebar`'s net-worth mini card.
- **Expected vs Actual:** Dashboard summary and profile state should be shared or invalidated across mutations so `Sidebar` and `AssetsPage` KPIs stay accurate.

### D7 — **Medium**: `AssetsPage` mixes currencies in appreciation and home-equity calculations
- **Location:** `frontend/src/pages/AssetsPage.jsx:126,155,167`
- **Evidence:** `renderAppreciation(assetValue(asset), asset.acquisitionCost ?? 0)` subtracts `acquisitionCost` (entry currency) from `currentValueINR` (`assetValue`), and `homeEquity` uses `homeLoan?.outstandingAmount` without INR normalization.
- **Expected vs Actual:** Currency-consistent comparison or INR-normalized values.

### D8 — **Medium**: Interactive touch targets < 44×44 px on mobile/touch (`design.md` §1/§9.1/§14)
- **Location:** `frontend/src/App.css:478-479,1194-1202,1513-1514,1549-1550,2382,2424,2605-2606`
- **Evidence:** Live DOM measurements at 375px & 1440px: `.modal-close` = `23 px` height; `.navbar-action-btn` (Profile) & `.theme-toggle-btn` = `40 × 40 px`; `.sidebar-theme-btn` = `32 × 32 px`; `.segmented__option` & `.filter-chip` = `32 px` min-height; `.tooltip__trigger` = `18 × 18 px`.
- **Expected vs Actual:** Touch targets must be ≥ 44 × 44 px on touch/mobile (`<768 px`) and modals must provide a 44×44 close hit area.

### D9 — **Medium**: Missing route-level `ErrorBoundary` and `session_expired` 401 redirect contract
- **Location:** `frontend/src/main.jsx:17-26`, `frontend/src/App.jsx:34-61`, `frontend/src/services/api.js:92`, `frontend/src/pages/LoginPage.jsx:9-14,63`
- **Evidence:** No `ErrorBoundary` exists anywhere in `frontend/src` (`design.md` §11.11). On 401, `api.js:92` calls `window.location.assign('/login')` without `?error=session_expired`, and `LoginPage.jsx` `ERROR_MESSAGES` lacks `session_expired`. Also `LoginPage.jsx:63` ignores `location.state?.from`.
- **Expected vs Actual:** Wrap routes in an `ErrorBoundary` ("Something went wrong" + Retry + Go home), redirect 401s to `/login?error=session_expired`, and render a clear message on `LoginPage`.

### D10 — **Medium**: `CasDropZone` leaks upload timers on close/unmount and reads wrong backend error field + raw `rgba`
- **Location:** `frontend/src/components/common/CasDropZone.jsx:109-133,152-154,217-218,273`
- **Evidence:** `ticker` (`setInterval`) and `parsingTimer` (`setTimeout`) are only cleared inside `try`/`catch`, not in `handleClose` or a cleanup `useEffect`. Error handling reads `e.response?.data?.message`, whereas `GlobalExceptionHandler.java` returns `{ error: "..." }`. Inline styles also hardcode `rgba(16,185,129,...)` and `rgba(251,146,60,...)`.
- **Expected vs Actual:** Clear timers on close/unmount, read `e.response?.data?.error || e.response?.data?.message`, and use semantic tokens.

### D11 — **Low**: `SettingsPage` lacks dirty tracking / Cancel and has broken `Field htmlFor`; `ProfilePage` mixes raw `<input>` and doesn't clear error on input
- **Location:** `frontend/src/pages/SettingsPage.jsx:129-200,320-324,337`, `frontend/src/pages/ProfilePage.jsx:123-151`
- **Evidence:** `SettingsPage` enables `Save settings` even when unchanged and provides no Cancel/Reset; `<Field label="Theme" htmlFor="settings-theme">` targets a nonexistent `id` because `SegmentedControl` does not forward `id`. `ProfilePage` uses raw `<input>` for First/Last name instead of `<Input>` and keeps `validationError` visible while typing until Save is clicked again.

### D12 — **Low**: Shell polish — duplicate page headers, redundant theme buttons, missing snapshot toast/error feedback, tablet net-worth wrap, and `HoldingGroup` state reset
- **Location:** `frontend/src/pages/ProfilePage.jsx:74-79`, `frontend/src/pages/SettingsPage.jsx:214-219`, `frontend/src/components/layout/Sidebar.jsx:218-228`, `frontend/src/App.css:1636-1639`, `frontend/src/hooks/useSnapshots.js:33-43`, `frontend/src/components/domain/HoldingGroup.jsx:45-47`
- **Evidence:** `Navbar` renders page title + subtitle while `ProfilePage`/`SettingsPage` render a second `.page-header` below it; `Sidebar` and `Navbar` render two theme toggles on desktop; at `768px`, `.sidebar-networth-value` wraps `₹1.49` / `Cr` onto two lines and `Sidebar` footer omits FIRE tier (`design.md` §8.1); `useSnapshots.takeSnapshot` catches errors without surfacing a toast and never shows `"Snapshot saved · <date>"` (`design.md` §8.3); `HoldingGroup` resets user-expanded state whenever `defaultOpen` changes.

---

## 3. Prioritised Top-5 Most Important Fixes

1. **Fix `useTheme` + `SettingsPage` Theme & Reduced-Motion Persistence (`D1`, `D2`)**: Store `'light' | 'dark' | 'system'` cleanly in `useTheme` (or avoid `localStorage.setItem` when `system` is selected) so `SettingsPage`, `Navbar`, `Sidebar`, and `More` sheet stay synchronized; move `nw-reduced-motion` initialization and CSS rule to `main.jsx` + `App.css`.
2. **Fix Budget Frequency & `/mo` Income Math (`D3`)**: Either implement `HALF_YEARLY`, `BI_WEEKLY`, `WEEKLY` on the backend (`CalculationService` + `ProfileService`) or restrict `IncomeFormModal`/`ExpenseFormModal` to `MONTHLY | QUARTERLY | YEARLY`, and divide `YEARLY`/`QUARTERLY` income rows by 12 / 3 in `BudgetPage` `/mo` view.
3. **Refactor `TransactionHistoryModal` onto `<Modal>` + Semantic Tokens (`D4`)**: Replace raw overlay/close button with `<Modal>` (fixing focus trap, Esc, scroll lock, and `aria-label="Close"`), replace hardcoded hex/rgba & undefined `--color-primary` with `<FilterChip>` and semantic tokens, and clean up `CasDropZone` timer leaks/error key/`rgba` (`D10`).
4. **Wire `CreateMcpKeyModal` & `McpKeyRow` into `SettingsPage` (`D5`)**: Remove the inferior inline MCP modal in `SettingsPage.jsx` and adopt the shared `CreateMcpKeyModal` (preserving scope selection, `DatePicker` expiry, and copy-failure alert) and `lastUsedAt` support.
5. **Share `useDashboard` / `useProfile` State & Enforce 44px Touch Targets (`D6`, `D8`, `D9`)**: Share dashboard/profile state (or emit invalidation) so `Sidebar` and `AssetsPage` KPIs update immediately after mutations; increase `.modal-close`, mobile `.navbar-action-btn`/`.theme-toggle-btn`, and mobile `.filter-chip`/`.segmented__option` to ≥ 44×44 px; add an `ErrorBoundary` and `session_expired` handling on `/login`.
