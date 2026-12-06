#!/usr/bin/env python3
"""Apply reviewed local-data defaults and release metadata to the unpacked Android project."""
from pathlib import Path
import xml.etree.ElementTree as ET

project = Path("SOFA_SYMBIOSIS_1")
manifest = project / "app/src/main/AndroidManifest.xml"
gradle = project / "app/build.gradle"
readme = project / "README.md"

if not manifest.is_file() or not gradle.is_file():
    raise SystemExit("Android project files are missing; refusing to patch an unexpected source tree")

manifest_text = manifest.read_text(encoding="utf-8")
old_backup = 'android:allowBackup="true"'
new_backup = 'android:allowBackup="false"'
if manifest_text.count(old_backup) == 1:
    manifest_text = manifest_text.replace(old_backup, new_backup, 1)
elif manifest_text.count(new_backup) != 1:
    raise SystemExit("Expected exactly one allowBackup attribute to update or verify")
# Internet permission is present for the optional relay adapter; no endpoint or credentials are configured by default.
internet_permission = '    <uses-permission android:name="android.permission.INTERNET" />\n'
if 'android.permission.INTERNET' not in manifest_text:
    manifest_text = manifest_text.replace('<application', internet_permission + '    <application', 1)
# Never permit cleartext traffic; relay traffic is HTTPS-only.
if 'android:usesCleartextTraffic=' not in manifest_text:
    manifest_text = manifest_text.replace('<application', '<application android:usesCleartextTraffic="false"', 1)
elif 'android:usesCleartextTraffic="false"' not in manifest_text:
    raise SystemExit("Refusing manifest with cleartext traffic explicitly enabled")
# Register the dedicated local chat screen and an explicit Android text-share return path.
chat_activity = """    <activity
            android:name=".SofaChatActivity"
            android:exported="true"
            android:label="SOFA Chat">
            <intent-filter>
                <action android:name="android.intent.action.SEND" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="text/plain" />
            </intent-filter>
        </activity>
"""
if 'android:name=".SofaChatActivity"' not in manifest_text:
    if manifest_text.count("</application>") != 1:
        raise SystemExit("Could not safely register the SOFA chat activity")
    manifest_text = manifest_text.replace("</application>", chat_activity + "    </application>", 1)
ET.fromstring(manifest_text)
manifest.write_text(manifest_text, encoding="utf-8")

gradle_text = gradle.read_text(encoding="utf-8")
# WorkManager is the durable Android scheduler for the local SQLite queue.
work_dependency = "implementation 'androidx.work:work-runtime-ktx:2.10.1'"
if work_dependency not in gradle_text:
    if "dependencies {" in gradle_text:
        gradle_text = gradle_text.replace("dependencies {", "dependencies {\n    " + work_dependency, 1)
    else:
        gradle_text += "\n\ndependencies {\n    " + work_dependency + "\n}\n"
if gradle_text.count("versionCode 1") == 1:
    gradle_text = gradle_text.replace("versionCode 1", "versionCode 3", 1)
elif gradle_text.count("versionCode 2") == 1:
    gradle_text = gradle_text.replace("versionCode 2", "versionCode 3", 1)
elif gradle_text.count("versionCode 3") != 1:
    raise SystemExit("Expected exactly one versionCode setting")
if gradle_text.count("versionName '0.1.0'") == 1:
    gradle_text = gradle_text.replace("versionName '0.1.0'", "versionName '0.3.0'", 1)
elif gradle_text.count("versionName '0.2.0'") == 1:
    gradle_text = gradle_text.replace("versionName '0.2.0'", "versionName '0.3.0'", 1)
elif gradle_text.count("versionName '0.3.0'") != 1:
    raise SystemExit("Expected exactly one versionName setting")
gradle.write_text(gradle_text, encoding="utf-8")

if readme.is_file():
    readme_text = readme.read_text(encoding="utf-8")
    readme_text = readme_text.replace(
        "# SOFA · SYMBIOSIS 1 — Android prototype 0.1",
        "# SOFA · SYMBIOSIS 1 — Android prototype 0.3.0",
        1,
    )
    backup_note = "- Android Auto Backup is disabled by default; OEM device-to-device transfer behavior may vary."
    if backup_note not in readme_text:
        readme_text = readme_text.replace(
            "- The journal is stored in the app's private sandbox.",
            backup_note + chr(10) + "- The journal is stored in the app's private sandbox.",
            1,
        )
    readme.write_text(readme_text, encoding="utf-8")

verified_manifest = ET.parse(manifest).getroot()
android_ns = "{http://schemas.android.com/apk/res/android}"
application = verified_manifest.find("application")
if application is None or application.get(android_ns + "allowBackup") != "false":
    raise SystemExit("Verification failed: android:allowBackup must be false")
if application.get(android_ns + "usesCleartextTraffic") != "false":
    raise SystemExit("Verification failed: cleartext network traffic must be disabled")
if not any(node.get(android_ns + "name") == ".SofaChatActivity" for node in application.findall("activity")):
    raise SystemExit("Verification failed: SofaChatActivity is not registered")
verified_gradle = gradle.read_text(encoding="utf-8")
if "versionCode 3" not in verified_gradle or "versionName '0.3.0'" not in verified_gradle:
    raise SystemExit("Verification failed: app version must be 0.3.0 (code 3)")

print("Project hardening verified: allowBackup=false, versionCode=3, versionName=0.3.0")
