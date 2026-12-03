#!/usr/bin/env python3
"""Small, dependency-free integrity monitor for a self-hosted SOFA node.

Sentinel is observational: it reports file changes and never edits CORE-10,
model settings, user data, or monitored files.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import time
from pathlib import Path
from typing import Any


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def load_config(path: Path) -> dict[str, Any]:
    config = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(config.get("watch_paths"), list):
        raise ValueError("config.watch_paths must be a list")
    return config


def collect(paths: list[str], root: Path) -> dict[str, str]:
    result: dict[str, str] = {}
    for raw in paths:
        candidate = (root / raw).resolve()
        if not candidate.is_relative_to(root.resolve()):
            raise ValueError(f"watched path escapes project root: {raw}")
        if candidate.is_file():
            result[str(candidate.relative_to(root.resolve()))] = sha256_file(candidate)
        elif candidate.is_dir():
            for item in sorted(candidate.rglob("*")):
                if item.is_file() and not item.is_symlink():
                    result[str(item.relative_to(root.resolve()))] = sha256_file(item)
    return result


def append_event(log_path: Path, event: dict[str, Any]) -> None:
    log_path.parent.mkdir(parents=True, exist_ok=True)
    previous = "0" * 64
    if log_path.exists():
        lines = [line for line in log_path.read_text(encoding="utf-8").splitlines() if line.strip()]
        if lines:
            previous = json.loads(lines[-1])["record_hash"]
    record = {"previous_hash": previous, **event}
    canonical = json.dumps(record, sort_keys=True, separators=(",", ":"))
    record["record_hash"] = hashlib.sha256(canonical.encode("utf-8")).hexdigest()
    with log_path.open("a", encoding="utf-8") as stream:
        stream.write(json.dumps(record, sort_keys=True) + "\n")
        stream.flush()
        os.fsync(stream.fileno())


def initialize(config: dict[str, Any], root: Path, baseline: Path, log: Path) -> int:
    snapshot = collect(config["watch_paths"], root)
    baseline.parent.mkdir(parents=True, exist_ok=True)
    baseline.write_text(json.dumps(snapshot, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    append_event(log, {"timestamp": int(time.time()), "event": "baseline_created", "file_count": len(snapshot)})
    print(f"Baseline created: {len(snapshot)} files")
    return 0


def check(config: dict[str, Any], root: Path, baseline: Path, log: Path) -> int:
    if not baseline.exists():
        raise FileNotFoundError("baseline missing; run with --init first")
    old = json.loads(baseline.read_text(encoding="utf-8"))
    new = collect(config["watch_paths"], root)
    old_keys, new_keys = set(old), set(new)
    changed = sorted(key for key in old_keys & new_keys if old[key] != new[key])
    removed = sorted(old_keys - new_keys)
    added = sorted(new_keys - old_keys)
    events = []
    for kind, names in (("file_changed", changed), ("file_removed", removed), ("file_added", added)):
        for name in names:
            events.append({"timestamp": int(time.time()), "event": kind, "path": name})
    for event in events:
        append_event(log, event)
    print(json.dumps({"status": "change_detected" if events else "clean",
                      "changed": changed, "removed": removed, "added": added}, indent=2))
    return 1 if events else 0


def main() -> int:
    parser = argparse.ArgumentParser(description="SOFA Sentinel local integrity monitor")
    parser.add_argument("--config", default="sentinel/config.example.json")
    parser.add_argument("--root", default=".")
    parser.add_argument("--baseline", default="sentinel/state/baseline.json")
    parser.add_argument("--log", default="sentinel/state/events.jsonl")
    parser.add_argument("--init", action="store_true", help="create a fresh baseline")
    args = parser.parse_args()
    root = Path(args.root).resolve()
    config = load_config(Path(args.config))
    baseline, log = Path(args.baseline), Path(args.log)
    return initialize(config, root, baseline, log) if args.init else check(config, root, baseline, log)


if __name__ == "__main__":
    raise SystemExit(main())
