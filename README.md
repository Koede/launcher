# Perigee

An Android launcher with everything on the home screen: every app, widgets, folders, its own pull-down notification shade, and an island round the camera for music, calls, timers and messages. Android 10 and up. No libraries, no internet permission.

**Get the APK:** `perigee.apk` on the [`builds`](../../tree/builds) branch, rebuilt on every push. Builds are signed with a throwaway key unless the repo has the secrets `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD`; without them, uninstall before installing a newer one.

**Use it**
- Swipe down anywhere for the shade, up for search.
- Touch and hold an icon for its menu, or keep holding and drag it. Drop one icon on another to make a folder.
- Touch and hold empty space to add widgets, change the wallpaper or sort everything.
- Double-tap empty space to lock the phone.
- Tap the island to open it, swipe it sideways to switch or dismiss, swipe down on it for the shade.

**Work on it:** `./gradlew :app:installDebug`. `test/drive.py` runs the launcher on an emulator and takes a picture of every step.

Icons are from [Lucide](https://lucide.dev) (ISC). The clock is set in Bricolage Grotesque (SIL OFL, licence in `licenses/`).
