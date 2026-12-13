# FIRE Savings Pace & Formula Alignment — Implementation Plan

> **Status:** ✅ **Implemented & E2E verified** (2026-12-13): Coast-aware TVM alignment across `yearsToFire` and
> `fireRequiredMonthlySavings`, inclusion of `totalMonthlyEmi` in cash-flow savings & Emergency
> Fund/Runway (kept out of perpetual `25×` FIRE), consistent `NEED` + `includeInRunway`
> filtering, `annualMultiplier` fix, OpenAPI + `DashboardSummary` contract updates, prominent
> `FireSavingsPaceCard` on `DashboardPage`, unit tests, living docs sync, and
> Docker/browser E2E verification.
>
> **Follow-up (2026-12-14):** per user-testing feedback, `FireSavingsPaceCard` was refactored from
> the full-width panel into a compact `.metric-card.fire-pace-kpi` card in **slot 1** of the
> `.dashboard-kpis` grid — showing **Current vs Needed monthly savings** + status badge + compact
> comparison bars — and the standalone `Monthly net savings` KPI card was removed.

## 1. Goal Description

1. **Prominent Current vs. Required Net Savings for FIRE on Dashboard (`/`)**: Show the user's current monthly net savings side-by-side against the monthly net savings required to reach their FIRE target (`25 × annual non-SAVINGS FIRE expenses`) by their configured retirement age, preserving the `Obsidian Precision` (dark) and `Daylight Wealth` (light) look and feel.
2. **Align `computeYearsToFire` with Coast-aware TVM**: Update `computeYearsToFire` to compound existing `netWorth` at `realMonthly` and project using `currentMonthlyNetSavings = savingsPA / 12`, guaranteeing mathematical symmetry so `yearsToFire`, `yearsToRetirement`, and `fireRequiredMonthlySavings` never contradict each other (e.g., `current == required ⇔ yearsToFire == yearsToRetirement`; Coast FIRE with `₹0` monthly savings still produces a finite `yearsToFire`).
3. **Include `totalMonthlyEmi` in Cash-Flow Savings & Emergency Runway**: Because Liabilities are the sole source of truth for loan EMIs (not duplicated as Expense rows), include `totalMonthlyEmi` in `expensePA` (reducing `savingsPA` and `savingsRate`) and in `monthlyExpenses` (raising `emergencyFundTarget` and tightening `runwayMonths`/`runwayYears`), while **excluding finite loan EMIs from perpetual `25×` `fireAmount`** (since loan principal is already deducted from `netWorth`).
4. **Unify `emergencyFundTarget` & `runwayMonths` Filtering + Fix `annualMultiplier`**: Filter `monthlyExpenses` consistently to `"NEED".equals(category) && (includeInRunway == null || includeInRunway)` + `totalMonthlyEmi`, and fix `annualMultiplier` in `frontend/src/utils/formatCurrency.js` (reused by `BudgetPage.jsx`).

> [!IMPORTANT]
> **Coast-aware TVM behavior on the canonical demo dataset (`Aarav Mehta`):**
> With `netWorth = ₹1,48,60,000`, `fireAmount = ₹3,00,00,000`, `retirementAge = 52` (`18` years remaining), `expectedReturnRate = 12%`, and `inflationRate = 6%` (`realAnnual ≈ 5.66%`), existing net worth compounds to `~₹4.00 Cr` by age 52—exceeding the `₹3.00 Cr` FIRE target.
> Consequently, on the default sample dataset `fireRequiredMonthlySavings` evaluates to `₹0` (**Coast FIRE achieved**). With `totalMonthlyEmi = ₹32,000` included in cash-flow spending (`₹1,17,800 NEED + ₹49,700 WANT + ₹32,000 EMI = ₹1,99,500/mo`), `currentMonthlyNetSavings` is `₹1,10,500/mo` (`35.6%` savings rate), `emergencyFundTarget` is `6 × ₹1,49,800 = ₹8,98,800` (`runway ≈ 57.0 mo / 4.8 yrs`), and Coast-aware `yearsToFire` is `~5.4 yrs`. Lowering `retirementAge` (e.g., to `42`) produces a positive `fireRequiredMonthlySavings`.

