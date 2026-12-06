# SOFA SYMBIOSIS 2 — Unified Cloud + Local Architecture

Status: design baseline; Android prototype build verified, cloud/local model link not deployed
Date: 2026-12-06

## Product contract

SOFA is one user-facing assistant with one identity and a synchronized conversation/memory experience. It uses two execution environments:
- Cloud runtime: strongest available multimodal model for complex reasoning, long-context work, and heavy inference.
- Android runtime: local model and local services for offline conversation, private data operations, device integration, and continuity.

These are separate model/runtime instances coordinated by a gateway. They are not literally one set of neural-network weights executing in two places.

## Non-negotiable invariants

1. Preserve the existing CORE-10 implementation and its tests. No core algorithm changes in this project phase.
2. Local-first privacy: device data stays on device unless a specific operation is approved for cloud transfer.
3. Explicit permissions for microphone, camera, files, notifications, and device actions.
4. High-impact actions require confirmation. No silent sending, deleting, purchasing, posting, or changing device settings.
5. Cloud failure must not corrupt local memory or prevent local mode from starting.
6. Sync is encrypted in transit; secrets and API keys are never stored in source control or plain preferences.
7. Be honest about capability and runtime state: show whether cloud/local is connected, which model is active, and whether a task is queued.
8. Background execution follows Android foreground-service, battery, and platform restrictions; never promise uninterruptible operation.

## High-level components

- Android App: chat/voice UI, permission prompts, status dashboard, local controls.
- SOFA Gateway: task router, policy enforcement, model adapters, retry/timeout handling.
- Cloud Model Adapter: provider-neutral interface for remote multimodal inference.
- Local Model Adapter: provider-neutral interface for on-device inference (model selected after device benchmark).
- Memory Service: local SQLite source of truth, versioned records, optional encrypted sync.
- Media Pipeline: image/audio/video ingestion, transcription, OCR, frame sampling, metadata controls.
- Device Bridge: narrow allow-listed Android actions, each permission-gated and user-confirmed as appropriate.
- Audit Journal: append-only records of model choice, data-sharing decisions, tool calls, approvals, and failures.

## Routing policy

1. Classify task by modality, sensitivity, size, and capability need.
2. If sensitive or explicitly local-only, route local.
3. If offline, route local and clearly report reduced capability when relevant.
4. If task exceeds local capability and cloud use is allowed, ask/obtain approval for the exact data scope, then route cloud.
5. If approval is absent, do not upload; offer a local alternative.
6. Never silently fall back from local to cloud.

## Shared identity and memory

A single conversation timeline is presented to the user. Messages and memory items carry origin metadata (local/cloud), timestamps, model/tool provenance, sensitivity label, and sync state. Local SQLite remains authoritative. Cloud sync is opt-in and uses conflict-aware versioning; deletion tombstones propagate only after confirmation.

## Multimodal pipeline

- Text: direct input/output.
- Images: on-device metadata inspection; OCR/vision locally when supported; cloud vision only with consent.
- Audio: Android speech capture with visible recording state; transcription and speech output through replaceable adapters.
- Video: explicit file/camera permission, bounded frame sampling, audio track processing, and clear upload consent.
- No background recording or camera use without an explicit active user action and visible platform indicators.

## Security baseline

- Store provider credentials using Android Keystore-backed encryption; never commit credentials.
- TLS for network traffic; consider application-layer encryption for synced memory.
- Separate local data from cloud payloads; minimize and redact before upload.
- Allow revoke-cloud, clear-local-cache, export, and delete controls.
- Log approvals and transfers without logging secrets or raw sensitive media.

## Delivery milestones

### M0 — Audit and preserve
Inspect current Android source, manifest, storage schema, CORE-10, tests, and build workflow. Establish baseline tests before edits.

### M1 — Runtime shell
Add status model for LOCAL_ONLY / CLOUD_READY / CLOUD_ACTIVE / OFFLINE / ERROR; no model-provider dependency yet.

### M2 — Gateway contracts
Define typed request/response, capability declarations, routing policy, consent envelope, timeouts, and error states.

### M3 — Cloud adapter
Integrate one provider behind the adapter. Keep keys out of the APK and source; use a secure backend/token broker for production.

### M4 — Local model adapter
Benchmark candidate quantized models on the target phone for memory, latency, thermal behavior, and quality before choosing one.

### M5 — Memory and sync
Versioned local memory, opt-in encrypted sync, conflict handling, export/delete, and audit trail.

### M6 — Multimodal and device bridge
Add voice, image, video and allow-listed device actions incrementally, each with permissions and tests.

### M7 — Hardening
Offline, airplane-mode, process-death, reboot, low-memory, network-loss, sync-conflict, privacy, and security tests.

## Acceptance criteria

- App starts and chats locally with network disabled (within local model capability).
- Cloud mode can be disabled from the phone and remains disabled until re-enabled.
- No media or memory is uploaded without explicit consent for that operation.
- Cloud outage does not damage local history.
- Model/runtime status is visible and accurate.
- CORE-10 regression tests remain unchanged and pass.
- Device actions are allow-listed, permission-gated, and auditable.
- No claim of continuous background execution beyond Android guarantees.

## Open implementation decisions

These must be resolved by inspecting the actual source and benchmarking the target device:
- Existing package/application ID and module layout.
- Current CORE-10 interfaces and persistence schema.
- Local inference runtime and model size/quantization.
- Cloud provider/model and secure backend deployment.
- Supported Android audio/video APIs and target SDK constraints.

This document is an architecture baseline only. It does not claim that cloud connectivity, local inference, or phone control has already been implemented or activated.

## Verified implementation snapshot (2026-12-06)

The feature branch currently contains a working Android debug build pipeline and a verified APK artifact. The app remains a local prototype: the current screen is a CORE-10 control/journal interface, not yet a conversational chat UI. The local task queue is a persistence foundation only; it is not yet connected to a WorkManager worker, model adapter, or cloud transport. SOFA LINK message validation exists, but no live relay endpoint or cloud session is configured. The Android manifest intentionally remains without network permission.

The queue's current contract tests are lightweight source-level checks, not Android SQLite instrumentation tests. Before background execution is enabled, add device/emulator tests for persistence across process recreation, concurrent claims, expired-lease recovery, stale-worker completion, and database migration. Treat task handlers as at-least-once and idempotent.
