# Nearby

Nearby sends files and optional chat messages directly between devices on the same local network. It has no accounts and does not write chat messages or transfer history to disk. Transfers are active only while the app is open; received files are saved only after the user chooses a destination.

The home screen has a broadcast switch and shows the current name. Turning broadcasting off stops discovery beacons while keeping chat and file transfers available. A blank name falls back to the device name, or `unknown`; the running device is excluded from the nearby list. The gear opens settings for the display name and update controls.

## Build

Use JDK 17 and Android SDK 35.

- Android APK: `./gradlew :composeApp:assembleDebug`
- macOS app image: `./gradlew :composeApp:createDistributable`
- Desktop tests: `./gradlew :composeApp:desktopTest`

## Publish a test release

Install and authenticate GitHub CLI once with `brew install gh` and `gh auth login`. Then run `./release.sh` from a clean checkout on the Mac. The script increments the patch version in `VERSION`, runs the desktop tests, builds the Android APK and macOS DMG, commits and pushes the version tag, and publishes those assets as a public GitHub Release in `pixelkarma/nearby`.

The Android test APK uses the local Android debug signing key. Keep publishing from the same Mac and preserve `~/.android/debug.keystore` so existing installs can accept updates. The Android installer still asks the user to confirm an update. On macOS the update button downloads and opens the DMG; replace the app in Applications from that disk image.

The **Auto-check updates** preference checks the latest public GitHub Release when the home screen opens. The **Check for updates** button checks manually when auto-check is off; once an update is available, that same button becomes **Update** and downloads it only after the user presses it. Android then asks the user to confirm installation; macOS opens the DMG for the user to replace Nearby in Applications. Update assets are SHA-256 checked before use. Chat, display name, and transfer status remain in memory only; the updater stores its downloaded installer in the platform cache or Downloads folder.

The macOS app asks for local-network access. The Android app uses local-network sockets and does not contact a server for Nearby communication. GitHub is contacted only when the user checks for or downloads an app update.