---

## 2. Architecture & Unified Formula Contract

```mermaid
flowchart LR
    Profile["FinancialProfileDocument<br/>(incomes, expenses, investments, assets, liabilities)"] --> Calc["CalculationService.calculate()"]
    Settings["UserSettingsDocument<br/>(dateOfBirth, retirementAge, expectedReturnRate, inflationRate)"] --> Calc
    Calc -->|"Cash flow:<br/>expensePA = non-SAVINGS + 12×EMI<br/>savingsPA = incomePA − expensePA"| Summary["DashboardSummary"]
    Calc -->|"Essential Runway:<br/>monthlyExpenses = NEED(includeInRunway) + EMI<br/>emergencyTarget = 6 × monthlyExpenses<br/>runwayMonths = liquidAssets ÷ monthlyExpenses"| Summary
    Calc -->|"FIRE (Coast-aware TVM):<br/>fireAmount = 25 × FIRE-eligible non-SAVINGS<br/>computeYearsToFire(netWorth, currentMonthlyNetSavings)<br/>computeRequiredMonthlySavingsForFire(netWorth, retirementMonthsLeft)"| Summary
    Summary -->|"GET /api/dashboard/summary"| Dash["DashboardPage & BudgetPage"]
    Dash --> PaceCard["FireSavingsPaceCard<br/>(KPI slot 1: Current vs Needed monthly savings<br/>+ compact comparison bars + status badge)"]
```

### Mathematical Consistency Proof (Coast-Aware TVM)

Let $W_0 = \text{netWorth}$, $F = \text{fireAmount}$, $PMT = \text{currentMonthlyNetSavings} = \text{savingsPA}/12$, $N = \text{retirementMonthsLeft}$, and $r = (1 + \frac{1 + r_{\text{nom}}}{1 + i} - 1)^{1/12} - 1$:

$$W_0(1+r)^n + PMT \cdot \frac{(1+r)^n - 1}{r} = F$$

- **Solving for $PMT_{\text{req}}$ (`fireRequiredMonthlySavings`)** at $n = N$:
  - If $F \le 0$: `null` (no FIRE expenses configured).
  - If $W_0 \ge F$: `0.0` (FIRE already achieved).
  - If $N == \text{null}$ or $N \le 0$: `null` (DOB missing or retirement age passed).
  - Let $\text{remainingGap} = F - W_0(1+r)^N$. If $\text{remainingGap} \le 0$: `0.0` (**Coast FIRE achieved**).
  - Otherwise $PMT_{\text{req}} = \frac{\text{remainingGap} \cdot r}{(1+r)^N - 1}$ (or $\frac{\text{remainingGap}}{N}$ when $|r| < 10^{-12}$).
- **Solving for $n$ (`yearsToFire = n / 12`)** with $PMT = \text{savingsPA} / 12$:
  - If $F \le 0$: `null`.
  - If $W_0 \ge F$: `0.0`.
  - If $|r| < 10^{-12}$: $n = (F - W_0) / PMT$ when $PMT > 0$, else `null`.
  - General $r \neq 0$:
    $$(1+r)^n = \frac{F \cdot r + PMT}{W_0 \cdot r + PMT}$$
    Valid iff both numerator and denominator $> 0$ and the ratio moves toward $F$ (`ratio > 1` for $r > 0$; `0 < ratio < 1` for $r < 0$). Then `yearsToFire = (ln(ratio) / ln(1 + r)) / 12.0`.
- **Invariant**: Whenever $PMT > PMT_{\text{req}}$, `yearsToFire < yearsToRetirement`; whenever $PMT == PMT_{\text{req}}$, `yearsToFire == yearsToRetirement`; whenever $PMT_{\text{req}} == 0$ (Coast FIRE) and $PMT \ge 0$, `yearsToFire` is always finite and $\le \text{yearsToRetirement}$.

