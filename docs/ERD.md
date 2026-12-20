# NetWorth — Database Schema (ERD)

**MongoDB.** This living document mirrors the Spring Data `@Document` classes in
`backend/src/main/java/com/networth/model/document/`; keep it in sync with every schema or
entity migration.

Collections: `users`, `financial_profiles`, `snapshots`, `mf_nav_cache`,
`mutual_fund_transactions`, `mcp_api_keys`, `news_articles`, `zerodha_credentials`,
`cas_import_rate_limits`, `cas_auto_keys`.

## 1. Entity Relationship

```mermaid
erDiagram
    USERS {
        ObjectId _id PK
        string googleId UK
        string email UK
        string firstName
        string lastName
        string avatarUrl
        boolean demo "derived: googleId == 'demo-account' (@JsonProperty demo, not stored)"
        object settings "UserSettingsDocument (embedded)"
        datetime createdAt
        datetime updatedAt
    }
    USER_SETTINGS {
        string dateOfBirth "YYYY-MM-DD"
        string currencyCode "e.g. INR"
        int retirementAge
        double expectedReturnRate
        double inflationRate
    }
    FINANCIAL_PROFILES {
        ObjectId _id PK
        string userId UK "FK -> users._id"
        array investments "InvestmentEntry[] (embedded)"
        array assets "AssetEntry[] (embedded)"
        array liabilities "LiabilityEntry[] (embedded)"
        array incomes "IncomeEntry[] (embedded)"
        array expenses "ExpenseEntry[] (embedded)"
        array goals "GoalEntry[] (embedded)"
        boolean autoAssignGoals "default true; auto-assign maturity waterfall for goals (Issue #37)"
        datetime updatedAt
    }
    SNAPSHOTS {
        ObjectId _id PK
        string userId "FK -> users._id"
        date snapshotDate
        double totalAssets
        double totalLiabilities
        double netWorth
        double liquidAssets
        double totalInvestments
        double totalRealEstate
        double savingsRate "percent"
        map liabilitiesBreakdown "homeLoans / personalLoans / otherDebts"
        double fireAmount
        double fireDiff
        double runwayMonths
        datetime createdAt
    }
    MF_NAV_CACHE {
        ObjectId _id PK
        string schemeCode "AMFI code (indexed)"
        string schemeName
        string fundHouse
        string schemeCategory
        string isinGrowth
        double latestNav
        string navDate
        datetime fetchedAt
    }
    MUTUAL_FUND_TRANSACTIONS {
        ObjectId _id PK
        string investmentId "FK -> financial_profiles.investments[].id"
        string userId "FK -> users._id"
        string date
        string description
        double amount
        double units
        double nav
        double balance
        string type "PURCHASE | PURCHASE_SIP | REDEMPTION | ..."
        double dividendRate
        datetime importedAt
    }
    MCP_API_KEYS {
        ObjectId _id PK
        string keyId UK "public random ID"
        string secretHash "SHA-256 digest of secret"
        string userId "FK -> users._id"
        string label
        array scopes "financial:summary / portfolio:read / history:read / budget:read"
        datetime expiresAt
        datetime revokedAt
        datetime createdAt
        datetime updatedAt
    }
    NEWS_ARTICLES {
        ObjectId _id PK
        string userId "FK -> users._id (indexed)"
        string source "e.g. Zerodha Pulse, NSE Corporate Actions"
        string title
        string link
        string summary
        datetime publishedAt
        datetime fetchedAt
        datetime expiresAt "retention (7 days)"
        bool pinned
        int relevanceScore
        array matchedHoldings
        array matchedTopics
        string analysisStatus
        string analysisSummary
        string sentiment
        array affectedHoldings "holding/stance/hypothesis/horizon/weight (computed % of investment portfolio)"
        array evidence
        string caveats
        string errorMessage
    }
    ZERODHA_CREDENTIALS {
        ObjectId _id PK
        string userId UK "FK -> users._id"
        string encryptedApiKey "AES-256-GCM v1:<base64(iv||ciphertext)>"
        string encryptedApiSecret "AES-256-GCM v1:<base64(iv||ciphertext)>"
        string apiKeyMasked "display-only preview e.g. abcd••••wxyz"
        datetime createdAt
        datetime updatedAt
    }
    CAS_IMPORT_RATE_LIMITS {
        ObjectId _id PK
        string userId UK "FK -> users._id"
        datetime lastSuccessAt "last successful CAS import"
        datetime windowStartedAt "rolling failed-attempt window start (null when clean)"
        int windowAttemptCount "failed parse attempts in current window"
        datetime blockedUntil "imports allowed again after this (null when not blocked)"
        string lastAttemptStatus "SUCCESS | FAILED | RATE_LIMITED"
        datetime updatedAt
    }
    CAS_AUTO_KEYS {
        ObjectId _id PK
        string keyId UK "public prefix of nwc_<keyId>.<secret> token"
        string secretHash "SHA-256 (base64url) of secret — plaintext never stored"
        string userId "FK -> users._id"
        string label "display label (<=80 chars)"
        datetime createdAt
        datetime lastUsedAt "set on each successful token verification"
        datetime revokedAt "null until revoked"
    }

    USERS ||--|| USER_SETTINGS : "embeds settings"
    USERS ||--o{ FINANCIAL_PROFILES : "1 : 1 (userId unique)"
    USERS ||--o{ SNAPSHOTS : "1 : N"
    USERS ||--o{ MUTUAL_FUND_TRANSACTIONS : "1 : N"
    USERS ||--o{ MCP_API_KEYS : "1 : N"
    USERS ||--o{ NEWS_ARTICLES : "1 : N"
    USERS ||--|| ZERODHA_CREDENTIALS : "1 : 1 (userId unique)"
    USERS ||--o{ CAS_IMPORT_RATE_LIMITS : "1 : 1 (userId unique)"
    USERS ||--o{ CAS_AUTO_KEYS : "1 : N"
    FINANCIAL_PROFILES ||--o{ MUTUAL_FUND_TRANSACTIONS : "investmentId -> investments[].id"
    FINANCIAL_PROFILES ||--o{ MF_NAV_CACHE : "schemeCode (ref) — not enforced"
```

