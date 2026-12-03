# SOFA Neural Gateway — implementation foundation

Status: design baseline for the first real neural conversation. This document does not claim that a model is connected yet.

## Goal

Add a provider-backed neural conversation to SOFA without turning the Android APK into a secret-bearing public client and without changing CORE-10 or the local journal.

The first milestone is deliberately narrow: one user-approved text request enters a separately deployed gateway, the gateway calls the OpenAI Responses API, and the answer returns to the app. No autonomous actions, background uploads, journal export, or model-controlled core changes are in scope.

## Architecture

```
Android SOFA app
  |  explicit user action; minimum text only
  |  HTTPS + app-to-gateway authentication
  v
SOFA Gateway (separate server)
  |  server-side OPENAI_API_KEY
  |  HTTPS Bearer authentication
  v
OpenAI Responses API
  |
  v
Gateway response -> Android UI
```

The Android app remains local-first. Its manifest must not gain INTERNET permission until the owner explicitly approves a reviewed mobile-networking change. The existing local-only APK therefore remains offline while the server-side gateway can be developed and tested independently.

## Security and privacy requirements

1. Never put an OpenAI API key in the APK, source repository, Android resources, build config, logs, or client-side settings.
2. Store the provider key only in the gateway's server-side secret manager/environment.
3. Require a separate gateway credential or authenticated session for every client request. Do not expose an unauthenticated relay to the public internet.
4. Use HTTPS only. Reject plaintext transport.
5. Send only the current message and the minimum explicitly approved context. Do not automatically send the SQLite journal, notes, CORE-10 state, device identifiers, or health data.
6. First milestone is stateless: do not persist prompts/responses at the gateway and do not use provider-side conversation state by default. Make retention behavior explicit before enabling any stateful feature.
7. Do not log message bodies, API keys, authorization headers, or personal data. Operational logs may contain request IDs, status, latency, and bounded error categories.
8. Apply request-size limits, timeouts, rate limits, spend limits, and abuse controls before public deployment.
9. Fail closed when authentication, consent, provider configuration, or network security checks fail.
10. Do not add model tools or execute model-generated actions in the first milestone. Tool execution requires a separate permission model and owner confirmation.

## Model API

Use the OpenAI Responses API for new work. The gateway sends a server-side authenticated HTTPS request to `POST /v1/responses` with an explicitly selected model and the user-approved input. Keep the model identifier configurable on the server; do not silently change it at runtime.

Official references:
- API overview and authentication: https://developers.openai.com/api/reference/overview
- Responses create: https://developers.openai.com/api/reference/resources/responses/methods/create
- API key safety: https://developers.openai.com/api/docs/guides/api-keys

## Milestones

### N0 — gateway contract and threat model
- Define request/response schema, authentication boundary, consent behavior, error mapping, and data minimization.
- Keep Android offline and CORE-10 unchanged.

### N1 — isolated server prototype
- Implement health and chat endpoints in a separate server component.
- Read provider and gateway secrets from environment/secret manager only.
- Add unit tests for missing credentials, unauthorized callers, oversized input, provider errors, timeouts, and successful response parsing.
- Ensure request/response bodies are not written to logs.
- Run locally with a mock provider in CI; never require a real paid API call in CI.

### N2 — owner-controlled device connection
- Add a visible connection/consent screen.
- Add INTERNET permission only in a reviewed change after the server has authentication, HTTPS, rate limits, and secret management.
- Never bundle a shared gateway secret in the APK. Use a user-bound session or short-lived token issued by a trusted authentication flow.
- Keep local features working when disconnected.

### N3 — conversation context
- Add opt-in, user-visible context selection. Context is previewed before sending.
- Keep health data and journal entries excluded unless separately selected for a specific request.
- Provide clear controls to clear local conversation history.

### N4 — tools and voice
- Add tools only behind explicit capabilities and per-action confirmation.
- Add voice using a separate reviewed audio transport and privacy model.

## Non-regression gates

- No changes to CORE-10 behavior or phase mapping.
- No silent database schema or journal migration.
- No automatic journal/cloud synchronization.
- No API key or gateway master secret in client code.
- No claim of end-to-end encryption unless implemented and independently verified.
- A successful mock test is not evidence of live provider connectivity.
- A server prototype is not a working Android integration.

## Definition of done for N1

- Reproducible local server startup instructions.
- Passing unit tests with mocked provider calls.
- Secret scanning and log-redaction tests.
- Clear deployment instructions for HTTPS and secret injection.
- Android app remains unchanged and offline until N2 is separately reviewed.
