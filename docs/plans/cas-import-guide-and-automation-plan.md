# CAS Import Guide, Free Automation & Rate Limiting — Design & Implementation Plan

> **Status:** 🚧 **In Progress** (2026-12-13): Contract-first OpenAPI spec, 10-minute per-user CAS
> import rate limiting, PAN uppercase auto-retry, optional scoped `cas_auto_keys` + Gmail
> Apps Script automation, guided `CasDropZone` + `ImportStrip` UX with client-side PDF
> pre-flight checks, and living documentation updates.
>
> **Backend phase complete** ✅ (2026-12-13): rate limiting (`CasRateLimitService` +
> `cas_import_rate_limits`, 429/`Retry-After`), PAN-lowercase auto-retry + blank-password
> rejection in `CasImportService`, sidecar outage (5xx/connectivity) → 503 without burning the
> failure budget, `CasAutoKeyService` + `/api/cas/auto-keys`, `CasImportTokenFilter`
> least-privilege `nwc_` validation, `POST /api/cas/import/auto`, `GET /api/cas/import/status`.
> Gate green: `mvn clean compile checkstyle:check test` → 0 violations.
>
> **Frontend phase complete** ✅ (2026-12-13): guided `CasDropZone` modal — two-tab
> `SegmentedControl` (Upload PDF / Auto-Sync via Gmail), collapsible free CAMS & KFintech guide,
> client-side PDF pre-flight (`casPdfPreflight.js`), show/hide PAN password, live 10-minute
> cooldown countdown, and optional revocable `nwc_` token + copyable Google Apps Script.
> Gates green: ESLint + Prettier + Vite build. **Full-stack live E2E is the remaining
> milestone; review follow-ups on the frontend worker branch are in progress.**

## 1. Problem & Goals

1. **Lack of CAS generation guidance**: Clicking **Import CAS PDF** in `ImportStrip` jumped
   straight to the OS file picker, and `CasDropZone` only displayed `"Supports CAMS and KFintech
   PDFs (max 20 MB)"` with no instructions on how to request a free Detailed CAS PDF from CAMS
   or KFintech or what pitfalls to avoid (e.g., browser "Print to PDF" re-saves).
2. **Avoidable parse failures**: Users commonly enter lowercase PANs (`abcde1234f`) or drop
   corrupted/unencrypted PDFs without immediate feedback.
3. **Optional strictly-free automation**: Users who want hands-free monthly CAS imports need
   a ₹0 automation option that avoids paid aggregators (Account Aggregator / commercial APIs)
   and avoids Google's restricted `gmail.readonly` OAuth CASA audit costs.
4. **System protection**: Protect `casparser-sidecar` and `mfapi.in` against rapid repeated
   imports or runaway scripts with a **10-minute per-user cooldown** across both manual and
   automated CAS imports.

## 2. Architecture

```mermaid
sequenceDiagram
    actor User
    participant UI as InvestmentsPage / ImportStrip / CasDropZone
    participant GAS as User's Google Apps Script (Optional, ₹0)
    participant Sec as CasImportTokenFilter + SecurityConfig
    participant Ctrl as CasImportController
    participant RL as CasRateLimitService (MongoDB)
    participant Svc as CasImportService
    participant Sidecar as casparser-sidecar (:7070)

    Note over UI: Manual Flow (Part 1 + A1)
    User->>UI: Click "Import CAS PDF" or drop PDF
    UI->>UI: Pre-flight check (%PDF- magic + /Encrypt check)
    UI->>Ctrl: POST /api/cas/import (JWT Bearer, ROLE_USER)
    Ctrl->>RL: acquireOrThrow(userId)
    alt Cooldown active
        RL-->>UI: 429 Too Many Requests + Retry-After header
    else Allowed
        Ctrl->>Svc: importCas(userId, file, password)
        Svc->>Sidecar: POST /parse (file, password)
        Note over Svc: A2: If 400 & lowercase PAN,<br/>auto-retry once with UPPERCASE
        Sidecar-->>Svc: Parsed folios/schemes JSON
        Svc-->>UI: 200 CasImportResult
    end

    Note over GAS: Optional Gmail Auto-Sync (Part 2 B, ₹0)
    GAS->>Sec: POST /api/cas/import/auto (Bearer nwc_...)
    Sec->>Ctrl: ROLE_CAS_IMPORT (isolated to /api/cas/import/auto)
    Ctrl->>RL: Same 10-min per-user limit
    Ctrl->>Svc: importCas(userId, file, password)
```

