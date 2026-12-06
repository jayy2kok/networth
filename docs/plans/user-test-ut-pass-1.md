# NetWorth Web App — New-User Usability Report

**Overall new-user rating:** **3.7 / 5** (polished layout, snappy client-side updates, clean empty states, and 0 console errors across all 48 route/theme/viewport checks; held back by data-classification/trust quirks, missing toast feedback on Assets/Liabilities, and mobile/tablet polish gaps).

## First Impression (60 Seconds, `/` at 1440px)
- **What it does:** Immediately clear ("NetWorth · FINANCE TRACKER", "Net worth, FIRE progress & financial overview").
- **Key number:** `₹1,48,60,000` is unmistakable, with `Gross assets ₹1.82 Cr` and `Liabilities ₹33.80 L` directly below.
- **What had to be inferred:**
  1. **Where to start:** No onboarding or add CTA on `/` — adding holdings/assets/liabilities/budget entries requires discovering the left sidebar; `Edit` on FIRE progress jumps directly to `/settings`.
  2. **Why `Years to FIRE` (`7.2 yrs`) differs from `Age 34 · Retire at 52` (`18 yrs`)** — requires hovering the `?` icon to understand projected FIRE vs target retirement age.
  3. **`Snapshot` vs `Last snapshot 6 Dec 2026`** — unclear what clicking `Snapshot` does until clicked, and the subtitle stays `Last snapshot 6 Dec 2026.` even after saving today's (`7 Dec 2026`) snapshot.

## Top 3 Things That Would Confuse a First-Time User
1. **Unverified / Misleading Portfolio & News Classifications:** Mutual-fund FoFs (`Motilal Oswal Nasdaq 100 FoF`, `Navi US Total Market FoF`, `Franklin US Opportunities Feeder`) sit under `Equity`, all three Liquid Funds sit under `Bonds & debt`, `Equity` (`₹26.54 L`) is counted as "Locked" (`23.7%`), and **News Analyzer** matches NIM banking news to an `HDFC Bank Savings Account` (`4.0% of portfolio` with a `HOLD` stock thesis) while another card tells users `"AI analysis is off. Add an API key in Settings to enable it."` even though `/settings` has no AI API key setting (only read-only MCP keys).
2. **Stale/Contradictory `Last snapshot` Subtitle & Over-100% Budget Allocation:** Saving a snapshot shows toast `"Snapshot saved · 7 Dec 2026"` and updates `"As of 7 Dec 2026"`, yet the caption below still reads `"Last snapshot 6 Dec 2026."`; on `/budget`, when expenses exceed income, `Gross-income allocation` displays `Need + Want + Savings/SIP = 102.0%` with no deficit/over-allocation warning.
3. **Form & Feedback Inconsistencies:** Adding or deleting Assets (`/assets`) and Liabilities (`/liabilities`) produces **no toast notification** (unlike Investments, Budget, News, Profile, Settings); double-clicking `Add investment` fires **two** `POST /api/profile/investments` requests and two `"Investment added"` toasts; and entering an invalid currency code (`ZZZ`) silently succeeds as `₹` without validation error.

## Findings Table (Worst First)

