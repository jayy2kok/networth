# Zerodha Portfolio Import — Design & Implementation Plan

> **Status:** ✅ **Implemented & E2E verified** against a real Kite login (2026-12). Live in
> `backend` (ZerodhaController/ZerodhaService), the OpenAPI contract, and the frontend
> Investments page. See [architecture.md](../architecture.md) §7.2 for the implemented
> flow; the `INTERNATIONAL` tagging question is tracked in [TODO.md](../TODO.md) quality debt.

## 1. Overview & Purpose

Enable users to directly import their Zerodha portfolio (Equities, ETFs, SGBs, Coin Mutual Funds, and Trading Cash Balance) into the NetWorth dashboard using Zerodha's official Java client (`com.zerodhatech.kiteconnect:kiteconnect:4.0.1`).

This complements the existing CAS (Consolidated Account Statement) PDF import by providing real-time, API-driven synchronization of stocks, ETFs, and broker-held mutual funds.

---

## 2. Scope & Target Assets

| Asset Type in Zerodha | Kite Connect API Method | Target NetWorth Instrument Type | Target Category | Notes |
|---|---|---|---|---|
| Stocks / Equities | `getHoldings()` | `EQUITY` | `DOMESTIC` | Name = Trading symbol / company name, units, avg cost, current value from LTP |
| ETFs | `getHoldings()` | `ETF` | `DOMESTIC` / `METALS` / `INTERNATIONAL` | Auto-categorized by symbol (e.g. `GOLDBEES` $\rightarrow$ `METALS`, `MON100` $\rightarrow$ `INTERNATIONAL`, others $\rightarrow$ `DOMESTIC`) |
| SGBs (Sovereign Gold Bonds) | `getHoldings()` | `BONDS` / `ETF` | `METALS` | Detected via `SGB*` symbol pattern $\rightarrow$ `METALS` |
| Coin Mutual Funds | `getMFHoldings()` | `EQUITY` / `DEBT` | `DOMESTIC` | Synced with scheme name, units, avg NAV, current value |
| Trading Balance / Cash | `getMargins("equity")` | `CASH_EQUIVALENT` | `LIQUID` | Named `"Zerodha Trading Balance"`, `available.cash` / `net` |

---

## 3. How to Obtain Zerodha Kite API Key & Secret

To use Kite Connect API, you need a developer app registered under Zerodha Kite Connect:

