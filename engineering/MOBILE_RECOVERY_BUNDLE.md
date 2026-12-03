# SOFA mobile recovery bundle

The reproducible builder is `tools/build_mobile_recovery_bundle.py`. It creates `dist/SOFA_MOBILE_RECOVERY.zip`, a compact source/configuration recovery pack intended to be downloaded to a phone or copied to USB storage.

## Included

- Self-hosted gateway source and its tests
- Private neural-node deployment blueprint and compose file
- Sentinel monitor, example configuration, and instructions
- Architecture and privacy-boundary notes
- SHA-256 manifest for every packaged file

## Deliberately not included

- Android APK (built separately by Android CI)
- Neural model weights (usually gigabytes)
- Local journal/database or personal conversation data
- API tokens, passwords, private keys, or server credentials

This separation keeps the recovery ZIP small and prevents credentials or personal records from being copied into a portable archive by accident. The ZIP is a recovery source pack, not a one-tap restore image. Restore requires reviewing the files and configuring the target server.

Build locally with:

```bash
python3 tools/build_mobile_recovery_bundle.py
```

The archive is expected to be small (normally well below 10 MB); its exact size is reported by the builder. Android export directly from the app is not implemented yet. For now, download the generated CI artifact to the phone.
