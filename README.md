# GPS Point 1.0.0

Android 8.0+ personal mock-location app. Package: com.barak.gpspoint.

## Use
1. Install the APK. Android may ask you to allow installation from your browser/files app.
2. In Android Settings, enable Developer options (usually tap Build number seven times).
3. In Developer options > Select mock location app, choose GPS Point.
4. Turn Android Location on.
5. Type an address, city or place name, then Search places. Hebrew and other languages are accepted by the phone's geocoder.
6. Select the correct result and check its full address/coordinates. Press Set mock location.
7. To change it, search/select another place and press Update mock location. Searching or selecting alone does not change the active point.
8. Stop inside the app or from its notification. Normal location providers are restored. Another app may show its old cached position for a while.

Coordinates are a separate optional offline fallback, not a second purpose for the search field. Enter decimal degrees in separate latitude/longitude fields with a dot as decimal separator.

## Limits and privacy
- Official Android mock-location providers only. No root, security bypass, hidden mode or anti-detection features.
- Some applications use different location sources or reject mock locations. Acceptance by other apps is not guaranteed.
- Search uses Android Geocoder. Availability, languages and accuracy depend on the device's provider and network. No API account/key is required by this app. Check the selected result; names can be ambiguous.
- Queries are handled by the device's geocoding service. The app adds no analytics or advertising and has no custom search server.
- Selected destination is stored locally. It is not started automatically on launch or reboot.
- A foreground notification and partial wake lock keep updates running while started. This uses battery. Android/manufacturer process restrictions can still stop the app; reopen and start again. On reopen, orphaned test providers are cleared if this app is still selected as mock provider.
- If another app keeps a stale point after stopping, allow it to refresh; you can also deselect GPS Point in Developer options. This app does not erase other apps' caches.
- Notification permission is requested on Android 13+. If declined, Android can put the service in Active apps instead of the notification drawer; use the app's Stop button.
- Automated tests do not guarantee real-device GPS behavior, live geocoding, or compatibility with other apps.

## Build and tests
Requires JDK 17, Gradle 8.9, Android SDK platform 35 and build-tools 35.0.0.
Set ANDROID_HOME or put your SDK path in local.properties as sdk.dir=/your/path.

    gradle testDebugUnitTest lintRelease assembleRelease

Output: app/build/outputs/apk/release/app-release-unsigned.apk.
For local testing, build a debug APK with `gradle assembleDebug`. Keep any release signing keys and passwords outside version control.

## Official Android references
https://developer.android.com/reference/android/location/LocationManager
https://developer.android.com/reference/android/location/Geocoder
https://developer.android.com/develop/background-work/services/fgs/service-types
https://developer.android.com/studio/debug/dev-options
