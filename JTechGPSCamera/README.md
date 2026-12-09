# JTech GPS Camera — Android Studio project

A native Kotlin Android camera app project based on the supplied JTech GPS Camera design.

## Included functions
- Live camera preview using CameraX.
- Capture a photo and burn a GPS/date/time information panel into the image.
- Save photos to `Pictures/JTechGPS` in the device photo library.
- Write latitude/longitude GPS metadata into the JPEG EXIF tags when a location fix is available.
- Gallery lists the app's captured photos; tapping a photo reads its EXIF GPS coordinates and opens Google Maps at that pin.
- Camera flip button and location accuracy display.
- Custom launcher icon in all standard Android launcher densities.

## Build the APK
This workspace did not have the Android SDK or Gradle installed, so an APK could not be compiled here. Build it using Android Studio:

1. Install Android Studio (current stable) and the Android SDK Platform 35.
2. Open this `JTechGPSCamera` folder in Android Studio.
3. Allow Gradle sync to download the Android Gradle Plugin and dependencies.
4. Connect an Android phone with USB debugging enabled, or use an emulator with camera/location support.
5. Select **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
6. Android Studio will show the APK location, normally `app/build/outputs/apk/debug/app-debug.apk`.

For a distributable release APK, use **Build → Generate Signed Bundle / APK → APK** and create/store your own signing key securely.

## Notes
- Grant Camera and Location permissions. Enable device Location/GPS and allow precise location for best results.
- If the phone has not obtained a GPS fix, the photo is still saved with a visible “GPS location unavailable” notice, but it cannot open a map pin.
- Google Maps must be installed for the native Maps app experience; otherwise Android may open the map URL in a browser.
- The app currently uses the phone's device clock for the timestamp and the best available location provider. Accuracy depends on the phone and surroundings.


## GitHub Actions: automatic APK builds

The workflow at `.github/workflows/android-apk.yml` builds a debug APK on pushes to `main`, pull requests, and manual runs.

- Open the repository's **Actions** tab to view the build.
- When a run succeeds, open it and download the `JTechGPSCamera-debug-apk` artifact.
- To publish an APK under **Releases**, create and push a version tag, for example:

```bash
git tag v1.0.0
git push origin v1.0.0
```

The workflow attaches the debug APK to the GitHub Release. A debug APK is suitable for testing, not a production Play Store release. For public distribution, configure a protected Android signing key and build a signed release APK/AAB; never commit keystores or passwords to a public repository.