---

## 3. Proposed Changes

### 3.0 Git Branch Isolation (per `AGENTS.md`)

Before modifying any tracked files, create a dedicated feature branch from `master`:

```powershell
git checkout -b feature/fire-savings-pace
```

---

### 3.1 OpenAPI Contract & Backend Calculation Engine

Update `backend/api/networth-api.yaml` first (contract-first per `AGENTS.md`), then update `DashboardSummary.java`, `CalculationService.java`, and `SampleDatasetFactory.java`. No MongoDB collections or `ERD.md` entities change because `DashboardSummary` is computed live on every request.

#### [MODIFY] [networth-api.yaml](../../backend/api/networth-api.yaml)

1. Add `fireRequiredMonthlySavings` and `fireMonthlySavingsSurplus` to `components.schemas.DashboardSummary.properties`:
```yaml
        fireRequiredMonthlySavings:
          type: number
          format: double
          nullable: true
          description: >-
            Monthly net savings required to reach fireAmount by retirementAge,
            assuming current netWorth compounds at the configured real rate of
            return. Returns 0 when FIRE or Coast FIRE is already achieved; null
            when DOB is unset, fireAmount <= 0, or retirement age has passed with
            netWorth < fireAmount.
          example: 45000
        fireMonthlySavingsSurplus:
          type: number
          format: double
          nullable: true
          description: >-
            Current monthly net savings (savingsPA / 12) minus
            fireRequiredMonthlySavings. Positive = ahead of FIRE pace; negative =
            monthly shortfall. Null when fireRequiredMonthlySavings is null.
          example: 65500
```
2. Align existing `DashboardSummary` property types/descriptions with `CalculationService`:
   - `expensePA`: *"Annual non-savings expenses (NEED + WANT) plus annual liability EMIs (`totalMonthlyEmi × 12`)"*.
   - `savingsPA`: *"Annual income minus `expensePA` (i.e., after NEED, WANT, and loan EMIs)"*.
   - `monthlyExpenses`: *"Monthly essential NEED expenses included in runway plus `totalMonthlyEmi`"*.
   - `emergencyFundTarget`: *"`monthlyExpenses × 6` (six months of essential NEED expenses and loan EMIs)"*.
   - `runwayMonths`: change `type: integer` → `type: number, format: double` and description to *"`liquidAssets / monthlyExpenses` — months liquid assets cover essential NEED expenses and loan EMIs"*.
   - `fireDiff`: *"`max(0, fireAmount - netWorth)` (how much more you need)"*.
   - `yearsToFire`: *"Estimated years to reach `fireAmount` using Coast-aware TVM from current `netWorth` and current monthly net savings (`savingsPA / 12`). Null when unreachable or inputs missing."*

#### [MODIFY] [DashboardSummary.java](../../backend/src/main/java/com/networth/model/DashboardSummary.java)

Add `fireRequiredMonthlySavings` and `fireMonthlySavingsSurplus` under `// ── F.I.R.E.`:

```java
  // ── F.I.R.E. ──────────────────────────────────────────────────────────
  double fireAmount; // 25 × annual non-savings expenses (excl. finite EMIs)
  double fireDiff; // max(0, fireAmount - netWorth)
  double fireProgress; // 0–100 %
  Double yearsToFire; // null if cannot be computed / unreachable
  Double fireRequiredMonthlySavings; // null if uncomputable; 0 if FIRE / Coast FIRE reached
  Double fireMonthlySavingsSurplus; // (savingsPA / 12) - fireRequiredMonthlySavings; null if uncomputable
```

#### [MODIFY] [CalculationService.java](../../backend/src/main/java/com/networth/service/CalculationService.java)

