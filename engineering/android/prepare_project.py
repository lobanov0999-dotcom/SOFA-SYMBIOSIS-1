#!/usr/bin/env python3
"""Apply reviewed release metadata and local-data defaults to the unpacked Android project."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

project = Path("SOFA_SYMBIOSIS_1")
manifest = project / "app/src/main/AndroidManifest.xml"
gradle = project / "app/build.gradle"
readme = project / "README.md"

if not manifest.is_file() or not gradle.is_file():
    raise SystemExit("Android project files are missing; refusing to patch an unexpected source tree")

manifest_text = manifest.read_text(encoding="utf-8")
root = ET.fromstring(manifest_text)
android_ns = "{http://schemas.android.com/apk/res/android}"
application = root.find("application")
if application is None:
    raise SystemExit("AndroidManifest.xml has no application element")

# Disable Android cloud/device backup for the private local journal by default.
if re.search(r'android:allowBackup\\s*=\\s*["\\'][^"\\']*["\\']', manifest_text):
    manifest_text, count = re.subn(
        r'android:allowBackup\\s*=\\s*["\\'][^"\\']*["\\']',
        'android:allowBackup="false"',
        manifest_text,
        count=1,
    )
    if count != 1:
        raise SystemExit("Could not safely update android:allowBackup")
else:
    manifest_text, count = re.subn(
        r'(<application\\b)',
        r'\\1 android:allowBackup="false"',
        manifest_text,
        count=1,
    )
    if count != 1:
        raise SystemExit("Could not safely add android:allowBackup")
ET.fromstring(manifest_text)
manifest.write_text(manifest_text, encoding="utf-8")

gradle_text = gradle.read_text(encoding="utf-8")
gradle_text, code_count = re.subn(r'(?m)^(\\s*versionCode\\s+)\\d+\\s*$',
                                  r'\\g<1>2', gradle_text, count=1)
gradle_text, name_count = re.subn(r'(?m)^(\\s*versionName\\s+)["\\'][^"\\']+["\\']\\s*$',
                                  r"\\g<1>'0.2.0'", gradle_text, count=1)
if code_count != 1 or name_count != 1:
    raise SystemExit("Expected exactly one versionCode and versionName setting")
gradle.write_text(gradle_text, encoding="utf-8")

# Keep the packaged source documentation consistent with the built app.
if readme.is_file():
    readme_text = readme.read_text(encoding="utf-8")
    readme_text = readme_text.replace(
        "# SOFA · SYMBIOSIS 1 — Android prototype 0.1",
        "# SOFA · SYMBIOSIS 1 — Android prototype 0.2.0",
        1,
    )
    backup_note = "- Android cloud/device backup is disabled by default to keep the local journal on-device."
    if backup_note not in readme_text:
        readme_text = readme_text.replace(
            "- The journal is stored in the app's private sandbox.",
            backup_note + "\\n- The journal is stored in the app's private sandbox.",
            1,
        )
    readme.write_text(readme_text, encoding="utf-8")

# Fail the build if either safety default or version alignment drifts.
verified_manifest = ET.parse(manifest).getroot()
verified_application = verified_manifest.find("application")
if verified_application is None or verified_application.get(android_ns + "allowBackup") != "false":
    raise SystemExit("Verification failed: android:allowBackup must be false")
verified_gradle = gradle.read_text(encoding="utf-8")
if not re.search(r"(?m)^\\s*versionCode\\s+2\\s*$", verified_gradle):
    raise SystemExit("Verification failed: versionCode must be 2")
if not re.search(r"(?m)^\\s*versionName\\s+['\\"]0\\.2\\.0['\\"]\\s*$", verified_gradle):
    raise SystemExit("Verification failed: versionName must be 0.2.0")

print("Project hardening verified: allowBackup=false, versionCode=2, versionName=0.2.0")
