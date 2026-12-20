# NetWorth — Documentation Index

All documentation lives in this `docs/` folder (per [AGENTS.md](../AGENTS.md)); planning
documents go in `docs/plans/`. Read these first and keep them in sync with code:

| Document | Purpose |
|---|---|
| [`design.md`](design.md) | End-to-end UX design spec: theme architecture (dark/light parity), tokens, typography, component inventory, screen specs, metrics/data contracts, review findings, canonical sample dataset, Stitch update status. |
| [`architecture.md`](architecture.md) | System design, backend/frontend/MCP/deployment architecture, integration flows (Mermaid). |
| [`requirements.md`](requirements.md) | Functional & non-functional requirements with implementation status (✅/🚧/⬜). |
| [`ERD.md`](ERD.md) | MongoDB schema, entity relationships, indexes, constraints (Mermaid `erDiagram`). |
| [`analytics.md`](analytics.md) | Usage & adoption analytics: Umami setup, metric mapping, event catalogue, SQL/Atlas runbooks. |
| [`TODO.md`](TODO.md) | Open work, active milestones, quality debt, recently completed. |
| [`../backend/api/networth-api.yaml`](../backend/api/networth-api.yaml) | OpenAPI 3.0 contract — the authoritative REST surface (also served as Swagger UI). |
| [`AGENTS.md`](../AGENTS.md) | Engineering standards, testing gates, Git/branch workflow, Orca orchestration. |

## Setup & operational guides

- [`mcp-client-setup.md`](mcp-client-setup.md) — running the MCP server locally, connecting Hermes, and the Oracle deployment notes.
- [`analytics.md`](analytics.md) — standing up self-hosted Umami and reading the adoption/repeat/metrics via its dashboards + SQL runbook.

## Plans (`docs/plans/`)

Only **open** plans are kept here; completed plans are removed once their outcome is folded into
the living docs and [`TODO.md`](TODO.md) → *Recently completed*. Each remaining file carries a
status header. Reference it before starting related work, then tick items in [`TODO.md`](TODO.md).

| Plan | Status |
|---|---|
| [`ai-portfolio-mcp-plan.md`](plans/ai-portfolio-mcp-plan.md) | 🚧 Partially implemented (MCP server + keys live; client proof & monitoring pending) |
| [`goals-linked-asset-attribution-design.md`](plans/goals-linked-asset-attribution-design.md) | ✅ Implemented (2026-12-20, Issue #37) — retained as the approved design reference for the two-pass waterfall; outcome folded into [requirements.md](requirements.md) §2.11 and [architecture.md](architecture.md) §4.5.1 |