1. Compute `totalMonthlyEmi` before Income & Savings and Emergency Fund/Runway:
```java
    // ── Monthly EMI ───────────────────────────────────────────────────
    final double totalMonthlyEmi = sum(profile.getLiabilities(), l -> nvl(l.getEmi()));
    final double totalAnnualEmi = totalMonthlyEmi * 12.0;
```
2. Include `totalAnnualEmi` in `expensePerAnnum` (keeping finite EMIs out of `fireAmount`):
```java
    final double nonSavingsExpensePerAnnum =
        profile.getExpenses().stream()
            .filter(e -> !"SAVINGS".equals(e.getCategory()))
            .mapToDouble(e -> nvl(e.getAnnualAmountINR()))
            .sum();
    final double expensePerAnnum = nonSavingsExpensePerAnnum + totalAnnualEmi;
    final double savingsPerAnnum = incomePerAnnum - expensePerAnnum;
    final double currentMonthlyNetSavings = savingsPerAnnum / 12.0;
```
3. Unify `monthlyExpenses` (`emergencyFundTarget` + `runwayMonths`) to essential `NEED` expenses (`includeInRunway != false`) + `totalMonthlyEmi`:
```java
    // ── 7.6 & 7.7  Emergency Fund & Runway (NEED with includeInRunway + EMIs) ──
    double monthlyNeedRunwayExpenses =
        profile.getExpenses().stream()
            .filter(
                e ->
                    "NEED".equals(e.getCategory())
                        && (e.getIncludeInRunway() == null || e.getIncludeInRunway()))
            .mapToDouble(e -> nvl(e.getMonthlyAmountINR()))
            .sum();
    double monthlyExpenses = monthlyNeedRunwayExpenses + totalMonthlyEmi;
    double emergencyFundTarget = monthlyExpenses * 6.0;
    final double emergencySurplus = liquidAssets - emergencyFundTarget;

    double runwayMonths = monthlyExpenses > 0 ? liquidAssets / monthlyExpenses : 0.0;
    final double runwayYears = runwayMonths / 12.0;
```
4. Align `computeYearsToFire` with Coast-aware TVM and add `computeRequiredMonthlySavingsForFire`:
```java
    final Double yearsToFire =
        computeYearsToFire(
            fireAmount, netWorth, currentMonthlyNetSavings, expectedReturn, inflation);
    final Double fireRequiredMonthlySavings =
        computeRequiredMonthlySavingsForFire(
            fireAmount, netWorth, retirementMonthsLeft, expectedReturn, inflation);
    final Double fireMonthlySavingsSurplus =
        fireRequiredMonthlySavings != null
            ? currentMonthlyNetSavings - fireRequiredMonthlySavings
            : null;
```
With `computeYearsToFire(double fireAmount, double netWorth, double monthlyPmt, double annualReturn, double annualInflation)` implementing the Coast-aware algebraic TVM solution above, and `computeRequiredMonthlySavingsForFire(...)` solving for the required monthly PMT.

#### [MODIFY] [SampleDatasetFactory.java](../../backend/src/main/java/com/networth/init/SampleDatasetFactory.java)

Keep `buildSnapshots(...)` aligned with the computed summary for the latest canonical snapshot (line 68 invariant: *"the latest snapshot exactly matches the computed summary"*):
- Update snapshot `savingsRate` from `46.0` to `35.6` (matching `₹1,10,500 / ₹3,10,000` after `₹32,000` EMI deduction).
- Update snapshot `runwayMonths` from `liquid / 117800` to `liquid / 149800` (matching `₹1,17,800 NEED + ₹32,000 EMI`).

#### [NEW] [CalculationServiceTest.java](../../backend/src/test/java/com/networth/service/CalculationServiceTest.java)

