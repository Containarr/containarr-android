# Containarr for Android

Manage Containarr apps, Docker containers, reverse proxies, firewall policies, domains, backups, updates, and multiple servers from Android.

## Building

Open this directory in Android Studio, or run:

```shell
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The app supports Android 10 and newer. It needs network access and intentionally permits cleartext HTTP so it can connect to Containarr instances on a local network. Saved credentials are encrypted with Android Keystore and excluded from device backup.
