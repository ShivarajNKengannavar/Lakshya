# Lakshya for Android

A small companion app: approve or skip matches by swiping, follow auto-apply progress, change the auto-apply mode, and get phone notifications for new matches (checked about once an hour). It talks directly to your own Lakshya, so your phone must be able to reach the computer running it (same Wi-Fi or your phone's hotspot).

## Install

Build it (below) or download the APK from a release, copy it to your phone, open it and allow installing from that source.

## Connect

1. On the computer running Lakshya, turn on phone access. On Windows, from the repository folder in an administrator PowerShell:
   `.\backend\allow-phone.ps1`
   It lets Lakshya through Windows Firewall on private networks only, and prints the address to type on the phone. With Docker, also publish the port on all interfaces: see docs/SELF-HOSTING.md.
2. In Lakshya on the computer: Settings, Connected devices, create a key of type **Phone app**.
3. In the app, enter the address and paste the key.

The key is stored encrypted on the phone and can be revoked any time in Settings, Connected devices.

## Build

Needs JDK 21 and the Android SDK (Android Studio installs both).

```
cd android
./gradlew assembleDebug      # Windows: gradlew.bat assembleDebug
```

The APK is `app/build/outputs/apk/debug/app-debug.apk`.
