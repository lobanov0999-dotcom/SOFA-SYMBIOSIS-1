# SOFA Neural Node — self-hosted intelligence architecture

Status: implementation target for the private neural node. This document describes the architecture and does not claim that a server has been deployed or a model trained.

## Goal

SOFA owns its identity, policy, memory format, and routing layer. A self-hosted open-weight model supplies inference on a server controlled by the owner. External model APIs are optional adapters, not the system's foundation or identity.

The server-side model runtime should not require the owner's personal identity to perform inference. Use a private network and pseudonymous service credentials where lawful and practical. This is privacy minimization, not guaranteed anonymity from the hosting provider or a compromised server.

## Architecture

```
SOFA Android
  |  local CORE-10, journal, memory, owner approvals
  |  private authenticated tunnel (future Android integration)
  v
SOFA Gateway
  |  authentication, authorization, request limits
  |  data minimization, no prompt-body logging
  |  provider-neutral inference interface
  v
Self-hosted Ollama runtime (loopback only)
  |
  v
Owner-selected open-weight model
```

A self-hosted model removes the external model API provider from the inference path. It does not remove the hosting provider, network operator, or server administrator from the infrastructure trust boundary.

## Model backend

The Gateway selects a backend through `SOFA_MODEL_BACKEND`:
- `ollama` (default): local Ollama runtime on server loopback. Requires `OLLAMA_MODEL`.
- `openai` (optional): external Responses API adapter, requiring both `OPENAI_API_KEY` and `OPENAI_MODEL`. This is not required for the private-node design.

The Ollama endpoint is intentionally restricted to `127.0.0.1` or `localhost` in the current prototype. Ollama's native API has no authentication boundary in this deployment; do not expose port 11434 publicly or directly to a phone. The SOFA Gateway is the only intended access point.

## Local ownership and privacy

- Keep CORE-10, journal, and personal memory on the device by default.
- Send only the current user-approved prompt to the private node.
- Never attach journal entries, CORE state, device identifiers, location, or health data automatically.
- Do not log prompt/response bodies, authorization headers, API keys, or personal identifiers.
- Use WireGuard or a comparable authenticated private network for device-to-node traffic.
- Use host firewall default-deny, restricted SSH, security updates, encrypted disks/backups, and a documented recovery process.
- Hosting providers may still see account/billing information, server IP, traffic metadata, timing, and resource use. A privileged host administrator or compromised host may inspect runtime memory and storage.
- Do not claim perfect anonymity, end-to-end secrecy from the host, or immunity from a compromised device.

## Key handling

The private-node design does not require a personal external model API key. The device and Gateway still need authentication credentials to authorize access; these must be unique, revocable, scoped, and stored securely. Never use a shared hardcoded token in an APK or repository.

If an optional external provider is enabled, keep its credential in the approved secret store for that deployment. It must not be silently enabled as a fallback.

## Milestones

### P0 — self-hosted runtime scaffold
- Add a loopback-only Ollama Compose service.
- Add a Gateway Ollama adapter and tests.
- Document private-network topology and trust limitations.

### P1 — server hardening and model validation
- Select an open-weight model after licence/provenance review.
- Pin the model runtime image and model digest/version.
- Benchmark quality, latency, memory/VRAM, and power on actual hardware.
- Configure WireGuard, firewall, TLS where needed, gateway authentication, rate limits, backups, and minimal operational logs.
- Verify no prompt content leaves the node during inference.

### P2 — Android integration
- Add an owner-controlled server pairing flow and revocable device credentials.
- Add a request preview and explicit send action.
- Add Android network permission only in a separate reviewed change.
- Preserve offline local operation and never sync journal/CORE automatically.

### P3 — memory and tools
- Define an owner-controlled SOFA memory format and encrypted storage.
- Keep remote model output untrusted and non-executable.
- Require explicit owner confirmation for every external side effect and every CORE change.

## Non-regression gates

- Do not change CORE-10 state progression, EMA coefficients, thresholds, or phase mapping.
- Do not alter the existing SQLite journal schema without a separately reviewed migration.
- No automatic journal/CORE upload.
- No public exposure of Ollama's native API.
- No real user traffic until model provenance, authentication, network isolation, backup/restore, and privacy tests pass.
- A passing mock test is not evidence of a deployed or operational model.
