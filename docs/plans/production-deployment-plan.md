# Production Deployment Plan — Vercel (UI) + Coolify / Oracle ARM64 (Backend & MCP)

> **Status:** ✅ **Deployed & E2E verified (2026-12).** Sign-in with the allowlisted Google
> account, CORS behavior, and CAS PDF upload through Coolify to Atlas are confirmed in
> production. `deploy/coolify/docker-compose.yml`, `frontend/vercel.json`, and the security
> stack are live. See [architecture.md](../architecture.md) §8 and
> [TODO.md](../TODO.md) milestone 1 for the one remaining hygiene item (token rotation).

**Date:** 2026-12-05 (deployed & verified 2026-12 — see status above)  
**Goal:** Deploy Networth to production at **$0/month** infrastructure cost using **Vercel Hobby** for the React UI, **Coolify** on the existing **Oracle Cloud Free Tier (`arm64`)** instance for the backend, CAS sidecar, and MCP server, **DuckDNS** for HTTPS domains, **Google OAuth 2.0 + JWT** for authentication, and **MongoDB Atlas M0** for storage.

---

## 1. Confirmed Decisions

| Decision | Choice |
|---|---|
| **UI Hosting** | **Vercel (Hobby / Free)** deploying `frontend/` |
| **Backend / Sidecar / MCP Hosting** | **Coolify (`4.7.10`)** on existing Oracle Free `arm64` host (`picklepro-server`) |
| **Domains & TLS** | **DuckDNS** (`*.duckdns.org`) + Coolify Traefik Let's Encrypt auto-TLS |
| **Authentication** | **Google OAuth 2.0 + JWT** (Phase 5) with an allowed-email whitelist |
| **MCP Deployment** | Deploy **`mcp-server`** alongside **`backend`** and internal **`casparser-sidecar`** |
| **Database** | **MongoDB Atlas M0** Free Tier (512 MB), separate read-only DB user for `mcp-server` |

---

## 2. Verified Environment & Codebase Baseline

### Coolify Host (Verified Read-Only via API)
- **Coolify URL:** `https://picklepro-server.gazella-map.ts.net` (Tailscale-protected admin dashboard)
- **Coolify Version:** `4.7.10`
- **Target Server:** `localhost` (UUID `jjlau1r6e05iu4kjx7kczaiv`), **Ubuntu 24.04 (`noble`) on `arm64`** (Oracle `VM.Standard.A1.Flex`), Docker `29.6.1`, Compose `5.2.0`
- **Existing Workloads on Host:** Project `apps` (`oj8rryjc6jtvveckoof9leic`) runs `picklepro-frontend`, `picklepro-backend`, and `kuber-fbot` using `*.duckdns.org` domains with Traefik TLS and GitHub App integration (`source_id: 0`).
- **ARM64 Base Image Compatibility:** `maven:3.9-eclipse-temurin-25`, `eclipse-temurin:25-jre`, and `python:3.12-slim` all publish `linux/arm64` images.

### Current Codebase Gaps to Close Before Public Deployment
1. **No Authentication Enforcement:**
   - `backend/pom.xml` has no `spring-boot-starter-security`, OAuth2, or JWT dependency.
   - `DummyUserFilter.java` injects `dummy-local-dev` on every request; `DataSeeder.java` seeds `dev@networth.local`.
   - All 9 controllers (`AuthController`, `CasImportController`, `DashboardController`, `McpApiKeyController`, `NewsController`, `ProfileController`, `SnapshotController`, `UserController`, `ZerodhaController`) read `DummyUserFilter.CURRENT_USER_ID_ATTR`.
   - `AuthController.java` returns `501 NOT_IMPLEMENTED` for `/api/auth/google`, `/api/auth/google/callback`, and `/api/auth/logout`.
2. **Missing Ownership Check on Transactions:**
   - `CasImportController.getTransactions()` (`GET /api/investments/{id}/transactions`) queries `MutualFundTransactionRepository` by `investmentId` without verifying ownership by `userId`.
3. **Permissive CORS & Swagger:**
   - `CorsConfig.java` allows `allowedOriginPatterns("*")` for `/**`.
   - `application.yml` leaves Swagger UI (`/swagger-ui.html`, `/v3/api-docs`) unconditionally enabled.
4. **Hardcoded Relative API URL & No SPA Rewrite:**
   - `frontend/src/services/api.js` hardcodes `baseURL: '/api'` (works for Vite dev proxy and Docker Nginx, not cross-origin Vercel).
   - `frontend/` has no `vercel.json` SPA rewrite for `BrowserRouter` routes (`/investments`, `/assets`, `/news`, etc.).
