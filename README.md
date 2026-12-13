# Volume Booster (Android)

Boosts everything the phone plays (speaker, wired and Bluetooth headphones) with a big slider from +0 to +320 dB.

## Option A: Android Studio
1. Unzip, then File > Open > pick the `VolumeBooster` folder.
2. Let Gradle sync (Android Studio downloads Gradle 8.11.1 itself).
3. Plug in your phone with USB debugging on and press Run, or Build > Build APK(s).

## Option B: get the APK from GitHub (no Android Studio)
1. Make a new GitHub repo and upload everything in this folder (keep the `.github` folder).
2. Open the repo's Actions tab: the "Build APK" job runs on its own.
3. When it's green, open the run and download `VolumeBooster-apk` under Artifacts. Unzip it and install the APK on your phone (allow "install unknown apps").

## Notes
- Phone volume should be at max for the biggest boost (there's a button for it).
- "Mode" in the app shows how it's boosting. If it says "Per-app only", your phone blocks
  whole-phone boost and only apps that announce their audio (Spotify, many players) get boosted.
- Past roughly +20 dB it mostly gets distorted, not louder. Careful with headphones.