| ID | Sev | Route | Viewport / Theme | Steps to Reproduce | Expected vs Actual | Screenshot |
|---|---|---|---|---|---|---|
| F1 | High | `/news`, `/settings` | 1440px / Light & Dark | Open `/news`, scroll to `"TCS wins multi-year cloud transformation deal"`, follow prompt `"Add an API key in Settings to enable it."` -> open `/settings`. | Settings provides an AI/LLM API key field. **Actual:** `/settings` only has `MCP API keys` (read-only client keys); no AI API key input exists anywhere. | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\558cb8d7-9758-4a0f-8d95-16e55a841cd0-screenshot.png` |
| F2 | High | `/investments`, `/news` | All / Both | Compare `/investments` holdings (`HDFC Bank Savings Account` under Cash equivalent, `FoF`s under Equity, `Liquid Fund`s under Bonds & debt) with `/news` Affected holdings. | Savings account isn't treated as equity NIM exposure; Equity/FoFs aren't marked "Locked" vs liquid funds. **Actual:** News Analyzer outputs `"HOLD HDFC Bank 4.0% of portfolio"` for a savings account; Equity `₹26.54 L` equals `Locked ₹26.54 L`. | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\05979b71-fe52-4be3-bfcd-52ea9a67f458-screenshot.png` |
| F3 | Medium | `/investments` | 1440px / Light | Click `+ Add holding`, enter `TEST Bad`, type `ZZZ` in Currency, `100` in Invested/Current, click `Add investment`. | Invalid currency code `ZZZ` is rejected with a validation error. **Actual:** Accepted (`201`) and silently stored as `₹100`. | — |
| F4 | Medium | `/investments` | 1440px / Light | In Add investment modal, fill valid fields and double-click `Add investment` rapidly before React re-renders. | Second click is ignored; single POST and single toast. **Actual:** Fires two `POST /api/profile/investments` (`201`) requests and stacks two `"Investment added"` toasts. | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\0fa81c20-8405-4c04-ad42-b4058fdcd52b-screenshot.png` |
| F5 | Medium | `/assets`, `/liabilities` | 1440px / Light | Add `TEST User Asset` / `TEST User Liability`, then delete both via row `⋯` menu -> Delete. | Toast notification confirms each create/delete (matching Investments/Budget/Profile). **Actual:** Zero toast notifications appear (`Notifications` region stays empty). | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\0f3da858-db8f-4358-aa92-de27e466eb04-screenshot.png` |
| F6 | Medium | `/budget` | 1440px / Light & Dark | Open `/budget` at 1440px (`scrollWidth` = 1449px Light / 1451px Dark); also add expense exceeding unallocated income (`Need 38% + Want 18% + Savings 46%`). | Zero horizontal page overflow; allocation bar caps or flags deficit. **Actual:** Hidden `.tooltip__bubble` on `Emergency runway` extends to `1449px`, causing horizontal scrollbar; allocation percentages sum to `102.0%`. | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\87eb7527-ccd3-43fe-9448-6cdf1c385b45-screenshot.png` |
| F7 | Medium | `/investments` | 768px / Light & Dark | View `/investments` at 768px (`tableParentClientW=635`, `tableScrollW=657`; `filterClientW=630`, `filterScrollW=715`). | All TYPE chips and table action buttons fit or show clear scroll cue. **Actual:** `Cash equivalent` is clipped, `Retirals` (`right=802`) is hidden, and `Edit`/`Delete` buttons clip on the table's right edge. | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\d3db6268-a064-455e-8c8e-c5e9d56f76dc-screenshot.png` |
| F8 | Medium | `/`, `/investments`, `/assets`, `/liabilities`, `/budget` | 375px / Light & Dark | Inspect `?` info buttons (`About ...`) across all KPI/chart cards at 375px (`18×18px`) and `#investments-sort` select at 375px. | Touch targets >= 44×44px; sort `<select>` keeps accessible label at 375px. **Actual:** All `?` buttons are `18×18px` (`10` on `/`, `6` on `/budget`, `4` on `/investments` & `/liabilities`, `3` on `/assets`); `#investments-sort` loses its label (`name: ""`) at 375px. | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\d4c9a93e-cbaf-4813-a623-e9110cccd107-screenshot.png` |
| F9 | Medium | `/`, `/assets`, `/liabilities` | 1440px / Light | Click `Snapshot` on `/` (shows `"Snapshot saved · 7 Dec 2026"`) and inspect `"Last snapshot 6 Dec 2026."`; also view `Coverage 5.4×` on `/assets`. | `"Last snapshot"` clarifies `"Previous snapshot 6 Dec 2026"` or refreshes to 7 Dec; `Coverage` specifies Gross assets ÷ Liabilities. **Actual:** `"Last snapshot 6 Dec 2026."` looks stale after saving; `Coverage 5.4×` sits beside `Physical assets ₹70.40 L` and `Liabilities ₹33.80 L` (`2.08×`). | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\4369e2bf-2f05-42df-b63e-1e03f0aadd64-screenshot.png` |
| F10 | Low | `/investments`, `/assets`, `/liabilities`, `/budget` | 1440px / Light | Open any Add modal and inspect the `Currency` `<input list>` control. | Single dropdown chevron matching `Type`, and clicking opens currency options. **Actual:** Renders two dropdown arrows (`▼` datalist indicator + `⌄` suffix icon) and clicking when populated (`INR`) does not show options. | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\c27f7d2f-4a9e-42cd-a705-abf7114eb799-screenshot.png` |
| F11 | Low | `/settings`, `/profile` | 1440px & 375px / Dark | Switch to Dark theme and view `/settings` (`Date of birth` calendar icon, disabled `Save settings`/`Cancel`) and `/profile` (disabled `Save changes`). | Calendar icon and disabled button labels remain clearly legible in Dark mode. **Actual:** Native date-picker calendar icon stays dark-on-dark, and disabled `Save` buttons show low-contrast dark text on muted green. | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\67449bb9-f19b-468f-af3f-fabf59bf897a-screenshot.png` |
| F12 | Low | `/settings` | 1440px / Light & Dark | Create an MCP key and revoke it (`TEST-usability-key`). | Ability to permanently delete/clear old revoked keys. **Actual:** Revoked keys remain in the list indefinitely with no delete action (4 prior revoked test keys already clutter the list). | `C:\Users\jayra\AppData\Local\Temp\orca-browser-screenshots\67449bb9-f19b-468f-af3f-fabf59bf897a-screenshot.png` |