5. **20 MB CAS PDF Upload Limit vs. Vercel Proxy Limit:**
   - `application.yml` configures `spring.servlet.multipart.max-file-size: 20MB`. Vercel proxies/functions have a 4.5 MB payload cap, so the Vercel UI **must call the Coolify backend directly** via `VITE_API_BASE_URL` + strict CORS instead of proxying `/api/*` through Vercel.

---

## 3. Target Production Architecture

```mermaid
flowchart LR
    User["User Browser"] -->|"HTTPS (React SPA)"| Vercel["Vercel Hobby (Free)<br/>https://networth-ui.vercel.app"]
    User -->|"HTTPS + Bearer JWT + CORS<br/>(direct, incl. 20MB CAS PDF)"| Traefik["Coolify Traefik Proxy<br/>(Oracle A1.Flex :80/:443)"]
    MCPClient["MCP Client (Hermes / AI)"] -->|"HTTPS + Bearer MCP Key<br/>POST /mcp"| Traefik

    subgraph Oracle["Oracle Always Free ARM64 (Coolify Server jjlau1r6e05iu4kjx7kczaiv)"]
        Traefik -->|"https://networth-api.duckdns.org<br/>-> :6060"| Backend["networth-backend<br/>(Spring Boot 4.1.2 / Java 25)"]
        Traefik -->|"https://networth-mcp.duckdns.org<br/>-> :8080"| MCP["networth-mcp-server<br/>(Read-Only Spring AI)"]
        Backend -->|"http://casparser-sidecar:7070<br/>(Internal Docker Network Only)"| Sidecar["casparser-sidecar<br/>(Python 3.12 FastAPI)"]
    end

    Backend -->|"TLS (Read/Write MONGO_URI)"| Atlas["MongoDB Atlas M0<br/>(512 MB Free Tier)"]
    MCP -->|"TLS (Read-Only MCP_MONGO_URI)"| Atlas
    Backend -->|"NAV / FX / Kite / RSS / AI"| Ext["api.mfapi.in / Zerodha Kite /<br/>News RSS & LLM API"]
    User <-->|"Google OAuth2 / Kite Login"| AuthExt["accounts.google.com /<br/>kite.zerodha.com"]
```

### Endpoint & Exposure Matrix

| Service | Hostname / URL | Exposure | Auth Mechanism |
|---|---|---|---|
| `frontend` | `https://<project>.vercel.app` | Public | Google Sign-In flow -> JWT in memory / `localStorage` |
| `backend` | `https://networth-api.duckdns.org` | Public HTTPS via Traefik | Spring Security + Bearer JWT (except `/api/auth/**`, `/api/health`) + CORS locked to Vercel URL |
| `casparser-sidecar` | `http://casparser-sidecar:7070` | **Private internal Docker network only** | Reachable only by `backend` |
| `mcp-server` | `https://networth-mcp.duckdns.org/mcp` | Public HTTPS via Traefik | Existing `McpApiKeyFilter` (hashed Bearer API key in MongoDB) |
| Coolify Dashboard | `https://picklepro-server.gazella-map.ts.net` | **Tailscale-only** | Tailscale + Coolify login |

---

## 4. Implementation Phases (To Execute After Approval)

### Phase 1 — Backend Security & Google OAuth 2.0 (`backend/`)

#### 1.1 Dependencies (`backend/pom.xml`)
- Add `spring-boot-starter-security`
- Add `spring-boot-starter-oauth2-client` (or Google ID token verifier `com.google.api-client:google-api-client` if using GIS client-side button — **recommended path below uses Spring Security OAuth2 Authorization Code Flow** matching `docs/architecture.md` §4.2 and `/api/auth/exchange`)
- Add `io.jsonwebtoken:jjwt-api`, `io.jsonwebtoken:jjwt-impl`, `io.jsonwebtoken:jjwt-jackson` (`0.12.x`)

#### 1.2 Shared Auth Attribute & Profile-Gated Dummy Mode
- Move `CURRENT_USER_ID_ATTR` to a shared constant (e.g. `com.networth.security.AuthConstants.CURRENT_USER_ID_ATTR`) and update the 9 controllers to import it instead of `DummyUserFilter`.
- Annotate `DummyUserFilter.java` and `DataSeeder.java` with `@Profile("dev")` so they **never run in production** (`SPRING_PROFILES_ACTIVE=prod`).
- Alternatively, allow a dedicated local dev profile in `docker-compose.yml` (`SPRING_PROFILES_ACTIVE=dev`) so local Docker Compose continues working without Google credentials if desired.