## 2. Embedded entry shapes (`financial_profiles`)

Because these are arrays inside one profile document, they have no Mongo `_id` of their own;
their `id` is a client-generated UUID used for targeted CRUD and cross-references (e.g.
`mutual_fund_transactions.investmentId`).

### InvestmentEntry — `investments[]`

| Field | Type | Notes |
|---|---|---|
| `id` | string | UUID, client CRUD key |
| `name` | string | display name |
| `investmentType` | string | EQUITY · MUTUAL_FUND · BONDS · DEBT · ETF · RETIRALS · FIXED_DEPOSITS · CASH_EQUIVALENT |
| `investedValue` / `investedValueINR` | double | cost basis (+ INR equiv.) |
| `currentValue` / `currentValueINR` | double | current (+ INR equiv.) |
| `currency` | string | ISO 4217 |
| `source` | string | MANUAL · CAS_IMPORT · ZERODHA (default MANUAL) |
| `transactionsLinked` | bool | CAS-linked transactions exist |
| `categories` | string[] | METALS · LIQUID · DOMESTIC · INTERNATIONAL (can overlap) |
| `amfiCode`, `isin`, `folio`, `amc`, `schemeRtaCode` | string | MF-only (null for manual) |
| `units`, `latestNav`, `navDate`, `navUpdatedAt` | double/string/Instant | MF-only |
| `createdAt` / `updatedAt` | Instant | |

### AssetEntry — `assets[]`

`id`, `name`, `type` (e.g. REAL_ESTATE), `acquisitionCost`, `currentValue`,
`currentValueINR`, `currency`, `percentChange`, `createdAt`, `updatedAt`.

### LiabilityEntry — `liabilities[]`

`id`, `name`, `type` (e.g. HOME_LOAN), `outstandingAmount`, `emi`, `roi`, `loanType`
(OD · REGULAR), `currency`, `firstEmiDate` (LocalDate), `tenureYears`, `remainingEmis`,
`createdAt`, `updatedAt`.

### IncomeEntry — `incomes[]`

`id`, `source` (SALARY · RENTAL · ...), `amount`, `currency`, `amountInr`, `frequency`
(MONTHLY · YEARLY · ...), `createdAt`, `updatedAt`.

### ExpenseEntry — `expenses[]`

`id`, `name`, `category` (NEED · WANT · SAVINGS), `amount`, `frequency`, `currency`,
`monthlyAmountINR`, `annualAmountINR`, `isProjected`, `includeInRunway`, `includeInFIRE`.

