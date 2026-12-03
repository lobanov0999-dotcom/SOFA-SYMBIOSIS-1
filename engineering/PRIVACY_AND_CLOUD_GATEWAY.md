# SOFA SYMBIOSIS — Privacy and Cloud Gateway Foundation

Status: engineering baseline for the next implementation slices  
Scope: privacy architecture and acceptance criteria; this document does not claim that cloud connectivity or encrypted storage is already implemented.

## 1. Current verified baseline

The maintained Android overlay currently provides:

- A fail-closed, in-memory capability gate. No capabilities are granted by default.
- A local gateway that authorizes requests but does not itself execute them.
- Local execution for status reads, notes, and journal export.
- Cloud requests are explicitly denied with `Cloud execution is not implemented`; the Android manifest has no `INTERNET` permission.
- Saving a note and exporting the journal each require an explicit confirmation dialog. Grants are temporary and revoked immediately after the local operation.
- Core updates are explicitly denied by the executor. A short-lived, single-use approval primitive exists, but there is not yet a complete owner-confirmation UI.
- The journal adapter delegates to the existing SQLite `LocalStore`; this adapter does not encrypt the database. The app now exposes a **Privacy and access** screen that tells the owner these limits and explains that choosing another app in Android Share transfers the exported text outside SOFA.
- The CI hardening step sets Android `allowBackup=false`. This is a useful default, not a guarantee against every OEM/device-transfer mechanism or forensic access.

CORE-10 behavior, thresholds, phase mapping, journal schema, and scheduler semantics are outside this workstream and must remain unchanged.

## 2. Security objectives

1. **Local-first:** the app remains useful offline; cloud access is optional.
2. **Explicit consent:** no cloud request is sent until the owner enables cloud access and approves the relevant operation.
3. **Data minimization:** send only the content required for the requested task. Never upload the journal, CORE state, device identifiers, contacts, or location by default.
4. **Separation:** local journal/memory and cloud conversation payloads are separate data classes with separate controls.
5. **Revocability:** the owner can disable cloud access and revoke active grants. Revocation must fail closed.
6. **No silent core mutation:** a cloud response is advisory data. It cannot change CORE-10, local policy, permissions, or executable code.
7. **Honest privacy claims:** pseudonymity and minimization reduce exposure; they do not make a network user invisible. The network/provider may still process IP address, timing, account, and request metadata.

## 3. Data classification and default handling

| Data | Default location | Cloud transmission |
|---|---|---|
| CORE-10 state, EMA, phase, strategy | Device only | Never by default |
| Local journal and notes | Device only | Never by default; export requires a separate explicit action |
| User prompt for a cloud task | Transient request buffer | Only after cloud consent and per-request action |
| Cloud response | Display/transient memory | Not written to local journal unless owner explicitly saves it |
| Installation identifier | Prefer no stable identifier | Do not transmit unless a documented feature strictly requires it |
| Diagnostics | Minimal local diagnostics | No analytics/telemetry by default |

An incognito/ephemeral session must not write prompts or responses to the persistent journal, must not update long-term local memory, and must clear transient app-owned buffers when the session ends. This does not control provider-side retention or operating-system/network logs.

## 4. Threat model

Protect against:
- Accidental journal export or unintended cloud upload.
- Replayed, duplicated, malformed, or unauthorized gateway requests.
- A compromised or over-privileged cloud response attempting to modify local state.
- Secrets accidentally embedded in the APK or committed to the repository.
- Unnecessary identifiers, telemetry, and persistent conversation traces.

Out of scope for a first prototype:
- Guaranteeing anonymity against the network operator, cloud provider, operating system, or a fully compromised device.
- Defending a rooted device or an attacker with unlocked physical access.
- Guaranteeing deletion from provider backups or infrastructure outside the app's control.

## 5. Required architecture

### Device boundary
- Keep the journal and CORE-10 local.
- Store cryptographic keys using Android Keystore; do not hard-code keys or secrets in source/APK.
- Evaluate encrypted-at-rest storage before choosing a migration path. Existing SQLite records must not be silently discarded or made unreadable.
- Use an explicit consent screen with separate switches/actions for cloud access, journal export, and any optional context sharing.
- Show exactly what data will leave the device before sending it.
- Make incognito mode visibly distinct and default it to no persistence.

