# Zerodha Per-User Credentials — Design & Implementation Plan

> **Status:** ✅ **Implemented & E2E verified** (2026-12): OpenAPI contract, MongoDB
> `zerodha_credentials` document + repository, AES-256-GCM crypto service, per-user
> `ZerodhaService`/`ZerodhaController`, env/config cleanup, Settings & Investments UI with
> step-by-step free Kite Personal guide, backend/frontend gates, and Docker browser E2E
> verification. See [architecture.md](../architecture.md) §7.2.

## 1. Problem

Zerodha login-url and sync previously read a single server-level `KITE_API_KEY` /
`KITE_API_SECRET` from the environment, so every user of the deployment shared one developer
app (and the feature was unusable unless the operator set those env vars). Requirement: each
user configures **their own** Kite Connect API Key and Secret in Settings; the server must
never fall back to a shared key.

## 2. Design

```mermaid
flowchart LR
    FE[Settings UI] -->|PUT /api/zerodha/credentials| C[ZerodhaController]
    C -->|saveCredentials userId,key,secret| S[ZerodhaService]
    S -->|encrypt AES-256-GCM| X[CredentialCryptoService]
    S -->|upsert masked doc| R[(zerodha_credentials)]
    FE -->|GET /api/zerodha/credentials| C
    C -->|getCredentialStatus| R
    FE -->|GET login-url / POST sync| Z[ZerodhaService]
    Z -->|findByUserId + decrypt| R
    Z -->|503 if absent / 422 if decrypt fails| FE
    Z -->|KiteConnect| K[kite.zerodha.com]
```

**Encryption at rest (Option A, no new mandatory env var).**

- `zerodha_credentials`: one document per user (`userId` unique), fields
  `encryptedApiKey`, `encryptedApiSecret`, `apiKeyMasked`, `createdAt`, `updatedAt`.
- `CredentialCryptoService`: `AES/GCM/NoPadding`, fresh 12-byte `SecureRandom` IV per value,
  128-bit auth tag, ciphertext `v1:<base64(iv || ciphertext)>`. Key = SHA-256 of
  `"zerodha-credentials-v1:" + secret`.
- `app.crypto.secret` resolves
  `${APP_ENCRYPTION_KEY:${JWT_SECRET:dev-only-insecure-secret-change-me-at-least-32-bytes}}`,
  so existing deployments need no new variable (set `APP_ENCRYPTION_KEY` to isolate the key).

**API contract** (`backend/api/networth-api.yaml`, `Zerodha` tag):

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/zerodha/credentials` | `200 ZerodhaCredentialStatus {configured, apiKeyMasked, updatedAt}`; demo always `{configured:false}` |
| `PUT` | `/api/zerodha/credentials` | `200 ZerodhaCredentialStatus`; `400` blank/whitespace; `403` demo |
| `DELETE` | `/api/zerodha/credentials` | `204`; `403` demo |

**Failure semantics.** No stored credentials → HTTP `503` ("…add them in Settings first").
Stored ciphertext that cannot be decrypted → `422` ("…re-save them in Settings"). Kite
`401/403` → `401` ("…check your API Key and API Secret in Settings…"). The callback stays
stateless and shared; the user is identified only by the JWT on `sync`.

## 3. Configuration cleanup

Removed `KITE_API_KEY` / `KITE_API_SECRET` from `application.yml`, `docker-compose.yml`,
`deploy/coolify/docker-compose.yml`, and `.env.example`. Added the optional
`APP_ENCRYPTION_KEY` entry (empty in compose, commented in `.env.example`).

## 4. Tests

- `CredentialCryptoServiceTest` — round-trip, unique IVs, bad prefix/Base64, tampered
  ciphertext, wrong key.
- `ZerodhaServiceTest` — per-user credential resolution, 503 missing, 422 decrypt failure,
  401 Kite auth hint, save/mask/upsert (id/createdAt preserved)/delete, blank/whitespace 400.
- `ZerodhaControllerTest` — userId-scoped login-url, credentials GET/PUT/DELETE, demo guards.
- `SecurityIntegrationTest` — JWT required, demo 403 on PUT/DELETE, demo GET
  `{configured:false}`, demo reset wipes credentials.