1. **Sign Up / Log In to Kite Developer Console**:
   - Visit [https://developers.kite.trade](https://developers.kite.trade) and create or log in to your developer account (note: this is a separate developer portal account, which links to your main Zerodha trading account).
2. **Create a New App**:
   - Click **"Create new app"**.
   - **App Name**: e.g., `NetWorth Dashboard`.
   - **Client ID**: Your Zerodha client ID (e.g., `AB1234`).
   - **Redirect URL**: Set to the backend callback relay URL so both production and allowlisted frontends resolve back to their originating URL:
     ```
     https://networth-api.duckdns.org/api/zerodha/callback
     ```
     *(For standalone local dev with a separate dev app key, use `http://localhost:6060/api/zerodha/callback`. Kite redirects here with `?request_token=...&status=success`, and the backend 302-redirects to `{origin}/investments` for allowlisted origins in `FRONTEND_URL` / `CORS_ALLOWED_ORIGINS`).*
   - **Postback URL**: Leave blank or set same as redirect URL.
   - Complete payment for developer subscription (Zerodha charges ₹500/month for Kite Connect personal developer access).
3. **Copy Credentials**:
   - Once the app is created, open the app dashboard.
   - Copy the **API Key** (`KITE_API_KEY`).
   - Copy the **API Secret** (`KITE_API_SECRET`).
4. **Configure in NetWorth**:
   - Place these in your local `.env` or `docker-compose.yml`:
     ```env
     KITE_API_KEY=your_api_key_here
     KITE_API_SECRET=your_api_secret_here
     ```

---

## 4. Authentication & Architecture

### Key Configuration
- Single-user / self-hosted mode:
  - `KITE_API_KEY`: Configured via environment variable (`application.yml` / `docker-compose.yml`).
  - `KITE_API_SECRET`: Configured via environment variable.
- Interactive login flow:
  1. Frontend asks backend for Kite login URL (`GET /api/zerodha/login-url`).
  2. Backend generates `https://kite.zerodha.com/connect/login?v=3&api_key={apiKey}`.
  3. Frontend appends `redirect_params` containing `zerodha_state` and `zerodha_origin` (`window.location.origin`) and redirects user to Zerodha authentication page.
  4. Upon successful login, Zerodha redirects to the configured backend callback (`GET /api/zerodha/callback`) with `?request_token=...&status=success&zerodha_state=...&zerodha_origin=...`.
  5. Backend validates `zerodha_origin` against `FRONTEND_URL` and `CORS_ALLOWED_ORIGINS` (falling back to `FRONTEND_URL`) and 302-redirects to `{origin}/investments`.
  6. Frontend verifies `zerodha_state`, captures `request_token`, and calls backend `POST /api/zerodha/sync` with `{ requestToken }`.
  7. Backend exchanges `request_token` + `api_secret` for a session `access_token` using `KiteConnect.generateSession(requestToken, apiSecret)`.
  8. Backend fetches holdings, MF holdings, and margins, updates the user's `FinancialProfileDocument`, and discards the ephemeral `access_token`.

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant Frontend as React (InvestmentsPage)
    participant Backend as Spring Boot API
    participant Kite as Zerodha Kite Connect

    User->>Frontend: Clicks "Sync Zerodha"
    Frontend->>Backend: GET /api/zerodha/login-url
    Backend-->>Frontend: { loginUrl: "https://kite.zerodha.com/connect/login?..." }
    Frontend->>Kite: Redirect to Kite login (redirect_params: zerodha_state, zerodha_origin)
    User->>Kite: Authenticates (2FA / TOTP)
    Kite-->>Backend: GET /api/zerodha/callback?request_token=XYZ&zerodha_state=...&zerodha_origin=...
    Backend-->>Frontend: 302 Redirect to {allowlisted origin}/investments?request_token=XYZ&zerodha_state=...
    Frontend->>Backend: POST /api/zerodha/sync { requestToken: "XYZ" }
    Backend->>Kite: generateSession(requestToken, apiSecret)
    Kite-->>Backend: UserModel with access_token
    Backend->>Kite: getHoldings()
    Backend->>Kite: getMFHoldings()
    Backend->>Kite: getMargins("equity")
    Backend->>Backend: Wipe prior source="ZERODHA" entries & map new entries
    Backend-->>Frontend: ZerodhaSyncResult (imported counts, total value)
    Frontend->>User: Refresh & display updated portfolio
```

---

## 5. Deduplication & Merge Strategy

- **Source Tagging**: Every entry created by this import has `source = "ZERODHA"`.
- **Clean Replacement Policy**:
  - All existing items in `profile.investments` with `source == "ZERODHA"` are removed.
  - Newly fetched holdings, MF holdings, and cash balance are inserted with `source = "ZERODHA"`.
  - Items with `source == "MANUAL"` or `source == "CAS_IMPORT"` remain completely untouched.
  - This avoids duplicate accumulation across syncs while keeping manual overrides and CAS mutual funds intact.

---

## 6. API Endpoints

### 1. `GET /api/zerodha/login-url`
- **Summary**: Returns Kite Connect authorization URL.
- **Response**:
  ```json
  {
    "loginUrl": "https://kite.zerodha.com/connect/login?v=3&api_key=...",
    "configured": true
  }
  ```

### 2. `POST /api/zerodha/sync`
- **Summary**: Exchanges request token, fetches all portfolio assets, and updates investments.
- **Request Body**:
  ```json
  {
    "requestToken": "string"
  }
  ```
- **Response**:
  ```json
  {
    "equitiesCount": 15,
    "mutualFundsCount": 4,
    "cashBalance": 12500.50,
    "totalInvestedValue": 450000.00,
    "totalCurrentValue": 580000.00,
    "syncedAt": "2026-10-31T10:30:00Z"
  }
  ```

---

## 7. Implementation Tasks Breakdown

### Phase 1: Dependencies & Configuration
- [ ] Add `com.zerodhatech.kiteconnect:kiteconnect:4.0.1` dependency to `backend/pom.xml`.
- [ ] Add `kite.api-key` and `kite.api-secret` properties in `backend/src/main/resources/application.yml` with environment variable mappings (`KITE_API_KEY`, `KITE_API_SECRET`).
- [ ] Update `docker-compose.yml` to pass `KITE_API_KEY` and `KITE_API_SECRET` to the backend container.

### Phase 2: Backend Domain & Service Layer
- [ ] Create `ZerodhaSyncResult` DTO for API response summary.
- [ ] Create `ZerodhaSyncRequest` DTO containing `requestToken`.
- [ ] Create `ZerodhaService`:
  - `getLoginUrl()`: construct Kite login URL.
  - `syncPortfolio(userId, requestToken)`:
    - Initialize `KiteConnect(apiKey)`.
    - Generate session with `requestToken` + `apiSecret`.
    - Call `kiteSdk.getHoldings()`.
    - Call `kiteSdk.getMFHoldings()`.
    - Call `kiteSdk.getMargins("equity")`.
    - Categorize items (Equities, ETFs, SGBs $\rightarrow$ Metals, Cash $\rightarrow$ Liquid).
    - Filter user's profile investments: remove `source == "ZERODHA"`, append new entries.
    - Persist updated profile to MongoDB.

### Phase 3: Backend Controller & OpenAPI
- [ ] Create `ZerodhaController` with:
  - `GET /api/zerodha/login-url`
  - `POST /api/zerodha/sync`
- [ ] Update `backend/api/networth-api.yaml` with the new endpoints and models.

### Phase 4: Frontend UI Integration
- [ ] Create API service functions in `frontend/src/services/zerodha.js`:
  - `getZerodhaLoginUrl()`
  - `syncZerodhaPortfolio(requestToken)`
- [ ] Add Zerodha Connect & Sync component/button to `frontend/src/pages/InvestmentsPage.jsx`:
  - Positioned alongside CAS import dropzone.
  - Handles popup / redirect callback listener for `?request_token=...`.
  - Shows loading state during sync, success toast/summary banner, and auto-reloads profile.
- [ ] Add visual badge `ZERODHA` similar to the `LIVE` CAS badge.

### Phase 5: Verification & Testing
- [ ] Unit tests for `ZerodhaService` mapping logic (Equities, ETFs, SGBs, MFs, Margins).
- [ ] Verify clean replacement rule (no duplicates when sync is executed multiple times).
- [ ] Verify untouched status of `MANUAL` and `CAS_IMPORT` assets.
- [ ] Build verification with Maven (`mvn clean compile`).
