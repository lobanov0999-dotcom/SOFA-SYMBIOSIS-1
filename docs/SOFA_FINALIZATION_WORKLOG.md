# SOFA Finalization Work Log

This isolated branch unpacks and verifies the 0.4.8 JNI-integrated source archive.
No changes are made to main or to the CORE-10 experiment branches.
The workflow builds an offline arm64-v8a debug APK, verifies its signature and
checks that the packaged APK does not request INTERNET permission.
