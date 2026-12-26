# AniX – Android app (APK)

`app/src/main/assets/index.html` is the web app (pictures are embedded in it) - the same code that is developed with Claude.
The Java code only shows it in a WebView and lets the Download button save wallpapers to Pictures/AniX.

## Get the APK without installing anything (GitHub does the build)
1. Create a repository on github.com and upload everything from this folder
   (keep the `.github` folder; on a phone use "Upload files" and add them in groups).
2. Open the **Actions** tab > **Build APK** > wait about 4 minutes (green tick).
3. Open that run > **Artifacts** > download **AniX-apk** (a zip with `AniX.apk`).
4. Send AniX.apk to your phone and open it. Allow "install unknown apps" when Android asks.

To publish it as a download on the Releases page, push a tag like `v1.3-alpha`:
the workflow attaches AniX.apk to a release automatically.

## Build it yourself
Open this folder in Android Studio and choose Build > Build APK(s).

## Updating the app later
Ask Claude for the new web files, replace `app/src/main/assets/index.html` and `app/src/main/assets/images/`,
upload to GitHub, and the new APK is built again. Bump `versionCode` in `app/build.gradle` for each release.

Requires Android 10 or newer. Picking images for the AniX Editor opens the phone gallery (no storage permission needed). The APK is signed with a debug key, which is fine for sharing and testing.