### Gateway boundary
- Keep authorization fail-closed.
- Use unique request IDs and replay protection.
- Bind approvals to the exact operation and payload digest, with short expiry and single use.
- Treat cloud output as untrusted text/data. Never execute returned code, commands, SQL, or configuration.
- Do not add a network client until transport, consent, request minimization, timeout, error handling, and tests are implemented together.

### Network boundary
- The primary target is a self-hosted open-weight model on a server controlled by the owner. Inference prompts should remain on that node and must not be forwarded to external model APIs by default.
- Android-to-node traffic must use an authenticated private network and a narrowly scoped SOFA Gateway endpoint. The Ollama native API is unauthenticated in this scaffold and must remain bound to server loopback only.
- Use TLS where traffic crosses an untrusted network, even when using a VPN; do not expose the Ollama port publicly.
- Device pairing credentials must be unique, revocable, scoped, and stored securely. Never hard-code them in source, APK resources, Gradle configuration, repository files, logs, analytics, or crash reports.
- An optional external model provider may be enabled only as an explicit owner-selected adapter; its credentials and retention policy require a separate review. It must not be a silent fallback.
- The hosting provider may still observe account/billing details, server IP, traffic volume/timing, and resource use. A privileged host administrator or compromised host may inspect runtime memory and storage. Do not promise perfect anonymity or secrecy from the host.
- Avoid transmitting stable device IDs and unnecessary headers/metadata where technically possible.
- Certificate pinning is not a default requirement; if introduced, define key rotation and recovery first to avoid locking users out.

## 6. Implementation sequence

### Slice A — Consent and data-flow contract
- Define explicit cloud consent state and separate per-request confirmation.
- Keep grants ephemeral initially; persist consent only after threat review and clear UI.
- Add tests proving cloud requests fail closed when consent is absent or revoked.
- Ensure no journal/CORE data is attached to a cloud request implicitly.

### Slice B — Incognito / ephemeral sessions
- Add a session-scoped buffer with no journal writes.
- Clear app-owned transient state on exit and on explicit "end session".
- Add tests that prompts/responses are not sent to JournalRepository in ephemeral mode.
- Document the limits of deletion outside the app.

### Slice C — Local data protection
- Inspect the actual LocalStore schema and migration behavior from the source archive.
- Select a maintained encryption approach compatible with the app's Android API range.
- Preserve existing user data through a tested migration/backup/rollback strategy.
- Do not claim encrypted-at-rest until an instrumented/device-level verification is complete.

### Slice D — Cloud transport
- Choose a backend/provider and document its data handling/retention settings.
- Implement HTTPS transport behind a narrow interface.
- Require explicit cloud consent and per-request confirmation.
- Send the minimum prompt payload only; never send local journal or CORE state by default.
- Treat all remote responses as untrusted and non-executable.
- Add tests for timeout, offline mode, malformed responses, revocation, and replay.

### Slice E — Verification
- Add automated tests for every privacy invariant.
- Inspect APK contents for accidental secrets and unexpected permissions.
- Verify actual network traffic and payload contents on a test device before enabling cloud mode.
- Publish a clear privacy limitations statement.

## 7. Release gates

Cloud mode must remain disabled until all are true:
- Consent UI is implemented and tested.
- The user can see and revoke cloud permission.
- No implicit journal, CORE, location, or stable-device-ID upload occurs.
- Transport uses HTTPS and has safe timeout/error behavior.
- Secrets are not shipped in the APK.
- Remote output cannot execute code or mutate CORE-10.
- Incognito behavior and its limits are clearly described.
- Tests cover denial, revocation, replay, malformed responses, and offline behavior.

## 8. Non-regression rules

- Do not modify CORE-10 thresholds, EMA coefficients, state progression, or phase mapping as part of privacy work.
- Do not alter the existing journal schema without a separately reviewed migration.
- Do not enable cloud traffic merely because a capability exists in an enum.
- Keep all new behavior fail-closed and covered by tests.
- Distinguish implemented controls from design intentions in release notes.
