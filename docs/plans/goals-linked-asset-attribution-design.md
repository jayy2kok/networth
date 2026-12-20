# Goals Linked Asset Attribution & Auto-Assign Design

**Status:** Approved design (2026-12-20) — extending Issue #34 Goals module.

## 1. Understanding Summary

- **What is being built**: Linked asset attribution (percentage split across `investments[]` and `assets[]`) plus maturity-ordered **Auto-assign** waterfall across Goals (`FinancialProfileDocument`, `CalculationService`, `/goals` UI + modal, Dashboard card, and `mcp-server` `getFinancialGoals`).
- **Two-pass deterministic allocation**:
  1. **Manual links (locked first)**: Goals can pin specific `investments[]` or `assets[]` with a percentage split (`0 < allocationPct <= 100`, total manual `%` per source asset capped at `100%` across all goals).
  2. **Auto-assign waterfall (ON by default, profile-level toggle)**: Remaining unallocated `investments[]` (excluding physical `assets[]` unless manually linked) are allocated **liquidity-first** into goals sorted by **nearest `targetDate` first**, capping each goal at its remaining `targetAmountInr`.
- **Effective `currentValue` & fallback**: When Auto-assign is ON or a goal has manual links, effective `currentValueInr = manualAllocatedInr + autoAllocatedInr` drives `fundedPct`, `requiredMonthlyContribution`, `status`, and `projectedCompletion`. When Auto-assign is OFF and a goal has no manual links, it falls back to `GoalEntry.currentValue` (`currentValueInr`).
- **Sync & deletion safety**: `ZerodhaService.doSync` preserves stable `InvestmentEntry.id`s across re-syncs; deleting an investment or asset removes orphaned `GoalAllocation` entries cleanly.
- **Explicit non-goals**: Tax-lot/exit-load modeling, per-goal expected return overrides, recurring contribution reminders, goal vision photos, and MCP write tools (`save_goal`/`update_goal`).

## 2. Non-Functional Requirements & Assumptions

- **Performance**: Pure in-memory single-pass computation (`O(goals × holdings)`), zero extra DB queries or external API calls.
- **Scale**: Single-owner self-hosted deployment within `FinancialProfileDocument`.
- **Security**: All mutations JWT-protected, owner-scoped, and demo-mode-compatible; `mcp-server` remains strictly read-only.
- **Reliability**: Deterministic tie-breaking and parity between `CalculationService` and `PortfolioReadService`.
- **Backward compatibility**: Legacy profiles with `autoAssignGoals == null` default to `true`; goals with `allocations == null` default to `[]`.

## 3. Decision Log

| # | Decision | Alternatives Considered | Why Chosen |
|---|---|---|---|
| D1 | Embedded `allocations[]` on `GoalEntry` + stateless two-pass allocator | Persisted materialized allocation ledger; asset-side `goalAllocations[]` | Eliminates stale allocations on NAV/FX/CAS/Zerodha changes and keeps zero derived values persisted. |
| D2 | Manual links locked first, then Auto-assign spills unallocated `investments[]` by nearest `targetDate` | Pure auto-assign only; auto-spilling physical `assets[]` too | Preserves explicit user pinning while keeping illiquid real estate/vehicles out of auto-spillover. |
| D3 | Liquidity-first waterfall (Tier 1 Liquid/FD → Tier 2 Debt/Bonds → Tier 3 MF/ETF/Equity → Tier 4 Retirals), ON by default | Pro-rata across holdings; toggle OFF by default | Matches personal-finance priority (near-term goals draw liquid cash/FDs before retirals) and works out-of-the-box. |
| D4 | `effectiveCurrentInr = manual + auto`, manual `currentValue` fallback when Auto-assign OFF & no links | Additive (`currentValue + links + auto`); removing `currentValue` | Prevents double-counting while preserving manual-only tracking when Auto-assign is off. |
| D5 | Preserve `InvestmentEntry.id` in `ZerodhaService.doSync` & prune orphaned links on delete | Fresh UUIDs + fuzzy name matching | Keeps `assetId` links stable across brokerage syncs and prevents dangling references. |

