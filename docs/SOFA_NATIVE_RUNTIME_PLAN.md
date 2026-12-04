# SOFA native runtime integration plan

Status: isolated native-build preflight added; Android app integration is not yet claimed complete.

## Pinned upstream baseline

- Upstream: https://github.com/ggml-org/llama.cpp
- Tag: `v1.1.1`
- Target ABI: `arm64-v8a`
- Android API baseline: 28
- Android NDK: `29.0.14206865`
- CMake: `3.31.6`
- Build type: Release
- KleidiAI: enabled for compatible Arm kernels; runtime dispatch remains the upstream implementation's responsibility.

The version is pinned by tag in CI and the resolved commit SHA is stored in the build artifact. Do not silently move this pin to master. Android SDK packages are installed as separate sdkmanager package entries.

## Why a separate workflow

The existing SOFA APK workflow is green and must remain independently useful. Native compilation is isolated in `.github/workflows/sofa-native-runtime.yml` so NDK/CMake failures cannot break the existing Kotlin-only APK build.

## Safety and compatibility constraints

- This preflight compiles native libraries only. It does not yet link them into SOFA or prove inference on a handset.
- Keep the current app minSdk and manifest network policy unchanged.
- Do not bundle model weights into the APK; continue using the owner-selected private GGUF file.
- Keep model load, inference, and unload off the UI thread.
- Keep generation text-only at the native adapter boundary. Model output must never execute app actions.
- Verify model metadata, model file integrity, available memory, and selected context before activation.
- No automatic cloud fallback. Cloud use remains a separate explicit-consent path.
- CORE-10 source, thresholds, state transitions, phase mapping, and tests are out of scope and must not be modified by runtime integration.

## Integration sequence

1. Pass this native build preflight and inspect the installed shared-library set.
2. Inspect the exact SOFA base Android Gradle/manifest configuration and choose the smallest JNI bridge compatible with the app's minSdk.
3. Add a provider implementation of `LocalModelRuntime`, with explicit lifecycle/error states and cancellation.
4. Add metadata-aware model validation and conservative memory/context defaults.
5. Add a chat screen and stream generated tokens into it.
6. Add speech-to-text and text-to-speech as independent providers; keep text chat usable if voice is unavailable.
7. Test on the actual phone and record RAM, load time, tokens/sec, thermal behavior, and crash/recovery results.

## Voice direction

- Speech recognition: evaluate a compact local recognizer (whisper.cpp or Android platform speech APIs) after measuring memory headroom.
- Speech synthesis: start with Android TextToSpeech so voice output does not require another large model.
- Audio capture: process PCM frames; do not use AMR as the internal inference format.
- Voice is not considered implemented until microphone permission, lifecycle handling, Russian-language recognition, interruption, and offline behavior are verified on-device.

## Performance hypothesis

CORE-10 may reduce orchestration/scheduling overhead, but it is not yet demonstrated to reduce the model's weight memory, KV cache, or matrix-compute requirements. Benchmark the same model, prompt, context, and device with CORE scheduling disabled/enabled before drawing conclusions.