High-signal unit tests covering:
- **Coast-aware `yearsToFire` & `fireRequiredMonthlySavings` symmetry**:
  - When `currentMonthlyNetSavings == fireRequiredMonthlySavings`, `yearsToFire` matches `yearsToRetirement`.
  - Coast FIRE achieved (`netWorth < fireAmount`, `netWorth*(1+r)^N >= fireAmount`): `fireRequiredMonthlySavings == 0.0`, and `yearsToFire` is finite even when `monthlyPmt == 0.0`!
  - FIRE already achieved (`netWorth >= fireAmount`, `fireAmount > 0`): both `yearsToFire == 0.0` and `fireRequiredMonthlySavings == 0.0`.
  - Shortfall, surplus, negative `monthlyPmt` / negative `netWorth`, zero real return (`expectedReturn == inflation`), negative real return (`inflation > expectedReturn`), and uncomputable `null` cases (`fireAmount <= 0`, missing DOB, past retirement age).
- **EMI & Runway/Emergency Fund consistency**:
  - `totalMonthlyEmi` reduces `savingsPA` and `savingsRate`, raises `monthlyExpenses`, `emergencyFundTarget` (`6 ×`), and lowers `runwayMonths`, while **not** inflating `fireAmount` (`25 ×`).
  - `WANT` and `SAVINGS` expenses with `includeInRunway = true` are excluded from `emergencyFundTarget` and `runwayMonths`; `NEED` expenses with `includeInRunway = false` are excluded from both.

---

### 3.2 Frontend Fixes, Domain Component & Dashboard/Budget Integration

Preserve the exact visual grammar of `DashboardPage` and `BudgetPage` (`docs/design.md` §§3–5, §9–12):
- Semantic tokens only (`--color-surface-card`, `--color-surface-elevated`, `--color-border`, `--color-positive`, `--color-positive-soft`, `--color-negative`, `--color-negative-soft`, `--color-info`, `--color-text-*`). Zero raw hex values.
- `Space Grotesk` display/headline typography, `Plus Jakarta Sans` body text, `JetBrains Mono` with `font-variant-numeric: tabular-nums`.
- Accessible status indicators (`↑`, `↓`, `✓`), keyboard-focusable tooltips, `role="img"` summary labels, `≥ 44px` touch targets on mobile.

#### [MODIFY] [formatCurrency.js](../../frontend/src/utils/formatCurrency.js)

Fix `annualMultiplier(frequency)` to support all six backend frequencies (`YEARLY: 1`, `HALF_YEARLY: 2`, `QUARTERLY: 4`, `MONTHLY: 12`, `BI_WEEKLY: 26`, `WEEKLY: 52`).

#### [MODIFY] [metricLabels.js](../../frontend/src/utils/metricLabels.js)

1. Add `fireRequiredMonthlySavings` and `fireSavingsPace` dictionary entries.
2. Update existing hints for `savingsPA`, `monthlyExpenses`, `savingsRate`, `runway`, `emergencyFund`, `emergencyFundTarget`, and `yearsToFire` so every tooltip reflects EMI inclusion, unified `NEED + includeInRunway + EMI` filtering, and Coast-aware TVM.

#### [NEW] [FireSavingsPaceCard.jsx](../../frontend/src/components/domain/FireSavingsPaceCard.jsx)

Compact `.metric-card.fire-pace-kpi` card occupying slot 1 of the four-column `.dashboard-kpis` grid
(replacing the standalone full-width panel and the `Monthly net savings` KPI; user-testing edit 2026-12-14):
1. **Header** (`.metric-card__head`): `.metric-card__label` `"FIRE savings pace"` + `<Tooltip />` +
   status badge (`.metric-card__delta` tone: `✓ FIRE achieved`, `✓ Coast FIRE · ₹0/mo needed`,
   `✓ On pace · ₹0/mo needed`, `↑ Ahead by ₹X/mo`, `↓ Short by ₹X/mo`, `↓ Exceeds income by ₹X/mo`,
   or `Setup needed`; wrapping allowed on narrow widths).
