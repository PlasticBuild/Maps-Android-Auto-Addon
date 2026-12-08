# Maps Android Auto add-on

This separate Morphe source targets Google Maps 26.44.06.1006895251.
Select the add-on and your bearinmindcat patches in the same Expert mode run.

- **Hide Google Maps corner logo** hides the map wordmark on the phone and in Android Auto. Enable it in Morphe before patching.
- **Hide on-map copyright line** hides the text credit along the map edge. This is a separate option in Morphe.
- **Android Auto options** adds three live switches under **Customization →
  Android Auto**. Keep bearinmindcat's **Customization screen** patch enabled.
  Maps still reads its own saved settings. A startup setting takes effect the
  next time Maps creates the car view.
- **Native navigation for any Android Auto host** presents Maps' own car UI
  through the public Android for Cars protocol. Official Android Auto is
  recognized by certificate. For a community host, enter its
  `package.name=SHA256` pair under **Trusted community hosts**. Use the APK
  signing certificate's 64-digit SHA-256 fingerprint without colons. Separate
  multiple entries with commas. The host must implement the standard car app
  protocol. Android Auto's rules for loading navigation apps still apply.

- **Hide additional sponsored search cards** applies the existing
  **Hide sponsored content** switch to the phone search-list assembly and card renderer. A final check collapses a result
  row when its visible views carry the paid disclosure and an ad menu or place action.
  **Customization → Hide Telemetry → Search filter status** shows this session's
  row counts. **Inspect next search** checks native view classes and resource IDs
  on your phone for up to one minute. Its report stays in the app.
  Keep bearinmindcat's **Hide ads and clutter** patch enabled.

The adapter binds to the internal car interface in this specific Google Maps
build. A newer Maps APK requires checking those bindings. The separately
installed bearinmindcat source can update through Morphe as usual.

The runtime uses a dedicated package within the namespace that bearinmindcat
excludes from its scans of stock Maps. This keeps its UI and search patches
focused on Maps code when both sources are enabled.

## Build

Run `./build.sh KOTLIN_LIB MORPHE_DESKTOP_JAR ANDROID_JAR ECJ_JAR D8_JAR` with
JetBrains Kotlin compiler libraries (tested with 2.4.0 from Gradle 9.7.1),
Morphe Desktop 2.5.0's all-in-one JAR, the Android 36 SDK platform JAR,
ECJ 3.43.0, and R8/D8 8.13.17. The build needs Java 21 and Python 3. The
output is in `dist/`. Building requires no bearinmindcat source or bundle.
See NOTICE for the adapter's source and attribution.
