# SOFA Sentinel

Sentinel is a separate, local, observational component for the self-hosted SOFA node. It does not alter CORE-10, model weights, model settings, journal records, or monitored files.

## First run

From the repository root:

```bash
python3 sentinel/sofa_sentinel.py --init
python3 sentinel/sofa_sentinel.py
```

The first command creates a SHA-256 baseline. The second compares watched files against it. A detected change returns exit code 1 and appends an event to the local JSONL event log. The log is hash-chained so accidental edits or broken sequence continuity can be noticed.

The example configuration watches the gateway and private-node deployment files. Adjust `watch_paths` to match the actual server installation. Keep the baseline and event log in a persistent, owner-controlled directory; do not place secrets in the watched paths.

## Scope and limits

- Detects additions, removals, and content changes in configured files.
- Records only event type, relative path, timestamp, and chain metadata; it does not record prompts, conversations, API keys, or file contents.
- Does not send telemetry or make network connections.
- Does not automatically repair, delete, block, or modify anything.
- A privileged administrator or compromised host can alter both files and local logs. This is a useful warning sensor, not proof against a hostile server operator.
- It does not detect every live connection, memory snapshot, kernel compromise, or hypervisor-level inspection.

Sentinel is independent of CORE-10. Its observations must not be treated as proof of an intrusion without corroborating evidence.