#### 1.3 Google OAuth2 + One-Time Code Exchange + JWT Flow
Cross-site cookies between `*.vercel.app` and `*.duckdns.org` are blocked by modern browsers (Safari ITP / Chrome third-party cookie restrictions). Use **OAuth2 Authorization Code Flow + short-lived one-time code exchange -> Bearer JWT**:
1. User clicks **Sign in with Google** in React -> browser navigates to `GET https://networth-api.duckdns.org/oauth2/authorization/google`.
2. Google authenticates and redirects to `GET https://networth-api.duckdns.org/login/oauth2/code/google`.
3. `OAuth2SuccessHandler`:
   - Extracts `sub` (`googleId`), `email`, `email_verified`, `given_name`, `family_name`, `picture`.
   - Rejects login if `email_verified != true` or if `AUTH_ALLOWED_EMAILS` is non-empty and `email` is not in the allowlist (critical for single-owner personal deployment).
   - Finds or creates `UserDocument` by `googleId` (or links existing seeded user if configured — see §4.4 data migration note).
   - Generates a **single-use, 60-second random code** (stored in an in-memory Caffeine/ConcurrentHashMap cache keyed to `userId`), and redirects browser to `${FRONTEND_URL}/auth/callback?code=<one-time-code>`.
4. React `/auth/callback` page calls `POST /api/auth/exchange` with `{ code }` -> backend consumes the one-time code and returns `{ token, user }` (JWT signed with `JWT_SECRET`, 24h expiry, containing `sub = userId` and `email`).
5. `JwtAuthenticationFilter` validates `Authorization: Bearer <token>` on `/api/**`, sets Spring `SecurityContext`, and sets `request.setAttribute(CURRENT_USER_ID_ATTR, userId)`.
6. `SecurityConfig`:
   - Stateless session policy for `/api/**` (OAuth2 login authorization request state stored via signed cookie `HttpCookieOAuth2AuthorizationRequestRepository` so no server-side HTTP session is required).
   - Permit without JWT: `/api/health`, `/api/auth/exchange`, `/oauth2/**`, `/login/oauth2/**`.
   - Require authentication for all other `/api/**` endpoints (including `/api/mcp-keys/**`, `/api/cas/**`, `/api/zerodha/**`).
   - Return `401 Unauthorized` JSON (not a 302 redirect) on unauthenticated `/api/**` calls.

#### 1.4 CORS, Swagger & Ownership Hardening
- **`CorsConfig.java`:** Configure origins from `CORS_ALLOWED_ORIGINS` (e.g., `https://<app>.vercel.app`, plus optional `http://localhost:5050` for dev), restricting methods (`GET, POST, PUT, PATCH, DELETE, OPTIONS`) and headers (`Authorization, Content-Type, Accept`). Integrate with Spring Security via `.cors(Customizer.withDefaults())`.
- **`application.yml`:**
  - Add `springdoc.swagger-ui.enabled: ${SWAGGER_ENABLED:true}` and `springdoc.api-docs.enabled: ${SWAGGER_ENABLED:true}` (set `SWAGGER_ENABLED=false` in Coolify prod).
  - Configure `server.forward-headers-strategy: framework` so Spring Security builds `https://networth-api.duckdns.org` OAuth redirect URIs accurately behind Coolify's Traefik reverse proxy.
  - Add `/api/health` endpoint returning `200 OK` (`{"status":"ok"}`) for Coolify/Traefik healthchecks without exposing `/api/auth/me` unauthenticated.
- **`CasImportController.getTransactions()`:** Verify the requested `investmentId` belongs to `uid(req)` (query `MutualFundTransactionRepository.findByUserIdAndInvestmentIdOrderByDateDesc(...)` or verify against `FinancialProfileRepository.findByUserId(uid(req))`).

#### 1.5 Existing Data Migration (`dummy-local-dev` -> Google User)
- Any portfolio data currently stored in Atlas under the `dummy-local-dev` user (`dev@networth.local`) will not automatically appear under a newly created Google user unless migrated.
- Plan options during cutover:
  - **Recommended:** In `OAuth2SuccessHandler` (or a one-time MongoDB script), if a matching `email` isn't found and `MIGRATE_DUMMY_USER_EMAIL` matches the logging-in Google email, update the existing `dummy-local-dev` `UserDocument` in place (`googleId`, `email`, `firstName`, `lastName`, `avatarUrl`) so all existing `financial_profiles`, `snapshots`, `mutual_fund_transactions`, and `mcp_api_keys` remain linked to the same `userId`.

