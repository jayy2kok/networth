# NetWorth — Documentation Index

All documentation lives in this `docs/` folder (per [AGENTS.md](../AGENTS.md)); planning
documents go in `docs/plans/`. Read these first and keep them in sync with code:

| Document | Purpose |
|---|---|
| [`design.md`](design.md) | End-to-end UX design spec: theme architecture (dark/light parity), tokens, typography, component inventory, screen specs, metrics/data contracts, review findings, canonical sample dataset, Stitch update status. |
| [`architecture.md`](architecture.md) | System design, backend/frontend/MCP/deployment architecture, integration flows (Mermaid). |
| [`requirements.md`](requirements.md) | Functional & non-functional requirements with implementation status (✅/🚧/⬜). |
| [`ERD.md`](ERD.md) | MongoDB schema, entity relationships, indexes, constraints (Mermaid `erDiagram`). |
| [`TODO.md`](TODO.md) | Pending work, active milestones, quality debt, recently completed. |
| [`../backend/api/networth-api.yaml`](../backend/api/networth-api.yaml) | OpenAPI 3.0 contract — the authoritative REST surface (also served as Swagger UI). |
| [`AGENTS.md`](../AGENTS.md) | Engineering standards, testing gates, Git/branch workflow, Orca orchestration. |

## Setup & operational guides

- [`mcp-client-setup.md`](mcp-client-setup.md) — running the MCP server locally, connecting Hermes, and the Oracle deployment notes.

## Plans & archives (`docs/plans/`)

Each file carries a status header. Reference before starting related work, then tick items in
[`TODO.md`](TODO.md).

| Plan | Status |
|---|---|
| [`zerodha-import-plan.md`](plans/zerodha-import-plan.md) | ✅ Implemented & E2E verified |
| [`zerodha-per-user-credentials-plan.md`](plans/zerodha-per-user-credentials-plan.md) | ✅ Implemented & E2E verified (per-user encrypted Kite credentials + in-app setup guide) |
| [`tailadmin-theme-plan.md`](plans/tailadmin-theme-plan.md) | ✅ Implemented |
| [`ai-portfolio-mcp-plan.md`](plans/ai-portfolio-mcp-plan.md) | 🚧 Partially implemented (MCP server + keys live; client proof & monitoring pending) |
| [`production-deployment-plan.md`](plans/production-deployment-plan.md) | ✅ Deployed & E2E verified (2026-12) |
| [`ui-rewrite-designmd-plan.md`](plans/ui-rewrite-designmd-plan.md) | 🚧 UI rewritten from design.md; review/fix waves in progress (2026-12-07) |
| [`ui-review-w3-review-c.md`](plans/ui-review-w3-review-c.md) | 🔎 Review findings — shell, settings, cross-cutting (12 defects) |
| [`ui-review-w3-visual-a.md`](plans/ui-review-w3-visual-a.md) | 🔎 Review findings — dashboard, investments (11 defects) |
| [`ui-review-w3-visual-b.md`](plans/ui-review-w3-visual-b.md) | 🔎 Review findings — assets, liabilities, budget, news (12 defects) |
| [`user-test-ut-pass-1.md`](plans/user-test-ut-pass-1.md) | ✅ New-user usability pass — F1–F12 fixed & re-verified (2026-12-07) |
| [`fire-savings-pace-plan.md`](plans/fire-savings-pace-plan.md) | ⬜ Planned — Dashboard FIRE savings pace + Coast-aware TVM, EMI & runway formula alignment (2026-12-13) |
| [`cas-import-guide-and-automation-plan.md`](plans/cas-import-guide-and-automation-plan.md) | 🚧 Backend & frontend implemented (rate limiting, PAN retry, `nwc_` auto tokens, guided `CasDropZone` + Gmail Auto-Sync); review & E2E pending (2026-12-13) |
| [`architecture-v1-phased-plan.md`](plans/architecture-v1-phased-plan.md) | 🗄️ Historical — original Phase 1–5 build plan, superseded by [`architecture.md`](architecture.md) |