### GoalEntry — `goals[]`

| Field | Type | Notes |
|---|---|---|
| `id` | string | UUID, client CRUD key |
| `name` | string | required, trimmed, ≤ 80 chars |
| `category` | enum string | EMERGENCY · EDUCATION · WEDDING · HOME · CAR · VACATION · RETIREMENT · CUSTOM (default CUSTOM) |
| `targetAmount` | number | > 0, in `currency` |
| `currency` | string | ISO 4217, default profile currency (`INR`) |
| `currentValue` | number | ≥ 0, default 0 — amount already saved |
| `targetAmountInr` / `currentValueInr` | double | server-computed INR equivalents (DATA-6) |
| `targetDate` | date (ISO `YYYY-MM-DD`) | required, strictly future at create/update |
| `notes` | string | optional, ≤ 500 |
| `allocations` | `GoalAllocation[]` | optional **persisted** manual percentage links pinning `investments[]`/`assets[]` to this goal (Issue #37). Defaults to `[]`. |
| `createdAt` / `updatedAt` | Instant | server-managed |

`GoalAllocation` (embedded in `GoalEntry.allocations[]`, Issue #37):

| Field | Type | Notes |
|---|---|---|
| `assetType` | enum string | `INVESTMENT` · `ASSET` — which collection `assetId` refers to |
| `assetId` | string | `InvestmentEntry.id` or `AssetEntry.id` (same user) |
| `allocationPct` | number | `0 < pct <= 100`, % of the asset's current INR value attributed to the goal |

> **`autoAssignGoals` (persisted)** on `FinancialProfileDocument` (default `true`; legacy
> documents without the field read as true) toggles the Pass-2 auto-assign maturity waterfall
> (Issue #37). Manual links are never replaced by the toggle.
>
> **Derived — never persisted:** `fundedPct`, `requiredMonthlyContribution`, `status`
> (`ON_TRACK` · `BEHIND` · `COMPLETED`), `projectedCompletion`, `monthsRemaining`, plus the
> Issue #37 allocation outputs `manualAllocatedInr`, `autoAllocatedInr`, `effectiveCurrentInr`,
> `fundingMode` (`MANUAL_LINKS` · `AUTO_ASSIGNED` · `MIXED` · `MANUAL_FALLBACK`), the resolved
> `allocations: GoalAllocationItem[]` (with `allocationMode`, `allocatedAmountInr`,
> `assetCurrentValueInr`, resolved `name`), and `unallocatedInvestmentsInr`. All are computed on
> read from INR-normalized amounts by `GoalAllocationEngine` + `CalculationService` (backend) and
> the MCP `PortfolioReadService`. No new collection, no new index. `GoalAllocationItem` is a
> read-time projection and is not stored on the goal.

## 3. Key relationships & constraints

- **users → financial_profiles**: 1:1 enforced by a unique index on `financial_profiles.userId`.
  All aggregations run inside the single profile document; no JOINs.
- **users → snapshots / mutual_fund_transactions / mcp_api_keys / news_articles / cas_auto_keys**:
  1:N, always filtered by `userId` (ownership). `mutual_fund_transactions` is indexed on both
  `investmentId` and `userId`. `cas_auto_keys` is 1:1 with `users` per key; the same user can hold
  several keys and revoke each independently.
- **CAS-imported investments** carry MF fields (`amfiCode`, `isin`, `folio`, units, NAV) and
  reference their transactions via `transactionsLinked` + `mutual_fund_transactions.investmentId`.
- **Goal allocations** (`GoalEntry.allocations[]`) reference `investments[].id` / `assets[].id`
  by soft UUID within the same profile document (not enforced by Mongo, validated in
  `ProfileService` on goal create/update and pruned by investment/asset delete and Zerodha
  re-sync). Deleting an `InvestmentEntry` or `AssetEntry` prunes matching `GoalAllocation`
  entries; `ZerodhaService` preserves stable investment ids across re-syncs via a natural key
  and prunes dangling `(INVESTMENT, soldId)` allocations when a holding is sold (Issue #37).
- **mf_nav_cache** is a shared cache (one doc per AMFI `schemeCode`), refreshed every 6 h by
  `NavRefreshScheduler`; overwritten in place (no TTL).
- **mcp_api_keys**: the plaintext secret is never stored — only `secretHash` (SHA-256).
  `keyId` is the public prefix used by the MCP bearer credential (`keyId.secret`).
- **cas_auto_keys**: the plaintext `nwc_...` token is never stored — only `secretHash` (SHA-256
  of the secret suffix, base64url). `keyId` is the public prefix of the bearer token
  (`nwc_<keyId>.<secret>`). Tokens stay active until revoked (`revokedAt` set); revoked keys are
  rejected by `CasImportTokenFilter` but are retained for audit and removed only when explicitly
  purged via `DELETE /api/cas/auto-keys/{id}?permanent=true`.
- **cas_import_rate_limits**: one document per user (unique index on `userId`), shared by the
  manual (`POST /api/cas/import`) and automated (`POST /api/cas/import/auto`) import paths. A
  successful import cooldowns further imports for `CAS_IMPORT_COOLDOWN_MINUTES` (default 10); a
  window of `CAS_IMPORT_MAX_FAILED_ATTEMPTS` (default 3) failed parse attempts locks the user out
  for the same cooldown. Denied requests return 429 with `Retry-After`.
- **zerodha_credentials**: one document per user (unique index on `userId`), 1:1 with
  `users`. The Zerodha API key and secret are stored AES-256-GCM encrypted
  (`v1:<base64(iv || ciphertext)>`, fresh 12-byte IV per value); the key is SHA-256 of
  `"zerodha-credentials-v1:" + app.crypto.secret`. Only `apiKeyMasked` is kept in plaintext
  for display. There is **no server-level fallback** — login-url and sync fail with HTTP 503
  until the user saves credentials. Demo reset deletes the demo user's row.
- **news_articles**: retention enforced by `expiresAt` (default 7 days) with a scheduled
  cleanup run in `NewsScheduler`.
- **Currency**: monetary fields normally carry an INR equivalent (`*INR`). Where FX is
  unavailable the original value is used (INR column) — see
  [requirements.md](requirements.md) DATA-7 for the mixed-currency caveat.
- **Demo account**: the `demo` property on `USERS` is **derived**, not stored —
  `UserDocument.isDemo()` returns `googleId == "demo-account"` and serializes as `demo`
  (`@JsonProperty`). `DemoDataSeeder` (startup `ApplicationRunner`, gated by
  `DEMO_AUTH_ENABLED`) resets every `demo-account`-scoped document — the user row (MongoDB id
  preserved), its `financial_profiles` profile, `snapshots`, `mutual_fund_transactions`,
  `news_articles`, `mcp_api_keys`, and `zerodha_credentials` — back to the canonical sample
  dataset on every deployment, so anonymous visitors always start clean.

## 4. Indexes

| Collection | Index | Unique |
|---|---|---|
| `users` | `googleId` | ✅ |
| `users` | `email` | ✅ |
| `financial_profiles` | `userId` | ✅ |
| `snapshots` | `(userId, snapshotDate)` compound `user_date_idx` | ✅ |
| `mutual_fund_transactions` | `investmentId` | ❌ |
| `mutual_fund_transactions` | `userId` | ❌ |
| `mutual_fund_transactions` | `(investmentId, date, amount, units, description)` compound `dedup_idx` | ✅ |
| `mf_nav_cache` | `schemeCode` | ✅ |
| `mcp_api_keys` | `keyId` | ✅ |
| `zerodha_credentials` | `userId` | ✅ |
| `cas_import_rate_limits` | `userId` | ✅ |
| `cas_auto_keys` | `keyId` | ✅ |
| `news_articles` | `userId` | ❌ |
| `news_articles` | `(userId, link)` compound `user_link_unique` | ✅ |

## 5. Analytics (self-hosted Umami — no Mongo schema change)

Usage/adoption analytics (see [`analytics.md`](analytics.md)) add **no MongoDB collections**:
event rows live in the Umami service's own PostgreSQL (`website_event`, `session`, `website`, …),
reached only by Umami. Backend event forwarding (`AnalyticsEventService`) sends a pseudonymous
`distinct_id` UUID derived from `users` `_id` (SHA-256, never the raw id or email), so the schema is
unchanged and no index is needed. The retained-Mongo fallback (Option B, design-only) would add a
`user_events` collection `{ userId, name, success, createdAt }` with a `(userId, name, createdAt)`
compound index.