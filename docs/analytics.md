# NetWorth — Usage & Adoption Analytics

Answers the owner's adoption questions with a **self-hosted Umami** instance running beside the
backend on the Coolify/Oracle stack, plus the existing MongoDB data for immediate lookbacks.

See [architecture.md §4.6](architecture.md) for how events flow, and
[requirements.md §2.9](requirements.md) for the requirement status.

## 1. What gets answered

| Question | Source |
|---|---|
| Unique users logged in (all-time / per period) | Umami Events page — `login` event, distinct `distinct_id` |
| Logged in today / this week / this month | `login` events bucketed by day/week/month (dashboard or SQL runbook) |
| **Returning logins** (≥2 distinct login days) | Umami **Returning visitors** metric + `login` events keyed by the same stable session across days |
| How many imported a CAS | `cas_import_completed` unique users · cross-check: `financial_profiles.investments[].source == "CAS_IMPORT"` |
| How many imported Zerodha | `zerodha_sync_completed` unique users · cross-check: `zerodha_credentials` |
| **Repeat importers** (≥2 successful imports) | SQL runbook over Umami's Postgres `event`/`session` tables (below) |
| **Month-over-month retention** | SQL runbook (Umami has no built-in cohort table) |
| Page views, unique/returning visitors, referrers, devices | Umami dashboard (frontend tracker, authenticated real users only) |

## 2. How events flow

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant FE as React SPA (Vercel)
    participant BE as backend :6060
    participant UM as Umami :3000 (Coolify)
    participant PG as Umami Postgres

    Note over FE,BE: Authoritative adoption events (server-side, fire-and-forget)
    U->>BE: Google OAuth login
    BE->>BE: OAuth2SuccessHandler → AnalyticsEventService.trackLogin(userId)
    BE-->>UM: POST /api/send {type:event, payload:{website, hostname, url, id, name:login}}

    U->>BE: CAS import / Zerodha sync
    BE->>BE: trackCasImport / trackZerodhaSync (success|failed)
    BE-->>UM: POST /api/send {..., name:cas_import_completed}

    Note over FE,UM: Traffic context (frontend tracker, real users only)
    BE-->>FE: authed (non-demo) session
    FE->>FE: utils/analytics.js → inject {VITE_UMAMI_URL}/script.js
    FE-->>UM: page views, history navigation (auto-track)
