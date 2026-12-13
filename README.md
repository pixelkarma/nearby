# Nearby

Nearby sends files and optional chat messages directly between devices on the same local network. It has no accounts and does not write chat messages or transfer history to disk. Transfers are active only while the app is open; received files are saved only after the user chooses a destination.

## Build

Use JDK 17 and Android SDK 35.

- Android APK: `./gradlew :composeApp:assembleDebug`
- macOS app image: `./gradlew :composeApp:createDistributable`
- Desktop tests: `./gradlew :composeApp:desktopTest`

The macOS app asks for local-network access. The Android app uses local-network sockets and does not contact a server.