## 3. Key Design Decisions

### 3.1 Per-User 10-Minute Rate Limiting (`CasRateLimitService`)
- **Collection**: `cas_import_rate_limits` (`userId` unique index) with `lastSuccessAt`,
  `windowStartedAt`, `windowAttemptCount`, `blockedUntil`, `updatedAt`.
- **Policy**:
  - **1 successful import per 10 minutes per user** (`cas.import.cooldown-minutes=10`): once an
    import succeeds, `blockedUntil = now + 10 min` is persisted atomically in MongoDB.
  - **Burst guard on failed attempts** (`cas.import.max-failed-attempts=3`): allows up to 3
    failed parse attempts (e.g., password typos) in a rolling 10-minute window before triggering
    the 10-minute `429` lockout, protecting `casparser-sidecar` without locking out a single
    typo.
  - Shared across both `POST /api/cas/import` (manual) and `POST /api/cas/import/auto`
    (automated).
  - Demo-mode guard (`DemoActionGuard.rejectIfDemo`) runs before rate limiting (`403`).
- **Response**: `HTTP 429 Too Many Requests` with `Retry-After` header (seconds) and JSON body
  `{ error, retryAfterSeconds, nextAllowedAt }`.

### 3.2 PAN Uppercase Auto-Retry & Sidecar Error Hygiene (`CasImportService`)
- Validates non-blank password before calling `casparser-sidecar`.
- Parses `{"detail": "..."}` from sidecar `400` responses into clean `CasParseException`
  messages.
- If sidecar returns `400` and `password.trim()` matches `^[a-zA-Z]{5}[0-9]{4}[a-zA-Z]$`
  with lowercase letters, retries once automatically with `.toUpperCase(Locale.ROOT)`.

### 3.3 Optional Gmail Auto-Sync (`CasAutoKeyService`, `CasImportTokenFilter`)
- **Zero-cost, zero-CASA-audit**: Users optionally generate a revocable `cas:import`-only token
  (`nwc_<keyId>.<secret>`, SHA-256 hashed in `cas_auto_keys`, shown once) and paste a
  ready-to-copy Google Apps Script into `script.google.com`.
- **Zero-knowledge CAS password**: `CAS_TOKEN` and `CAS_PASSWORD` live in the user's own
  Google Apps Script `PropertiesService.getScriptProperties()`; NetWorth never stores the
  user's PAN or CAS password.
- **Least privilege**: `CasImportTokenFilter` authenticates `Bearer nwc_...` tokens **only**
  on `POST /api/cas/import/auto` with `ROLE_CAS_IMPORT`, while all other endpoints require
  `ROLE_USER`. Invalid/revoked `nwc_...` tokens are rejected with `401` even in `dev` mode.
- **Script safety**: Processes at most 1 matching unread/unlabeled CAMS/KFintech email per run,
  backs off on `429` without labeling, and applies `NetWorth/CAS-Imported` only on `200 OK`.

### 3.4 Guided UI & Client-Side Pre-Flight (`CasDropZone`, `ImportStrip`, `casPdfPreflight.js`)
- `ImportStrip` **Import CAS PDF** button opens the guided `CasDropZone` modal; drag-and-drop
  still pre-loads `initialFile`.
- `casPdfPreflight.js` reads file slices via `Blob.arrayBuffer()` to reject non-PDF files
  (`%PDF-` header check) and warn (non-blocking) when `/Encrypt` is absent (likely Print-to-PDF).
- `CasDropZone` uses `Modal` (`size="wide"`), `SegmentedControl` (`Upload PDF` vs
  `Auto-Sync via Gmail (Optional · Free)`), `Field` with show/hide password toggle, active
  10-minute cooldown banner with live countdown, and a collapsible step-by-step CAMS & KFintech
  guide (auto-expanded when the user has no `CAS_IMPORT` holdings yet, with `<Badge variant="positive">Free</Badge>`
  and copyable logged-in email).

## 4. Verification Plan
- **Backend**: `mvn clean compile checkstyle:check test` (covering `CasRateLimitServiceTest`,
  `CasImportServiceTest`, `CasAutoKeyServiceTest`, `CasImportControllerOwnershipTest`,
  `SecurityIntegrationTest`).
- **Frontend**: `npm run lint && npx prettier --check . && npm run build`.
- **E2E & Visual**: Docker/local stack browser verification across light/dark themes at
  `1440px` and `390px` viewports, plus API tests for `429` cooldown, PAN retry, and
  `ROLE_CAS_IMPORT` isolation.
