# Hermes MCP setup

This implementation provides the plan's first client target: Hermes. It is a **read-only**
portfolio MCP service. It does not fetch market news, schedule Hermes, or send alerts; those
remain Hermes responsibilities.

Current tools (owner-scoped, bounded): `getFinancialSummary`, `getPortfolioHoldings`,
`getNetworthHistory`, and `getFinancialGoals` (Issues #34/#37: goals with INR-normalized funded
%, required monthly contribution, status, projected completion, and linked-asset allocation
outputs). `getFinancialGoals` returns a response-level `autoAssignGoals` flag and
`unallocatedInvestmentsInr` (investment INR left after manual links and the auto-assign
waterfall), and per goal: `fundedPct`, `requiredMonthlyContribution`, `status`,
`projectedCompletion`, `monthsRemaining`, plus the allocation fields
`manualAllocatedInr`, `autoAllocatedInr`, `effectiveCurrentInr`, `fundingMode`
(`MANUAL_LINKS` · `AUTO_ASSIGNED` · `MIXED` · `MANUAL_FALLBACK`) and a resolved
`allocations[]` array of `{assetType, assetId, name, allocationMode (MANUAL|AUTO),
allocationPct, allocatedAmountInr, assetCurrentValueInr}` items — manual links first, then
waterfall slices. These mirror `GoalAllocationEngine` in the backend, so the MCP's derived
metrics match the app. See [`architecture.md`](architecture.md) §4.5.1 for the two-pass
algorithm.

## Local development

1. Set `MONGO_URI` in the root `.env` to the remote MongoDB connection URI, including the
   database name, then start the Networth services. Optionally set `MCP_MONGO_URI` to a separate
   read-only URI for the same database; otherwise the MCP service uses `MONGO_URI`.
2. Open **Settings → MCP access**, create a `Hermes` key, and copy the displayed secret once.
3. From `mcp-server/`, with `MONGO_URI` pointing at the same database, run
   `mvn spring-boot:run`. Do not commit or share the URI if it contains credentials.
4. Configure Hermes to use `http://localhost:8080/mcp` with an
   `Authorization: Bearer <copied-key>` header. Store the key in Hermes' secret store, never in a
   prompt, URL, config committed to Git, or log.

## Deployed endpoint

Production runs the MCP service in the Coolify stack on Oracle ARM64 behind Traefik TLS (see
[architecture.md](architecture.md) §6/§8). Point Hermes at
`https://networth-mcp.duckdns.org/mcp` with the same `Authorization: Bearer <key>` header. The
service reads Atlas through the dedicated read-only `MCP_MONGO_URI` user.

## Oracle deployment template

`deploy/oracle/` contains sanitized Nginx/Docker templates only (production uses
`deploy/coolify/`). Before deploying from the templates:

- Set a stable DuckDNS name and obtain a valid TLS certificate.
- Build and publish an immutable `mcp-server` image; set its reference in the private `.env`
  file.
- Create a distinct Atlas reader role for the MCP service. It needs reads on `financial_profiles`,
  `snapshots`, `mcp_api_keys`, and `users` (the owner's expected-return setting for goal
  projections); it must not write or create indexes.
- Allow-list only Oracle's and the home server's current egress IPs in Atlas. Do not use
  `0.0.0.0/0`.
- Keep the MCP application port private; expose only Nginx HTTPS.
- Test a real Hermes connection, tool discovery, rejection of expired/revoked credentials, and
  no-write DB permissions before enabling schedules.

## Current limitation

Key management (`/api/mcp-keys`) is JWT-protected and owner-scoped in the `prod` profile
(verified Google identity required) and falls back to the seeded dev user only under the `dev`
profile. Keep `/api/mcp-keys` behind the authenticated API — it is not designed for multi-user
tenancy; enabling key management for multiple users or public access needs real multi-user
ownership semantics (see [architecture.md](architecture.md) §4.2 and
[`McpApiKeyController`](../backend/src/main/java/com/networth/controller/McpApiKeyController.java)).