## One-Line Lists

### Visual / Polish Nits
- `Net worth over time` chart on `/` animates from empty/left-stacked on initial load and goes blank briefly while re-animating after clicking `Snapshot`.
- `Investments` uses inline `Edit` / `Delete` row buttons while `Assets`, `Liabilities`, and `Budget` use `⋯` overflow menus.
- At `768px`, the collapsed sidebar `FIRE TIER` pill (`Builder`) shrinks to tiny ~9px text inside the 56px rail.
- `Budget` KPI row repeats `Savings rate 46.0%` both inside the `Net savings` card badge and as the immediately adjacent `Savings rate` card.

### Copy / Labeling Issues
- `/` Emergency fund footer leaks internal spec ID: `"Target is six months of essential NEED expenses (CALC-2)."`
- `/news` card button is labeled `"Read full article"` (opens the in-app `Article detail` modal), and the modal footer uses the same `"Read full article ↗"` label for the external link.
- Negative number validation in Add investment says `"Enter the invested amount."` instead of `"Enter a non-negative amount."`
- Income entries on `/budget` have no name/note field, so two `OTHER` income sources are indistinguishable except by amount.
- `/assets` modal `Type` dropdown lists both `Jewelry` and `Gold` (while seeded `"Gold jewellery"` is tagged `GOLD`).

### Accessibility (a11y) Issues
- All `?` info tooltip triggers (`About ...`) are `18×18px` at `375px` (well below 44×44px touch target minimum).
- `#investments-sort` `<select>` loses its accessible label (`name: ""`) at `375px` when the `SORT` text is hidden.
- Dark mode `/settings` date-picker icon and disabled primary buttons (`Save settings` / `Save changes`) have poor contrast.
- Passed checks: `0` unlabelled icon-only buttons across all 48 route/viewport checks; visible `2px solid #059669` `:focus-visible` outlines on keyboard Tab; `Escape` and backdrop click close modals cleanly.

### Data Honesty (Anything That Made Me Distrust a Number)
- Sidebar `FIRE TIER` rounds `₹1,48,60,000` to `₹1.49 Cr` while hero shows exact `₹1,48,60,000` and `Gross ₹1.82 Cr − Liabilities ₹33.80 L` (`1.482 Cr` visually if summed from rounded components).
- `/news` attributes `4.0% of portfolio` stock `HOLD` guidance to `HDFC Bank Savings Account` (`Cash equivalent`), and gives conflicting `BUY` (`1–2 years`) and `HOLD` (`3–6 months`) hypotheses for `Reliance Industries` on the same card.
- `/investments` classifies `Motilal Oswal Nasdaq 100 FoF`, `Navi US Total Market FoF`, and `Franklin US Opportunities Feeder` as `Equity` (and treats all `₹26.54 L` of `Equity` as `Locked`), while classifying three Liquid Funds as `Bonds & debt`.
- `/budget` `Gross-income allocation` sums to `102.0%` (`38.0% + 18.0% + 46.0%`) when expenses exceed income, with no deficit callout.
- `/` shows `"Last snapshot 6 Dec 2026."` even immediately after saving a `7 Dec 2026` snapshot.

## Resolution Status (7 Dec 2026)

All findings below were fixed and re-verified live against the local dev stack
(`http://localhost:5050`, Docker backend + MongoDB) in the Orca embedded browser at
1440, 768 and 375 px in both themes where relevant.