```

- **Source of truth is the backend events.** The frontend tracker only adds traffic context; the
  adoption numbers come from `login` / `cas_import_completed` / `cas_import_failed` /
  `zerodha_sync_completed` / `zerodha_sync_failed`.
- **Identity is pseudonymous and stable**: `payload.id` (Umami's `distinct_id`) = a
  version-5 UUID derived from SHA-256(`"networth.analytics" + userId`) in `AnalyticsEventService`.
  A user's events chain into one Umami visitor across days with **no email or financial data**
  leaving the app.
- **Fire-and-forget**: delivery runs on a virtual thread with bounded 5 s timeouts and a
  catch-all — an Umami outage can never break login/import/sync (`analyticsEventService` is a
  no-op when unconfigured). A standard browser `User-Agent` header is sent because Umami's
  `/api/send` `isbot` filter silently drops Java's default agent.
- **Demo/private excluded**: the demo OAuth path never fires `login` (demo signs in via
  `POST /api/auth/demo`, not `OAuth2SuccessHandler`), CAS/Zerodha are 403-blocked for demo via
  `DemoActionGuard`, and the frontend tracker is not loaded for demo sessions.

## 3. Event catalogue (where each is fired)

| Event | Fired from | Notes |
|---|---|---|
| `login` | `OAuth2SuccessHandler.onAuthenticationSuccess` | after user resolution; **not** fired for demo `/api/auth/demo` logins |
| `cas_import_completed` / `cas_import_failed` | `CasImportController.importCasInternal` | covers **manual and auto** imports (both share this path); a sidecar outage (503, burst budget preserved) fires **no** event |
| `zerodha_sync_completed` / `zerodha_sync_failed` | `ZerodhaService.syncPortfolio` | no event when credentials are unconfigured (503 before any attempt) or fail to decrypt (422) |

Frontend: `src/utils/analytics.js` injects `{VITE_UMAMI_URL}/script.js` with
`data-website-id={VITE_UMAMI_WEBSITE_ID}` once for **authenticated, non-demo users**; Umami
auto-tracks page views and history navigation. Nothing loads when either VITE var is unset.
Because sign-out is an in-SPA navigate (no page reload), the script's auto-track listeners
would otherwise survive a following demo login in the same tab — so sends are also gated at
**send time** via Umami's `data-before-send` hook (`networthUmamiBeforeSend`), which drops the
payload while the current session is a guest or the demo account. Verified on prod: real
login → sign-out → demo produces no events, while the real session's `login` + pageviews land.

## 4. Deployment

1. **Add the services** (`deploy/coolify/docker-compose.yml`): `umami`
   (`ghcr.io/umami-software/umami:latest`, expose :3000, `mem_limit: 512m`) and `umami-db`
   (postgres:16-alpine, named volume `umami-db-data`, healthy-gated `depends_on`). The official
   image runs its schema migrations on startup. Adds ~1 GB disk / ~0.5 GB RAM to the Oracle box.
2. **Env** (`deploy/coolify/.env.example`): `UMAMI_APP_SECRET` (required by Umami v3; generate
   with `openssl rand -hex 32`), `UMAMI_DB_DATABASE`, `UMAMI_DB_USER`, `UMAMI_DB_PASSWORD`,
   `ANALYTICS_UMAMI_URL` (use `http://umami:3000` inside the compose network to avoid hairpin
   NAT, or the public DuckDNS origin), `ANALYTICS_UMAMI_WEBSITE_ID`. Backend also reads
   `ANALYTICS_HOSTNAME` (defaults to the host parsed from `FRONTEND_URL`, so usually unset).
   **When `ANALYTICS_UMAMI_URL` or `ANALYTICS_UMAMI_WEBSITE_ID` is unset, nothing is sent.**
3. **Route**: create a new DuckDNS host → :3000 with TLS in Coolify (mirror the API/MCP host
   pattern). **Deployed as `networth-analytics.duckdns.org`** — note the plain
   `analytics.duckdns.org` subdomain is owned by a third party and cannot be claimed. DuckDNS
   free tier caps an account at **5 domains**; `networth-analytics` was created under the
   `jayraj.miniyar@gmail.com` DuckDNS account (the primary `jayy2kok@gmail.com` account is at
   its 5/5 cap). Umami has its **own admin username/password** — do not share it; the dashboard
   is owner-only via the login. The admin password was set on first login (default
   `admin`/`umami` forced a change) and is stored at `C:\tmp\umami\umami-admin-pw.txt` on the
   owner's machine — move it into a password manager and delete the file.
4. **First-run**: open the dashboard, create admin → **Settings → Websites → Add website**
   ("NetWorth", domain = frontend origin), copy the generated website id into
   `ANALYTICS_UMAMI_WEBSITE_ID` and `VITE_UMAMI_WEBSITE_ID`.
5. **Frontend**: set `VITE_UMAMI_URL` / `VITE_UMAMI_WEBSITE_ID` in the Vercel project env and
   redeploy (the values are baked in at build time by Vite).

## 5. Verifying it works

1. Log in with the real Google account → Umami Events → `login` appears within a few seconds.
2. CAS import a PDF → `cas_import_completed`; wrong password → `cas_import_failed`.
3. Zerodha sync → `zerodha_sync_completed`.
4. Log in as **demo** → **no** `login` event (and CAS/Zerodha stay 403 for demo).
5. Same Google account on a **second day** → Umami "Returning visitors" metric increments.
6. Cross-check event counts vs. live DB with the lookback queries (§7).

## 6. SQL runbook (Umami Postgres)

