# SOFA Gateway Contract — v0

Status: interface proposal; provider-independent; no network implementation yet.

## Request

A gateway request contains:
- request_id: UUID generated on device
- conversation_id: stable local conversation identifier
- created_at: UTC timestamp
- modality: text | image | audio | video
- task: chat | summarize | transcribe | describe_image | analyze_video | tool_action
- privacy: local_only | cloud_allowed
- payload_ref: local content reference; raw media is not copied into logs
- context_refs: explicitly selected memory IDs
- user_approval: absent or an approval token scoped to this request and payload

## Response

A gateway response contains:
- request_id
- status: completed | queued | needs_approval | unsupported | failed
- runtime: local | cloud
- model_id: actual model identifier
- output: typed text/media/action proposal
- usage: optional latency/token/resource measurements
- warnings: capability limitations, truncation, or degraded mode
- sync_state: local_only | pending | synced

## Routing rules

- privacy=local_only always selects local runtime.
- privacy=cloud_allowed does not itself grant consent to upload private payloads. A scoped approval is still required for sensitive data or media.
- No approval means no upload.
- Offline mode never silently queues a cloud upload. It returns local output or a clear unsupported/deferred status.
- Local runtime failure does not authorize cloud fallback.
- Tool actions are returned as proposals. Android executes only allow-listed actions after required confirmation.

## Runtime states

- LOCAL_READY: local adapter available.
- CLOUD_READY: secure cloud endpoint reachable.
- LOCAL_ACTIVE / CLOUD_ACTIVE: request is executing.
- OFFLINE: cloud unavailable; local may still work.
- NEEDS_APPROVAL: exact data scope awaits user approval.
- DEGRADED: service available with documented limitations.
- ERROR: request failed; preserve local data and provide retry.

## Android boundary

The gateway must not directly invoke arbitrary Android APIs. DeviceBridge exposes a small allow-list, for example:
- open an app via an explicit user-triggered intent
- create a local reminder after confirmation
- read a selected file through Android's document picker
- capture audio only during a visible recording session

No unrestricted shell, silent SMS/calls, background microphone/camera, or arbitrary settings mutation.

## Reliability

- Idempotency key: request_id.
- Bounded retries with exponential backoff for transient network failures.
- Persist pending local tasks before execution.
- Never persist provider secrets in request records.
- Every cloud transfer records approval scope, timestamp, destination provider, and payload category (not raw secret contents).