| ID | Fix | Live verification |
|---|---|---|
| F1 | AI-off copy no longer points at a non-existent Settings field: card says `AI analysis is off. The news analyzer API key is not configured on the server.`; detail modal says `AI analysis is off — the news analyzer API key is not configured on the server.` The in-app detail button was renamed `View analysis` so the external `Read full article ↗` link keeps its meaning. | `/news` TCS card + detail modal show the server-side copy. |
| F2 | Seeder/data now classify liquid funds, arbitrage and FoFs/feeders as `MUTUAL_FUND`; news weighting skips `CASH_EQUIVALENT`, `FIXED_DEPOSITS`, `DEBT` and `RETIRALS`, so banking news no longer reports a portfolio share for a savings account. Dashboard type breakdown learned `MUTUAL_FUND`. | Equity group `₹2.34 L` vs Locked `₹26.54 L` (was equal); `/api/news` HDFC article weight `null`; dashboard `MF / ETF ₹85.16 L` appears. |
| F3 | Currency is now a closed native `<select>` (`CurrencySelect`) with the ten supported ISO codes; `ZZZ` cannot be submitted. | Add-investment modal exposes exactly 10 currency options; no free-text input. |
| F4 | `ModalForm` guards form submit with a ref lock released only after the in-flight request settles, so a double-click fires one `POST`. | Double-clicked `Add investment`: one `201 POST /api/profile/investments`, one holding created. |
| F5 | `/assets` and `/liabilities` now emit success/error toasts on create, update and delete. | Live add/delete on both routes: `Asset added`, `Asset deleted`, `Liability added`, `Liability deleted`. |
| F6 | Tooltip bubbles no longer leak page width (`overflow-x: clip` on the main area); allocation renders a deficit callout when spending exceeds income. | `/budget` 1440: `scrollWidth == clientWidth`; adding a ₹20K expense with 100% allocated shows `Allocated spending exceeds gross income by ₹20.0K (6.5%)…`. |
| F7 | Tablet filter chips wrap instead of clipping, and table cell padding tightens at 768–1023 px. | 768: chips `flex-wrap: wrap` (two rows), table `scrollWidth == clientWidth`, no page overflow. |
| F8 | Tooltip triggers are 44×44 px tap targets (18 px visible circle) on touch/narrow layouts; the investments sort label stays in the accessible tree. | 375: all four `About …` buttons measured 44×44; `#investments-sort` label present but visually hidden. |
| F9 | "Today" for snapshots uses `Asia/Kolkata`; the save toast is built from the saved `snapshotDate`; Coverage explains `Gross assets ÷ liabilities`. | Save produced `2026-12-07` with toast `Snapshot saved · 7 Dec 2026` and the page immediately shows `Last snapshot 7 Dec 2026`; Coverage carries the formula hint. |
| F10 | The hand-rolled currency input with datalist + suffix chevron was replaced by the same native select pattern used elsewhere. | Modal renders one native control, no datalist, no duplicate chevron. |
| F11 | `color-scheme` follows the theme and dark disabled buttons use solid elevated surfaces instead of faded green. | Dark `/settings`: date icon renders light, disabled `Save settings` has `opacity: 1` with muted text on an elevated surface. |
| F12 | Revoked MCP keys get a `Delete` action backed by `DELETE /api/mcp-keys/{id}?permanent=true`, which only removes already-revoked keys. | Deleted `TEST-usability-key`: `Key "TEST-usability-key" deleted` toast, list refreshed, active keys untouched. |

Polish/copy items also addressed: chart no longer re-animates from empty on snapshot;
budget `Savings rate` duplication removed; internal spec IDs (`CALC-2`, `DATA-7`) removed
from user-facing copy; negative-amount validation now says `Enter a non-negative amount.`;
`Gold` relabeled `Gold bullion`; emergency-fund and allocation notes clarified.

Remaining out-of-scope items are unchanged: Zerodha OAuth and CAS PDF import still need
real credentials/statements, and the `/budget` income entries still have no note field
(tracked for a later pass).

## Untested / Out of Scope
- **Zerodha OAuth sync (`Sync Zerodha`):** Clicking navigated to `https://kite.zerodha.com/connect/login?...`; could not complete OAuth login without Zerodha credentials.
- **CAS PDF import (`Import CAS PDF`):** Could not test file parsing/import without a real CAS PDF statement and password.
- **Sign Out (`Sign Out` button):** Skipped clicking `Sign Out` to avoid disrupting the auto-signed-in dev session for concurrent/subsequent checks.
