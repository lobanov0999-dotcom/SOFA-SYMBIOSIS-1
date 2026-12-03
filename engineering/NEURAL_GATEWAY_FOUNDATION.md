# SOFA Neural Gateway — local-key architecture

Status: architecture correction for the first real neural conversation. This document does not claim that a model is connected yet.

## Goal

Connect SOFA to a hosted neural model while keeping the provider API key under the owner's local control on the Android device. The Android app must never embed a shared key in source code, APK resources, Gradle configuration, or repository files.

The first milestone is deliberately narrow: one user-approved text request is assembled locally, passes through a local policy gate, and is sent directly from the device to the provider API over HTTPS. The response returns to the app. No autonomous actions, background uploads, journal export, or model-controlled core changes are in scope.

## Architecture

```
Android SOFA app
  |
  +-- Local Key Vault
  |     Android Keystore wrapping key
  |     encrypted provider credential in app-private storage
  |
  +-- Local Gateway / Policy Gate
  |     user consent + request preview
  |     data minimization + size/rate controls
  |     no automatic journal/CORE-10 export
  |
  +-- Provider API Connector
        HTTPS directly from device
        Authorization header created only at request time
        |
        v
      OpenAI Responses API
        |
        v
      response -> local UI / optional local history
```

The word "Gateway" here primarily means the local policy-controlled boundary inside SOFA, not a server that holds the user's provider key. A separate server can be added later for optional services, but it must not require moving the provider key off the device.

## Local key storage model

1. Generate a random Android Keystore AES key (AES-GCM, non-exportable where supported).
2. Obtain the provider API key from the owner through a protected setup screen; never place it in source, logs, clipboard history by default, or analytics.
3. Encrypt the provider key using the Keystore key with a fresh random IV and authenticated metadata.
4. Store only ciphertext, IV, and version metadata in app-private storage. Exclude this secret material from Android backup/device transfer.
5. Decrypt only immediately before constructing the HTTPS request; keep plaintext lifetime as short as practical and never persist plaintext.
6. Provide explicit replace/revoke controls and a clear state when Keystore material becomes unavailable. Fail closed; do not silently erase user data or invent a replacement key.
7. Never claim the key is impossible to extract. A compromised/rooted device or runtime instrumentation may access a credential while the app is using it. Recommend a provider project key with strict spending limits and rotation.

A local key vault protects a key at rest; it does not make a mobile client a trusted secret boundary. Provider-side spend limits and key rotation remain necessary.

## Request policy

- Require an explicit user action for each initial request.
- Show the exact text/context that will leave the phone.
- Send only the current message and context explicitly selected for that request.
- Do not automatically send SQLite journal entries, notes, CORE-10 state, device identifiers, or health information.
- Do not log message bodies, API keys, authorization headers, or personal data.
- Use HTTPS only, bounded request size, timeouts, and local request throttling.
- Handle provider authentication, quota, and network errors without exposing secret values.
- No tools or model-executed actions in the first milestone.
- Local journal and CORE-10 continue working offline.

## Model API

Use the OpenAI Responses API. The device connector sends an authenticated HTTPS request to `POST /v1/responses` with a configured model and the user-approved input. Keep the model identifier configurable in app settings; do not silently change it.

Official references:
- API overview and authentication: https://developers.openai.com/api/reference/overview
- Responses create: https://developers.openai.com/api/reference/resources/responses/methods/create
- API key safety: https://developers.openai.com/api/docs/guides/api-keys

## Separate server prototype

The `gateway/` server code in this branch is an optional isolated adapter/test harness, not the production path for the user's local-key architecture. It must not become a mandatory proxy that stores or receives the user's personal provider key. If retained for development, use only disposable test credentials and never deploy it as a public unauthenticated relay.

## Milestones

### N0 — local key and request contract
- Define key vault lifecycle, consent UX, request schema, error mapping, and data minimization.
- Keep Android offline and CORE-10 unchanged until the owner approves the network integration change.

### N1 — local vault and provider connector
- Implement Android Keystore-backed encrypted key storage.
- Implement direct HTTPS Responses API connector.
- Unit-test request construction, response parsing, missing/invalid key, timeout, provider errors, and secret redaction.
- Keep real paid API calls out of CI.

### N2 — owner-controlled neural chat
- Add a visible setup screen for the owner's API key and provider/model settings.
- Add INTERNET permission only in the reviewed Android integration change.
- Show request preview and explicit send action.
- Never bundle credentials in the APK or use a shared hardcoded gateway token.
- Keep all local features working when disconnected.

### N3 — opt-in conversation context
- Add user-visible context selection; preview every item before sending.
- Keep health data and journal entries excluded unless separately selected for a specific request.
- Provide controls to clear local conversation history.

### N4 — tools and voice
- Add tools only behind explicit capabilities and per-action confirmation.
- Add voice using a separate reviewed audio transport and privacy model.

## Non-regression gates

- No changes to CORE-10 behavior or phase mapping.
- No silent database schema or journal migration.
- No automatic journal/cloud synchronization.
- No provider key in source, APK resources, build config, logs, or repository.
- No claim that Android Keystore prevents extraction on a compromised device.
- No claim of end-to-end encryption unless implemented and independently verified.
- A successful mock test is not evidence of live provider connectivity.
- A server prototype is not a working Android integration.

## Definition of done for N1

- Keystore-backed encrypted key vault with failure-safe lifecycle.
- Provider connector using HTTPS and short-lived in-memory plaintext.
- Tests for request/response handling, failure modes, and secret redaction.
- No secrets in logs or build artifacts.
- Android app remains offline until the owner approves the N2 network integration.