---

### Phase 2 — Frontend Production Updates (`frontend/`)

1. **`frontend/vercel.json` [NEW]:**
   ```json
   {
     "$schema": "https://openapi.vercel.sh/vercel.json",
     "rewrites": [
       { "source": "/(.*)", "destination": "/index.html" }
     ]
   }
   ```
2. **`frontend/src/services/api.js` [MODIFY]:**
   - Set `baseURL: import.meta.env.VITE_API_BASE_URL || '/api'` (preserves local Vite proxy and Docker Nginx).
   - Add request interceptor attaching `Authorization: Bearer <token>` from `localStorage`.
   - Add response interceptor clearing stale token and redirecting to `/login` on `401`.
3. **Auth UI & Context (`frontend/src/`):**
   - Add `AuthContext` / update `useUser.js` to handle unauthenticated state cleanly.
   - Add `LoginPage.jsx` (`/login`) with a "Sign in with Google" button linking to `${BACKEND_ORIGIN}/oauth2/authorization/google`.
   - Add `AuthCallbackPage.jsx` (`/auth/callback`) that reads `?code=...`, calls `POST /api/auth/exchange`, stores the JWT, loads `/auth/me`, and navigates to `/`.
   - Add a **Sign Out** action in the topbar/sidebar (`POST /api/auth/logout` or client token clear + redirect to `/login`).
   - Update `InvestmentsPage.jsx` if needed — Zerodha redirect params (`request_token`, `zerodha_state`) already resolve on `/investments`, which works directly once Kite Developer Console redirect URL is updated to `https://<vercel-app>.vercel.app/investments`.

---

### Phase 3 — Coolify Stack on Oracle ARM64 (`deploy/coolify/`)

Create a dedicated Coolify Compose deployment under `deploy/coolify/` so root `docker-compose.yml` (local dev) stays intact:

1. **`deploy/coolify/docker-compose.yml` [NEW]:**
   - **`casparser-sidecar`:**
     - Builds `./casparser-sidecar` (`Dockerfile`).
     - No public domain/ports (`expose: ["7070"]` on internal Compose network only).
     - `mem_limit: 512m`, healthcheck on `http://localhost:7070/health`.
   - **`backend`:**
     - Builds `./backend` (`Dockerfile`).
     - `depends_on: casparser-sidecar (service_healthy)`.
     - `expose: ["6060"]` (Traefik maps `https://networth-api.duckdns.org` -> `6060`).
     - `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75.0`, `mem_limit: 1024m`.
     - Healthcheck on `http://localhost:6060/api/health`.
   - **`mcp-server`:**
     - Builds `./mcp-server` (`Dockerfile`).
     - `expose: ["8080"]` (Traefik maps `https://networth-mcp.duckdns.org` -> `8080`).
     - `read_only: true`, `tmpfs: ["/tmp"]`, `security_opt: ["no-new-privileges:true"]`, `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75.0`, `mem_limit: 512m`.
     - Uses `MONGO_URI: ${MCP_MONGO_URI}` (read-only Atlas user).
2. **`deploy/coolify/.env.example` [NEW]:**
   Document all Coolify environment variables:
   - `SPRING_PROFILES_ACTIVE=prod`
   - `SWAGGER_ENABLED=false`
   - `MONGO_URI` (Atlas read/write URI)
   - `MCP_MONGO_URI` (Atlas read-only URI for `financial_profiles`, `snapshots`, `mcp_api_keys`)
   - `FRONTEND_URL=https://<vercel-app>.vercel.app`
   - `CORS_ALLOWED_ORIGINS=https://<vercel-app>.vercel.app`
   - `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`
   - `AUTH_ALLOWED_EMAILS=<your-google-email>`
   - `MIGRATE_DUMMY_USER_EMAIL=<your-google-email>` (for first-login migration, then clear)
   - `JWT_SECRET` (minimum 256-bit random secret)
   - `KITE_API_KEY`, `KITE_API_SECRET`
   - `NEWS_AI_BASE_URL`, `NEWS_AI_MODEL`, `NEWS_AI_API_KEY`, `NEWS_REFRESH_CRON`, `NEWS_MAX_ARTICLES_PER_RUN`