## 4. Technical Design

### 4.1 Data Model & OpenAPI (`backend/api/networth-api.yaml`)
- `FinancialProfileDocument`: `@Builder.Default private Boolean autoAssignGoals = true;`
- `GoalEntry`: `@Builder.Default private List<GoalAllocation> allocations = new ArrayList<>();`
  - `GoalAllocation`: `assetType` (`INVESTMENT` | `ASSET`), `assetId` (String), `allocationPct` (Double, `> 0 && <= 100`).
- `PUT /api/profile/goals/settings`: `{ autoAssignGoals: boolean }` → returns updated `FinancialProfileDocument` (`200 OK`).
- `GoalSummaryItem`: adds `manualAllocatedInr`, `autoAllocatedInr`, `effectiveCurrentInr`, `fundingMode` (`MANUAL_LINKS` | `AUTO_ASSIGNED` | `MIXED` | `MANUAL_FALLBACK`), `allocations: GoalAllocationItem[]` (`assetType`, `assetId`, `name`, `allocationMode` (`MANUAL` | `AUTO`), `allocationPct`, `allocatedAmountInr`, `assetCurrentValueInr`).
- `GoalsSummary`: adds `autoAssignGoals`, `unallocatedInvestmentsInr`.

### 4.2 Two-Pass Allocator (`FinancialMath` / `GoalAllocationEngine`)
1. **Pass 1 (Manual Links)**: Resolve each `GoalAllocation` against `investments[]` and `assets[]` (INR values, clamping negative asset balances to `0`). Subtract `assetValueInr × allocationPct / 100` from each investment's remaining pool.
2. **Pass 2 (Auto-Assign Waterfall, if `autoAssignGoals == true`)**:
   - Sort goals by `targetDate` ascending (nulls last), tie-breakers `createdAt` ascending, then `id` ascending.
   - Sort remaining unallocated investments (`remainingInr > 0`) by liquidity tier:
     - **Tier 1**: `categories` contains `LIQUID` OR `investmentType` in `{CASH_EQUIVALENT, FIXED_DEPOSITS}`
     - **Tier 2**: `investmentType` in `{DEBT, BONDS}`
     - **Tier 3**: `MUTUAL_FUND`, `ETF`, `EQUITY`, `METALS`, `CRYPTO`, or other
     - **Tier 4**: `RETIRALS`
     - Tie-breakers within a tier: `remainingInr` descending, then `id` ascending.
   - For each goal: `needInr = max(0, targetAmountInr - manualAllocatedInr)`. Pull slices from Tier 1 → Tier 4 until `needInr == 0`, emitting `AUTO` items (`allocationPct = sliceInr / assetValueInr * 100`).
3. **Derived metrics**: When `autoAssignGoals == true` or `!goal.allocations.isEmpty()`, `effectiveCurrentInr = manualAllocatedInr + autoAllocatedInr` drives `fundedPct`, `status`, `requiredMonthlyContribution`, and `projectedCompletion`. Otherwise `effectiveCurrentInr = goal.currentValueInr` (and `fundedPct` uses raw `currentValue / targetAmount` when in `MANUAL_FALLBACK`).

### 4.3 Validation, Zerodha Sync & Delete Pruning
- `ProfileService`: validate `assetType` in `{INVESTMENT, ASSET}`, `assetId` belongs to user's profile (`400` if unknown), finite `0 < allocationPct <= 100`, no duplicate `(assetType, assetId)` in one goal, and cross-goal total `<= 100.0` (with 1e-6 float epsilon). `deleteInvestment`/`deleteAsset` prune matching `GoalAllocation` entries.
- `ZerodhaService.doSync`: index existing `source=ZERODHA` entries by natural key (`type + ":isin:" + isin`, else `type + ":folio:" + folio + ":" + name`, else `type + ":" + name`) and reuse existing `id` & `createdAt` when matched.
