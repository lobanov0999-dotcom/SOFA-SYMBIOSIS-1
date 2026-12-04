# SOFA cloud adapter contract — V0

Status: interface contract only. No cloud provider is configured, no network client is included, and no request is sent by this change.

## Can SOFA connect to different clouds?

Yes, provided the service exposes a usable API and permits the intended client access. The design uses one provider-neutral interface and a separate adapter per provider. A provider that supports a common OpenAI-compatible chat API may need only a small adapter, but compatibility is not complete or identical across vendors; streaming, tool calls, vision, embeddings, error formats, and authentication must be tested individually.

## Owner-controlled routing

- Local inference remains the default.
- Remote inference is disabled until the owner configures a provider.
- Each remote request must be approved for a specific provider, model, and data scope.
- Data scopes are explicit: current prompt, selected memory, attached files, attached media.
- No automatic cloud fallback when local inference fails.
- UI must clearly show provider/model and the exact data being sent before approval.
- API credentials must be stored in Android Keystore-backed storage, never in source, Git, logs, prompts, or exported journal.
- Endpoint must use HTTPS; credentials must not be embedded in its URL.
- A provider adapter must implement timeouts, cancellation, response-size limits, error handling, and a privacy review.
- Provider-specific capabilities must be declared rather than assumed.

## Added interface

`engineering/android/CloudModelProvider.kt` defines provider config, request scopes, explicit consent, result, and the provider interface. It does not implement HTTP or transmit data.

## Current status

Local adapter contract and cloud adapter contract are now separate. Neither is a working inference backend yet. The next implementation step is a local runtime proof on the Xiaomi, then an optional provider adapter behind an owner-confirmation screen. CORE-10 remains untouched.
