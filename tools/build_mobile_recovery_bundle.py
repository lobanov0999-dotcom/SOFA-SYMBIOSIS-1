#!/usr/bin/env python3
"""Build a small, source-only SOFA recovery ZIP for transfer to a phone."""
from __future__ import annotations

import hashlib
import json
import zipfile
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = Path("dist/SOFA_MOBILE_RECOVERY.zip")
ALLOWLIST = [
    "gateway/app.py",
    "gateway/test_app.py",
    "deployment/private-node/README.md",
    "deployment/private-node/docker-compose.yml",
    "engineering/NEURAL_GATEWAY_FOUNDATION.md",
    "engineering/PRIVACY_AND_CLOUD_GATEWAY.md",
    "engineering/NINE_AXIS_REASONING.md",
    "sentinel/README.md",
    "sentinel/sofa_sentinel.py",
    "sentinel/config.example.json",
]
EXCLUDED_NAMES = {".env", ".env.local", "secrets", "credentials", "id_rsa", "id_ed25519"}


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def main() -> None:
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    entries: list[dict[str, str | int]] = []
    with zipfile.ZipFile(OUTPUT, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for relative in ALLOWLIST:
            path = ROOT / relative
            if not path.is_file():
                raise FileNotFoundError(f"Required recovery component missing: {relative}")
            if any(part.lower() in EXCLUDED_NAMES for part in path.parts):
                raise ValueError(f"Refusing to package sensitive path: {relative}")
            payload = path.read_bytes()
            archive.writestr(f"SOFA_MOBILE_RECOVERY/{relative}", payload)
            entries.append({"path": relative, "size": len(payload), "sha256": sha256(payload)})
        readme = (
            "SOFA MOBILE RECOVERY BUNDLE\n"
            "Source/configuration recovery pack; not an installable Android APK or a neural model.\n"
            "No user journal, database, credentials, private keys, or model weights are included.\n"
            "Review README files before deploying. CORE-10 is not modified by this bundle.\n"
        ).encode("utf-8")
        archive.writestr("SOFA_MOBILE_RECOVERY/START_HERE.txt", readme)
        manifest = {
            "bundle": "SOFA_MOBILE_RECOVERY",
            "created_utc": datetime.now(timezone.utc).isoformat(),
            "contents": entries,
        }
        archive.writestr("SOFA_MOBILE_RECOVERY/MANIFEST.json",
                         json.dumps(manifest, indent=2, sort_keys=True).encode("utf-8"))
    print(f"Created {OUTPUT} ({OUTPUT.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