2. **2-column Current vs Needed strip** (`.fire-pace-kpi__pair`):
   - **Current / mo**: `{formatINR(currentMonthlySavings)}/mo` (`--color-negative` if `< 0`).
   - **Needed / mo**: `{required != null ? formatINR(required) + '/mo' : '—'}`.
3. **Compact Dual Comparison Bars** (when `required != null`, 6px tracks, scaled to
   `Math.max(Math.max(0, currentMonthlySavings), required)`, width clamped ≥ 0):
   - Bar 1: `Current` (`--color-positive` if on pace else `--color-negative`).
   - Bar 2: `Needed` (`--color-info`).
   - Meta caption: `Savings rate {savingsRate.toFixed(1)}% · {requiredCaption}` (`Coast FIRE` /
     `Retire at N (X yrs)`).
4. **Missing-Input Guidance**: concise note + action button (≥ 44px touch target) to `/settings`
   (missing DOB or past retirement age) or `/budget` (`fireAmount <= 0`).

#### [MODIFY] [index.js](../../frontend/src/components/domain/index.js) & [index.js](../../frontend/src/components/index.js)

Export `FireSavingsPaceCard` from both component barrels.

#### [MODIFY] [domain.css](../../frontend/src/components/domain/domain.css)

Add `.fire-pace-kpi__*` styles matching `.metric-card` tokens (semantic tokens only, including `prefers-reduced-motion`).

#### [MODIFY] [DashboardPage.jsx](../../frontend/src/pages/DashboardPage.jsx)

1. Render `<FireSavingsPaceCard />` as the **first** item inside `.dashboard-kpis` (slot 1) instead of
   between `.dashboard-top` and `.dashboard-kpis`.
2. Remove the `"Monthly net savings"` `MetricCard` and its FIRE pace delta block — the compact card
   now shows Current vs Needed monthly savings, savings rate, and the status badge itself.
3. Update `FireGauge` footnote (`"Liquid assets cover X months of essential NEED expenses and loan EMIs."`) and `Emergency fund` panel note (`"Target is six months of essential NEED expenses and loan EMIs."`).
4. Update `DashboardSkeleton` to match the 4-card `.dashboard-kpis` grid (drop the extra full-width
   skeleton panel).

#### [MODIFY] [BudgetPage.jsx](../../frontend/src/pages/BudgetPage.jsx) & [BudgetPage.css](../../frontend/src/pages/BudgetPage.css)

1. Reuse `annualMultiplier` from `../utils/formatCurrency` (removing the duplicate `annualIncomeMultiplier`).
2. Update `Net savings` and `Emergency runway` card `deltaText` and `hint` copy to reflect `NEED + WANT + EMIs` and `NEED + EMIs`.
3. In `Gross-income allocation`, include `Liability EMIs` (`totalMonthlyEmi * (period === 'mo' ? 1 : 12)`) when `totalMonthlyEmi > 0` with `.budget-bar__seg--emi { background: var(--color-negative); }` so `BudgetPage`'s allocation bar and `Net savings` reconcile cleanly.

---

### 3.3 Living Documentation Synchronization

Per `AGENTS.md`, keep `docs/` synchronized with the implementation:

#### [MODIFY] [requirements.md](../requirements.md)
Update `CALC-2` and `CALC-3` to document EMI inclusion in cash-flow savings/runway, consistent `NEED` + `includeInRunway` filtering, Coast-aware `yearsToFire`, and current vs. required monthly net savings for FIRE.

#### [MODIFY] [architecture.md](../architecture.md)
Update Section 4.4 (`CalculationService`) with the Coast-aware TVM formulas (`yearsToFire`, `fireRequiredMonthlySavings`, `fireMonthlySavingsSurplus`), EMI inclusion in `expensePA`/`savingsPA`/`monthlyExpenses`, and exclusion of finite EMIs from `25×` `fireAmount`.

