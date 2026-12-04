# SOFA LOCAL BRAIN V0 — implementation baseline

Status: design baseline; not yet implemented or built.
Branch: `sofa-local-brain-v0`
Date: 2026-12-04

## Goal

Make SOFA usable without a mandatory GPT/API provider or network connection. The Android device owns the local memory and local runtime. Model weights are replaceable files, not hard-coded into CORE.

This is a plan for a user-controlled assistant, not a claim that an autonomous or unrestricted agent already exists.

## Preserve existing behavior

- Do not modify `CoreEngine.kt`, CORE state transitions, phase mapping, thresholds, or existing CORE tests in this milestone.
- Keep the current local journal and its audit chain.
- Keep cloud access disabled unless the owner explicitly enables a specific connection.
- No silent upload, cloud fallback, background synchronization, or model download.
- Model output is advisory. Android capabilities remain allow-listed and owner-controlled.

## Runtime layout

1. **Local model adapter** — a replaceable interface around an on-device inference runtime.
2. **Model package** — a separately installed quantized model file, with model ID, version, license, checksum, context length, and memory requirements recorded before activation.
3. **Local memory** — existing SQLite journal remains the source of truth. Conversation memory/search is a separate layer and must not rewrite CORE state.
4. **SOFA Gateway** — routes only to the local adapter by default. A future remote adapter is opt-in and visibly reports the destination and data scope.
5. **Capability gate** — tools/actions are individually allow-listed. Model-generated text never directly executes shell commands, arbitrary intents, file writes, or network requests.
6. **Owner controls** — stop inference, unload model, clear selected memory, export data, inspect audit events, and approve/reject proposed actions.

## Device strategy

Do not assume a model size before measuring the exact handset RAM, free storage, Android version, thermal behavior, and runtime compatibility.

- First target: a small quantized 1B–3B class model for a feasibility test, if compatible with the device.
- Larger models are not promised on-device; test memory use, tokens/sec, startup time, battery drain, and thermal throttling.
- Keep model weights outside the APK so the application can be installed and updated independently of the model.
- Provide a manual, checksum-verified import path. No automatic download in the offline build.

## Privacy and independence requirements

- Offline mode must function with network unavailable.
- The local build must not request INTERNET permission unless a separately reviewed online feature requires it.
- No analytics, telemetry, crash upload, or hidden sync.
- Clearly show whether inference is local or remote.
- Never transmit prompts, journal entries, files, or media without a specific owner-approved action.
- Store model files and private memory in app-private storage where possible; document backup/export behavior.
- A local model may still have its own license and technical limitations. “Open weights” does not automatically mean unrestricted use or freedom from all safeguards.

## Learning and growth

Separate three kinds of growth:
- **Memory growth:** append reviewed facts/notes to local storage and retrieve them by relevance.
- **Skill growth:** add versioned, testable tools and workflows behind capability permissions.
- **Parameter changes:** only through a separately prepared fine-tuning/update pipeline. Never train or overwrite model weights silently on the phone. Validate a candidate model against a fixed evaluation set, preserve rollback, and require owner approval to activate it.

## Milestones

- **L0 — Source audit:** inspect the full Android project, dependencies, manifest, build workflow, and existing tests. Confirm CORE baseline.
- **L1 — Device profile:** identify exact RAM/storage and run a compatibility benchmark on the target Xiaomi.
- **L2 — Adapter contract:** add a model-provider interface without changing CORE or the existing journal schema.
- **L3 — Local inference proof:** integrate one compatible on-device runtime and load a manually imported, checksum-verified small model.
- **L4 — Memory retrieval:** add local retrieval without automatic weight updates.
- **L5 — Verification:** test airplane-mode operation, data isolation, app restart recovery, thermal behavior, latency, and permission denial.
- **L6 — Optional remote adapter:** separate opt-in feature only; local mode remains independently usable.

## Acceptance criteria

- App launches and existing CORE tests pass unchanged.
- Airplane mode does not disable local chat once a model is installed.
- Runtime status accurately reports local inference and active model identity.
- No prompt or memory leaves the device in local-only mode.
- Model file integrity is checked before loading.
- A failed model load does not corrupt the journal or CORE state.
- Owner can stop/unload the model and revoke capabilities.
- No claim of continuous background execution beyond Android lifecycle limits.

## Current implementation status

The repository currently contains the CORE scheduler, local journal, gateway/capability scaffolding, and audit-journal code. This document does not add an inference runtime, model weights, a chat UI, or an APK. Those require the source audit and device benchmark above.