For repeat importers and monthly retention, query Umami's own Postgres (via `docker exec -it
[root]-umami-db-1 psql -U umami -d umami` with the credentials from env, or Coolify's DB UI).
Umami's `website_event` table stores each event with `website_id`, `session_id` → `session`
(which stores our pseudonymous UUID in `distinct_id`), `event_type` (`2` = custom event),
`event_name`, and `created_at`:

```sql
-- Repeat importers: distinct users (distinct_id) with ≥2 successful CAS imports
SELECT s.distinct_id AS user_hash,
       COUNT(*) AS imports
FROM website_event e
JOIN session s ON s.session_id = e.session_id
WHERE e.website_id = '<website-id>'
  AND e.event_type = 2
  AND e.event_name = 'cas_import_completed'
  AND s.distinct_id IS NOT NULL
GROUP BY s.distinct_id
HAVING COUNT(*) >= 2;

-- Returning logins: users with ≥2 distinct login days
SELECT s.distinct_id AS user_hash,
       COUNT(DISTINCT e.created_at::date) AS login_days
FROM website_event e
JOIN session s ON s.session_id = e.session_id
WHERE e.website_id = '<website-id>'
  AND e.event_type = 2
  AND e.event_name = 'login'
  AND s.distinct_id IS NOT NULL
GROUP BY s.distinct_id
HAVING COUNT(DISTINCT e.created_at::date) >= 2;

-- Month-over-month retention: users active in month M who are also active in month M+1
WITH monthly AS (
  SELECT s.distinct_id AS user_hash,
         DATE_TRUNC('month', e.created_at) AS month
  FROM website_event e
  JOIN session s ON s.session_id = e.session_id
  WHERE e.website_id = '<website-id>'
    AND e.event_type = 2
    AND e.event_name = 'login'
    AND s.distinct_id IS NOT NULL
  GROUP BY 1, 2
)
SELECT m.month,
       COUNT(DISTINCT m.user_hash) AS active_users,
       COUNT(DISTINCT n.user_hash) AS retained_next_month
FROM monthly m
LEFT JOIN monthly n ON n.user_hash = m.user_hash
  AND n.month = m.month + INTERVAL '1 month'
GROUP BY m.month ORDER BY m.month;
```

## 7. Atlas lookback (existing data, no Umami needed)

Immediate numbers over today's DB, runnable from the Atlas UI (collections → aggregation) or a
dockerized `mongosh` with `MONGO_URI` from `.env`:

- **All-time signups**: `db.users.countDocuments({})`; by month:
  `db.users.aggregate([{$group:{_id:{$dateToString:{format:"%Y-%m", date:"$createdAt"}}, count:{$sum:1}}}])`.
- **Returning users (proxy)**: users whose last known activity
  (`updatedAt` — bumped on every Google login save) is on a different day from `createdAt`:
  `db.users.find({$expr:{$ne:[{$dateToString:{format:"%Y-%m-%d", date:"$createdAt"}}, {$dateToString:{format:"%Y-%m-%d", date:"$updatedAt"}}]}}).count()`.
- **CAS adopters**: `db.financial_profiles.aggregate([{$unwind:"$investments"},{$match:{"investments.source":"CAS_IMPORT"}},{$group:{_id:"$userId"}}]).count()`.
- **Zerodha adopters**: `db.zerodha_credentials.countDocuments({})`.

Note: `updatedAt` only means "signed in again on a later day" for the OAuth save path — it is a
proxy, which is exactly why the forward-looking Umami events exist.

## 8. Decision checkpoint & fallback (Option B)

If after the live spike Umami does not answer the retention questions cleanly, the fallback
(kept design-only, no code) is an in-app analytics page: same recording points write
`user_events` rows to MongoDB and add an owner-gated `GET /api/admin/analytics`
(`app.auth.admin-emails`, defaulting to `AUTH_ALLOWED_EMAILS`) + a React Analytics page
(contract-first OpenAPI, tests, docs). Until that checkpoint, Option B is not built.

## Out of scope

No client heartbeat (decided — 24 h JWTs mean long sessions won't re-login; accepted
undercount), no cohort-table UI, no per-platform dashboards, no changes to the MCP server.