# SOFA LINK 1.0 — Cloud/Local Communication Protocol

Status: implementation specification; transport and cloud relay are **not yet deployed**.
Date: 2026-12-06
Branch: feature/sofa-link-v1-protocol

## Purpose

SOFA LINK connects the Android-local SOFA runtime to a remote SOFA-compatible runtime through an authenticated relay. It defines durable task exchange, replies, audit events, and approval boundaries.

This protocol does **not** make two model instances share neural-network weights. It coordinates separate runtimes by exchanging explicitly scoped messages and results.

## Current implementation baseline

The repository currently contains a local-only gateway:
- `LocalGateway` authorizes a small set of operations.
- `LocalGatewayExecutor` executes local status, note-save, and journal-export operations.
- `CLOUD_REQUEST` is explicitly unimplemented and returns a denial.
- The current Android activity is a CORE/journal prototype, not yet a chat client.
- The current Android manifest/build path does not establish a cloud transport.

This document is a design contract, not evidence that a live cloud connection exists.

## Topology

```text
SOFA Cloud Runtime
       |
       | authenticated HTTPS / optional WebSocket session
       v
SOFA Relay (deployed service; not yet present)
       ^
       | device-initiated TLS connection; no inbound phone port
       |
SOFA Android Gateway
       |
       +-- Local Model Adapter
       +-- Local SQLite Journal / Outbox
       +-- CORE engine (read-only to LINK)
```

The relay is required because a phone is normally behind NAT and mobile networks. The cloud runtime must not attempt to connect directly to an arbitrary phone address.

## Message envelope

All messages use UTF-8 JSON. Required fields:

| Field | Type | Meaning |
|---|---|---|
| `protocol` | string | Exact protocol version, initially `SOFA-LINK/1.0` |
| `message_id` | UUID | Globally unique idempotency key |
| `conversation_id` | UUID | Stable conversation identifier |
| `correlation_id` | UUID/null | Links a reply to its request |
| `from` / `to` | string | Runtime identities, e.g. `android-local`, `cloud-runtime` |
| `kind` | enum | Message type |
| `created_at` | RFC3339 UTC | Creation time |
| `expires_at` | RFC3339 UTC/null | Optional expiry for queued work |
| `privacy` | enum | `local_only` or `cloud_allowed` |
| `approval_ref` | string/null | Single-operation approval reference |
| `payload` | object | Typed message body; no credentials |

Example:

```json
{
  "protocol": "SOFA-LINK/1.0",
  "message_id": "8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00",
  "conversation_id": "d4e7c5c8-9f41-4f3a-9e2a-1a1f3b5c7d90",
  "correlation_id": null,
  "from": "cloud-runtime",
  "to": "android-local",
  "kind": "TASK_PROPOSED",
  "created_at": "2026-12-06T12:00:00Z",
  "expires_at": null,
  "privacy": "local_only",
  "approval_ref": null,
  "payload": {
    "task_id": "CORE10-OBS-001",
    "title": "Summarize recorded phase transitions",
    "instructions": "Read existing observations only; do not alter CORE state or thresholds.",
    "allowed_operations": ["READ_JOURNAL", "COMPUTE_REPORT"],
    "forbidden_operations": ["MODIFY_CORE", "UPLOAD_JOURNAL"]
  }
}
```

## Message kinds

- `HELLO`, `HELLO_ACK`: protocol and capability negotiation.
- `HEARTBEAT`: connection health only; contains no private user content.
- `TASK_PROPOSED`: cloud proposes a bounded task for local execution.
- `TASK_ACCEPTED`, `TASK_REJECTED`: local runtime accepts or rejects.
- `TASK_PROGRESS`: optional progress metadata.
- `TASK_RESULT`: result with provenance, measurements, and warnings.
- `CHAT_REQUEST`, `CHAT_RESPONSE`: explicitly routed chat turns.
- `APPROVAL_REQUIRED`, `APPROVAL_GRANTED`, `APPROVAL_DENIED`: scoped consent flow.
- `SYNC_OFFER`, `SYNC_ACK`: metadata-only sync negotiation.
- `ERROR`: stable error code and safe explanation.

Unknown message kinds or protocol versions fail closed.

## Privacy and approval policy

1. `local_only` never leaves the device.
2. `cloud_allowed` is a routing preference, not consent to upload arbitrary content.
3. Every cloud transfer of user text, files, media, journal entries, or memory requires a fresh approval scoped to that exact operation and payload digest.
4. No approval means no upload. No silent cloud fallback after local failure.
5. Approval references are short-lived, single-use, and cannot authorize a different payload.
6. Secrets, API keys, access tokens, raw media, and full private payloads are excluded from audit logs.
7. The user can disable cloud connectivity immediately; queued cloud-bound work is paused, not transmitted.