3. **Coolify Provisioning Plan (via Coolify API / Dashboard):**
   - Create a new Coolify project (e.g. `networth`) or add a Docker Compose resource under server `jjlau1r6e05iu4kjx7kczaiv` pointing to `jayy2kok/networth` (`master` branch, compose path `/deploy/coolify/docker-compose.yml`).
   - Assign service FQDNs: `backend` -> `https://networth-api.duckdns.org:6060`, `mcp-server` -> `https://networth-mcp.duckdns.org:8080`, `casparser-sidecar` -> no public domain.
   - Ensure Traefik / Coolify upload body limit supports 20 MB CAS PDFs (Traefik has no small default body limit unlike Nginx's 1 MB default, which we will verify in post-deploy testing).

---

### Phase 4 — External Accounts & DNS Configuration Checklist

1. **DuckDNS:**
   - Create `networth-api.duckdns.org` and `networth-mcp.duckdns.org` pointing to the Oracle instance's public IPv4.
   - Verify ports `80/tcp` and `443/tcp` are open in OCI Security List (likely already open for `picklepro.duckdns.org`).
2. **MongoDB Atlas:**
   - Ensure the Oracle instance's static public IP is in Atlas Network Access (remove `0.0.0.0/0` if present).
   - Create/verify a dedicated read-only MongoDB user (`read` on `financial_profiles`, `snapshots`, `mcp_api_keys`) for `MCP_MONGO_URI`.
3. **Google Cloud Console (OAuth 2.0 Client):**
   - Create a Web Application OAuth client.
   - Authorized Redirect URI: `https://networth-api.duckdns.org/login/oauth2/code/google` (plus `http://localhost:6060/login/oauth2/code/google` for local OAuth testing).
4. **Zerodha Kite Developer Console:**
   - Update Redirect URL to `https://networth-api.duckdns.org/api/zerodha/callback`.
5. **Vercel:**
   - Import `jayy2kok/networth`, set **Root Directory** = `frontend`, **Framework Preset** = `Vite`.
   - Set environment variable `VITE_API_BASE_URL=https://networth-api.duckdns.org/api`.
6. **GitHub Actions → Coolify Auto-Deploy (via Tailscale):**
   - [`.github/workflows/deploy-coolify.yml`](../../.github/workflows/deploy-coolify.yml) triggers after `Tests` succeeds on `master` (or via manual `workflow_dispatch`), joins the Tailnet using `tailscale/github-action@v4`, and calls Coolify's `/api/v1/deploy` webhook.
   - Required GitHub repository secrets:
     - `TS_OAUTH_CLIENT_ID` & `TS_OAUTH_SECRET`: Tailscale OAuth client (`auth_keys` scope) authorized for `tag:ci` (or override `vars.TS_TAGS`).
     - `COOLIFY_WEBHOOK_URL`: Coolify resource deploy webhook URL (e.g., `https://picklepro-server.gazella-map.ts.net/api/v1/deploy?uuid=<resource-uuid>&force=false`).
     - `COOLIFY_API_TOKEN`: Coolify API token with `deploy` permission.
7. **Token Hygiene:**
   - Revoke/rotate the Coolify API token that was shared during planning once Coolify setup is finished.

---

## 5. Verification Plan

### Local Pre-Deploy Verification
- `cd backend; mvn test` — unit & embedded-Mongo integration tests including new JWT, Google OAuth allowlist, CORS, and `getTransactions` ownership tests.
- `cd mcp-server; mvn test` — existing MCP tests pass.
- `cd frontend; npm ci; npm run build` — clean Vite production build.
- `docker compose build; docker compose up -d` — confirm local `dev` profile still works end-to-end.

### Post-Deploy Production Verification
1. **Unauthenticated Security Gate:**
   - `GET https://networth-api.duckdns.org/api/profile` (no token) -> `401 Unauthorized`.
   - `GET https://networth-api.duckdns.org/swagger-ui.html` -> `404` (`SWAGGER_ENABLED=false`).
   - `casparser-sidecar` (`:7070`) unreachable from public internet.
2. **Google OAuth + Allowlist:**
   - Sign in on `https://<vercel-app>.vercel.app` with non-allowlisted Google account -> rejected (`403`).
   - Sign in with allowlisted Google account -> JWT issued, existing portfolio data visible, zero CORS errors in browser DevTools.
3. **End-to-End Core Flows:**
   - Upload a CAS PDF (>5 MB if available, up to 20 MB) on `/investments` -> `backend` -> `casparser-sidecar` -> MongoDB Atlas succeeds.
   - Trigger Zerodha sync -> Kite redirects back to `https://<vercel-app>.vercel.app/investments` and sync completes.
   - Generate an MCP API key in **Settings -> MCP access** and test `POST https://networth-mcp.duckdns.org/mcp` with valid and invalid `Authorization: Bearer <key>` headers.
