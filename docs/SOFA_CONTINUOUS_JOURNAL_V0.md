# SOFA SYMBIOSIS — Continuous Journal & Recovery v0

Status: implementation specification; not yet integrated into the Android app
Date: 2026-12-04

## Goal

Provide durable, append-only event history and deterministic recovery after process death, app update, or device restart. The goal is **no loss of committed events**, not an impossible promise that Android will keep a process alive forever.

This module is independent of CORE-9. It must not change CORE-9 state transitions, phase mapping, EMA, thresholds, or scheduler decisions.

## Reliability contract

1. Every event is committed to local SQLite before the UI reports it as saved.
2. A committed event is immutable. Corrections are new events referencing the previous event.
3. Each event has a monotonically increasing local sequence number, UUID, UTC timestamp, type, schema version, payload, and integrity hash.
4. Raw media, credentials, access tokens, and full private payloads are never copied into the audit journal. Store safe references and minimal metadata.
5. On startup, recovery reads the last committed sequence and latest valid snapshot, verifies the journal tail, and resumes from that point.
6. If integrity verification fails, preserve the original database, mark recovery as degraded, and never silently rewrite history.
7. The journal is local-first. Cloud synchronization is a separate, opt-in process and never blocks local commits.

## SQLite configuration

Use a single-writer connection/serialized write queue. Configure on database open:

```sql
PRAGMA journal_mode = WAL;
PRAGMA synchronous = FULL;
PRAGMA foreign_keys = ON;
PRAGMA busy_timeout = 5000;
```

WAL improves concurrent reads; FULL asks SQLite to sync commits more durably. Actual durability still depends on Android storage and hardware behavior.

## Schema

```sql
CREATE TABLE IF NOT EXISTS journal_events (
    seq             INTEGER PRIMARY KEY AUTOINCREMENT,
    event_id        TEXT NOT NULL UNIQUE,
    occurred_at_utc TEXT NOT NULL,
    event_type      TEXT NOT NULL,
    schema_version  INTEGER NOT NULL,
    source          TEXT NOT NULL,
    payload_json    TEXT NOT NULL,
    previous_hash   TEXT,
    event_hash      TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_journal_events_time
    ON journal_events(occurred_at_utc);

CREATE INDEX IF NOT EXISTS idx_journal_events_type
    ON journal_events(event_type);

CREATE TABLE IF NOT EXISTS journal_snapshots (
    snapshot_id     TEXT PRIMARY KEY,
    through_seq     INTEGER NOT NULL,
    created_at_utc  TEXT NOT NULL,
    state_version   INTEGER NOT NULL,
    state_json      TEXT NOT NULL,
    state_hash      TEXT NOT NULL,
    FOREIGN KEY(through_seq) REFERENCES journal_events(seq)
);

CREATE TABLE IF NOT EXISTS journal_meta (
    key   TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
```

## Event format

Recommended event types:
- APP_STARTED / APP_STOPPING
- SESSION_OPENED / SESSION_CLOSED
- USER_MESSAGE_ACCEPTED / ASSISTANT_MESSAGE_COMMITTED
- TASK_QUEUED / TASK_STARTED / TASK_COMPLETED / TASK_FAILED
- CORE_CYCLE_RECORDED (observation only; does not mutate CORE-9)
- PERMISSION_GRANTED / PERMISSION_REVOKED
- CLOUD_TRANSFER_APPROVED / CLOUD_TRANSFER_COMPLETED
- RECOVERY_STARTED / RECOVERY_COMPLETED / RECOVERY_DEGRADED
- SNAPSHOT_CREATED / JOURNAL_ROTATED

Example payload (metadata only):

```json
{
  "requestId": "uuid",
  "runtime": "local",
  "status": "completed",
  "durationMs": 184,
  "payloadRef": null
}
```

## Atomic append algorithm

All writes go through one serialized writer:
1. Begin SQLite transaction.
2. Read the latest event hash (or a fixed genesis hash for the first event).
3. Build canonical UTF-8 event bytes from schema version, sequence, ID, timestamp, type, source, payload, and previous hash.
4. Compute SHA-256 over those bytes.
5. Insert the event and its hash.
6. Commit transaction.
7. Only after commit, publish "saved" to the UI.

If the process dies before commit, SQLite rolls back the incomplete transaction. If it dies after commit but before UI acknowledgement, the event remains and the caller can retry using the same event UUID; the UNIQUE constraint prevents duplicate logical events.

Canonical serialization must be deterministic: fixed field order, UTF-8, normalized timestamps, no insignificant whitespace, and explicit null handling. Hashing must use the exact stored canonical bytes or a separately stored canonical representation; do not hash arbitrary re-serialized JSON.

## Recovery algorithm

At process start:
1. Open database and run SQLite integrity_check as a diagnostic (not on every hot-path write).
2. Read latest snapshot and last committed event sequence.
3. Verify the hash chain from the snapshot boundary (or from genesis when no snapshot exists).
4. Replay events after snapshot through the last committed sequence.
5. Restore pending tasks as pending; do not repeat non-idempotent external actions automatically.
6. Record RECOVERY_COMPLETED or RECOVERY_DEGRADED.

For actions with external effects, use an outbox/state machine and idempotency keys. A crash after an external action but before local acknowledgement must be reconciled, not blindly replayed.

## Snapshot and retention

- Create snapshots after a configurable event count or time interval, inside a transaction.
- Keep at least the latest two verified snapshots.
- Archive old journal segments only after a newer snapshot is verified and an archive checksum is stored.
- Never delete the only verified copy of history.
- Retention limits must be configurable; warn before storage pressure becomes critical.

## Android process continuity

- Do not implement an infinite background loop.
- Use WorkManager for deferred recovery checks, sync, and maintenance that can tolerate OS scheduling.
- Use a foreground service only for a user-visible, ongoing operation that qualifies under current Android foreground-service rules, with a persistent notification and required permissions/type.
- Treat process death, force-stop, reboot, battery restrictions, and OEM task management as normal conditions.
- On next permitted app start, recover from SQLite. A boot receiver may schedule eligible work but must not assume it can freely launch a background service.
- If the user force-stops the app, Android may prevent automatic restart until the user launches it again.

## Security and privacy

- Encrypt sensitive application data at rest using a vetted Android-supported design and keys protected by Android Keystore.
- Keep secrets out of event payloads and logs.
- Redact message bodies by default; journal event type, IDs, timestamps, runtime, status, and safe references.
- Require explicit scoped approval before any journal or memory content is synchronized to cloud.
- Record approval metadata, not approval secrets.
- Provide export and deletion controls; deletion must be explicit and auditable without retaining deleted sensitive content.

## Acceptance tests

1. Kill the process immediately before a transaction commit: no partial event is visible.
2. Kill the process immediately after commit: event is present after restart.
3. Retry the same event UUID: exactly one event exists.
4. Append 100,000 synthetic events: sequence is strictly increasing and hash chain verifies.
5. Corrupt one stored payload/hash in a test copy: verification detects it and preserves the original.
6. Create a snapshot, append more events, restart, and replay to the same logical state.
7. Simulate duplicate task delivery: idempotent local work is not duplicated.
8. Simulate an external action with uncertain outcome: it enters reconciliation instead of blind replay.
9. Run with cloud disabled: local journal and recovery remain fully functional.
10. Confirm CORE-9 outputs are byte-for-byte unchanged in its existing regression tests.

## Implementation boundary

This document is a design and acceptance contract only. It has not yet been wired into the app's actual SQLite helper or Android lifecycle. Integration must wait until the real source tree and current database implementation are inspected. No claim of a built APK or device test is made.