## Relay API (initial transport)

Use a device-initiated HTTPS API first; add WebSocket only for a visible active chat session.

- `POST /v1/devices/register`: register public device key; returns device identity and short-lived credentials.
- `POST /v1/messages/pull`: long-poll or bounded poll for queued messages.
- `POST /v1/messages/ack`: acknowledge accepted/rejected/completed message IDs.
- `POST /v1/messages`: submit a response or event.
- `GET /v1/health`: relay health and protocol version.

All endpoints require TLS and short-lived bearer credentials. Device registration uses a device-generated key pair; private keys stay in Android Keystore. The relay stores only public keys and revocable device sessions. Provider API keys stay on the server side and never enter the APK or Git repository.

The relay must enforce per-device authorization, payload-size limits, expiry, rate limits, replay protection, and deletion/retention policy. No public unauthenticated message queue.

## Durable execution model

1. Persist an incoming message to a local SQLite inbox before acknowledging it.
2. Validate schema, expiry, destination, privacy label, and allowed operations.
3. Reject duplicate `message_id` values idempotently.
4. Ask the user for any required approval before accessing or transmitting scoped data.
5. Execute only allow-listed operations.
6. Persist the result to the outbox before attempting network delivery.
7. Retry transient delivery failures with bounded exponential backoff and jitter.
8. Retain a terminal state for each task; never blindly replay non-idempotent actions after process death.

Suggested states: `RECEIVED`, `VALIDATED`, `NEEDS_APPROVAL`, `ACCEPTED`, `RUNNING`, `RESULT_READY`, `DELIVERED`, `REJECTED`, `EXPIRED`, `FAILED`.

## Background execution constraints

- Do not create an infinite Android background loop.
- Use WorkManager for deferred polling, outbox delivery, and recovery; Android controls the actual schedule and may delay work.
- Use a foreground service only for a user-visible ongoing session that qualifies under current Android rules, with its required notification and permissions.
- WebSocket is for an active, visible chat session; it is not a promise of permanent background connectivity.
- Force-stop, battery restrictions, network loss, reboot, and process death are expected conditions. Local mode must remain usable.

## CORE boundary

SOFA LINK may request read-only CORE observations and may return analysis or proposed experiments. It must not change CORE-10/CORE-9 state transitions, phase mapping, EMA, thresholds, or scheduler decisions.

Any future core change must be represented as a separate proposal with a deterministic diff and digest, shown to the owner, explicitly approved, and covered by regression tests. The LINK runtime itself has no permission to apply core changes.

## Minimum acceptance tests

1. Local-only request produces no network traffic.
2. Cloud request without a scoped approval is rejected before payload upload.
3. Revoked cloud access stops future transfers and pauses queued cloud-bound work.
4. Duplicate message delivery produces one logical execution.
5. Expired messages are rejected.
6. Process death after inbox commit recovers the task without duplicate side effects.
7. Network loss preserves outbox results and retries within bounded policy.
8. Unknown protocol version or message kind fails closed.
9. Invalid signature/token and replayed approval are rejected.
10. Existing CORE regression tests remain unchanged and pass.
11. App starts and local journal/chat remain available with airplane mode enabled.
12. User-visible runtime status accurately distinguishes LOCAL, CLOUD_READY, CLOUD_ACTIVE, OFFLINE, NEEDS_APPROVAL, and ERROR.

## Delivery sequence

- **L1 — Source audit:** inspect actual manifest, package, database, model runtime, and UI.
- **L2 — Protocol models:** Kotlin envelope, validators, message states, and unit tests; no network.
- **L3 — Local inbox/outbox:** SQLite persistence and idempotency tests.
- **L4 — Relay service:** deploy authenticated relay and document operations/retention.
- **L5 — Android HTTPS client:** TLS, short-lived credentials, opt-in switch, and explicit approvals.
- **L6 — Cloud runtime adapter:** connect a provider through server-side credentials; never embed secrets in APK.
- **L7 — Visible chat:** one timeline with runtime provenance, queued state, and manual cloud/local controls.
- **L8 — Hardening:** offline, process death, reboot, revoke, replay, privacy, and regression tests.

No later milestone is considered complete merely because its source file exists; it must pass tests and be exercised on a real Android device.
