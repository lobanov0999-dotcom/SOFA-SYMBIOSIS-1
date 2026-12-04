# SOFA local model adapter contract — V0

Status: interface contract only. No inference engine, model weights, download path, or chat UI is included.

## Boundary

`engineering/android/LocalModelRuntime.kt` defines a provider-neutral Kotlin boundary:

- `LocalModelArtifact`: model file, identity, version, expected SHA-256, license identifier, and context length.
- `LocalGenerationRequest`: prompt and bounded generation settings.
- `LocalGenerationResult`: generated text and basic performance metadata.
- `LocalRuntimeState`: explicit lifecycle state.
- `LocalModelRuntime`: load, text generation, state inspection, and unload.

## Mandatory implementation rules

1. Verify file existence and SHA-256 before loading any weights.
2. Never download or access a remote endpoint from this interface.
3. Never silently fall back to cloud inference.
4. Run load/generation/unload on a worker thread, not Android's UI thread.
5. Return text only. Model output is untrusted data and is not an instruction to execute.
6. Do not expose journal writes, CORE updates, shell, arbitrary intents, or network access through the runtime.
7. Report load/generation errors explicitly; do not corrupt journal or CORE state.
8. Support unload/stop and release native resources.
9. Keep model weights outside the APK and require an explicit owner-selected artifact.

## Not yet implemented

This contract is not an inference backend. It does not prove that a model runs on the Xiaomi device, and it does not add chat to the application. A compatible backend must be selected only after the exact device RAM/storage profile and runtime compatibility are known.

## Preserved scope

No changes to `CoreEngine.kt`, CORE state transitions, phase mapping, thresholds, or existing CORE tests. No INTERNET permission, cloud adapter, telemetry, or automatic model download is introduced by this contract.