#### [MODIFY] [design.md](../design.md)
- §10 Metric Dictionary: add `fireRequiredMonthlySavings` and `fireMonthlySavingsSurplus`; align `monthlyExpenses`, `runway`, and `emergencyFundTarget` descriptions.
- §11.3 Dashboard & §11.6 Budget specs: document the `FIRE savings pace` KPI card in slot 1 of `.dashboard-kpis` (Current vs Needed monthly savings + status badge) and EMI line in `Gross-income allocation`.
- §16 Canonical Sample Dataset: fix existing drift (`₹1,12,00,000` investments) and update numbers to match the aligned formulas (`Monthly net savings: ₹1,10,500`, `Savings rate: 35.6%`, `Emergency target: ₹8,98,800`, `Runway: 57.0 months → 4.8 yrs`, `Years to FIRE: ~5.4`, `Required for FIRE: ₹0/mo (Coast FIRE)`).

#### [MODIFY] [TODO.md](../TODO.md) & [README.md](../README.md)
- Add this plan to `docs/README.md` (`Plans & archives`) and track/complete the milestone in `docs/TODO.md`.
- Note: `docs/ERD.md` requires no changes (no MongoDB collection or document schema changes).

---

## 4. Verification Plan

### Automated Tests

1. **Backend Checkstyle, OpenAPI model generation, compile, and full test suite** (run from `D:\git\networth\backend`):
   ```powershell
   mvn clean compile checkstyle:check test
   ```
   Confirm `CalculationServiceTest` and all existing backend tests pass with 0 Checkstyle violations.
2. **Frontend lint, formatting, and production build** (run from `D:\git\networth\frontend`):
   ```powershell
   npm run lint; if ($LASTEXITCODE -eq 0) { npx prettier --check . }; if ($LASTEXITCODE -eq 0) { npm run build }
   ```
3. **Refresh Trail graph** (after edits):
   ```powershell
   trail build
   ```

### Manual & End-to-End Verification

1. **Start local stack via Docker Compose** (from `D:\git\networth`):
   ```powershell
   docker compose up -d --build
   ```
   Wait for backend (`:6060/api/health`) and frontend (`:5050`) to be healthy.
2. **API Contract Check**:
   - Inspect `GET /api/dashboard/summary` response in dev/demo mode and verify `fireRequiredMonthlySavings`, `fireMonthlySavingsSurplus`, Coast-aware `yearsToFire`, EMI-inclusive `savingsPA`/`monthlyExpenses`/`emergencyFundTarget`/`runwayMonths`, and `25×` `fireAmount` (EMIs excluded).
3. **Browser E2E & Visual Verification** (via Orca embedded browser / Playwright at desktop `1440px`, tablet `768px`, and mobile `375px` in both **Dark** and **Light** themes):
   - **Coast FIRE case (default canonical demo/dev dataset)**: verify the `FIRE savings pace` KPI card (slot 1) shows `₹1.11 L/mo` (`₹1,10,500/mo`) Current vs `₹0/mo` Needed, `✓ Coast FIRE · ₹0/mo needed` badge, and finite `yearsToFire` (`~5.4 yrs`).
   - **Positive required & ahead/shortfall cases**: via Settings / Budget UI, temporarily adjust `retirementAge` (e.g., to `38` or `40`) and/or add an expense so `required > 0`; verify both **Ahead** (green) and **Shortfall** (coral/red) badges, comparison bars, and `yearsToFire` vs `yearsToRetirement` consistency.
   - **Budget reconciliation & Emergency Fund check**: verify `BudgetPage` `Net savings` matches the card's `Current / mo`, `Liability EMIs` appears in `Gross-income allocation`, and adding a `WANT` or `SAVINGS` expense does **not** alter `emergencyFundTarget` or `runwayMonths`.
   - **Missing DOB / missing expenses case**: verify graceful `—` state and actionable Settings/Budget link without layout breakage or console errors.
   - **Responsive & Accessibility**: confirm no horizontal overflow at `375px` / `768px` / `1440px`, keyboard focus reaches tooltips and action buttons, and light/dark themes both use semantic tokens cleanly.
