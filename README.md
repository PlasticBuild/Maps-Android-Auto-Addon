# Maps and Yahoo Mail for Morphe

[Download 0.2.15](https://github.com/PlasticBuild/Maps-Android-Auto-Addon/releases/download/v0.2.15/maps-android-auto-addon-0.2.15.mpp) · [Add source](https://morphe.software/add-source?github=PlasticBuild/Maps-Android-Auto-Addon) · [Source JSON](https://raw.githubusercontent.com/PlasticBuild/Maps-Android-Auto-Addon/main/patches-bundle.json)

## Yahoo Mail 26.49.3

1. Refresh **Maps and Yahoo Mail** in Morphe and check for **0.2.15**. Use this source alone for Yahoo Mail.
2. Select an original Yahoo Mail 26.49.3 package for your device, either build 2005680 (standalone) or 2005690 (split). Open the patch selection and check both new patches if you use a saved selection.
3. **Hide deal summaries** is on by default. It hides the retailer discount cards above opened emails and leaves the email content intact.
4. In **Expert mode**, enable **Customize message navigation**, tap its gear and set **After deleting or moving a message**. Choose **Return to folder**, **Open next message**, **Open previous message** or **Use Yahoo default**. The last option keeps Yahoo’s existing behavior and is selected by default.
5. Patch and install. To change navigation later, change the option in Morphe and patch the original app again. Using the same signing key helps preserve your installed app and local data. Uninstalling deletes local data.

Both changes apply only to the patched app. They leave your Yahoo account settings and subscription unchanged.

All nine previous Yahoo patches are included. They hide the gift guide, sponsored inbox rows, the Y+ toolbar button, the Upgrade shortcut in the sidebar and Planner introductions. You can still open Planner manually. Settings, Notifications and plan management remain available. Four patches from [JoFSlash](https://github.com/JoFSlash/morphe-patches/tree/1dea9edbcbf19c5ab542be20582e062ed42e5f7f) under GPLv3 cover Google ads, tracking, ad permissions and rating prompts.

### Testing and building

Morphe Manager 2.12.0’s patching host (patcher 2.9.1 on a Linux JVM) applied all 11 patches to both builds, including a full XAPK merge. [Bytecode checks](tests/YahooInboxCheck.java) verified the output for all four navigation options on each build. Signed-in device testing is pending.

Run `java -cp morphe-desktop-all.jar tests/YahooInboxCheck.java 2005680 patched.apk next` with JDK 21 to check a patched APK. Substitute its original build code and the value you selected (`inherit`, `folder`, `next` or `previous`). The test expects all 11 Yahoo patches with the chosen navigation option.

Build the combined bundle with Python 3 and curl using `python3 build_yahoo.py KOTLIN_LIB MORPHE_DESKTOP_JAR ANDROID_JAR ECJ_JAR D8_JAR`. Tested with Java 21, Kotlin 2.4.0, Android 14 framework, ECJ 3.40 and R8 8.7.18. The original build.sh builds Maps alone.

## Maps Android Auto add-on

The Maps add-on targets Google Maps 26.44.06.1006895251.
Select the add-on and your bearinmindcat patches in the same Expert mode run.

- **Hide Google Maps corner logo** hides the map wordmark on the phone and in Android Auto. Enable it in Morphe before patching.
- **Hide on-map copyright line** hides the text credit along the map edge. This is a separate option in Morphe.
- **Android Auto options** adds three live switches and a dynamic zoom selector under **Customization →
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

## 0.2.11 Android Auto

Search opens the host keyboard and recent destinations directly. The empty field
offers Parking and More in the two host action slots. More opens a category grid.
Back returns to search. The host chooses action placement and keyboard visibility.

The gear opens Maps settings directly. On supported layouts a Dynamic zoom row
appears when the settings list and localized title are visible. Use minus and plus
to adjust the scale or tap the percentage for 100%. The same control is available
on the phone under Customization → Android Auto.

During projected guidance the add-on offsets the car's animated following zoom by
log2(scale), clamped to Maps levels 3–21. It never clicks a zoom button. At 100%
there is no offset. The previous +2 preference maps to 400%. Old values outside
the new 50–400% range are capped. Try 125% or 150% for a smaller change.
The native manual override takes precedence until reset.

Test build. Verify search, gear layout, manual reset and road-to-turn transitions on
a real host. Run python tests/search.py ECJ_JAR and python tests/zoom.py ECJ_JAR
for simulated search callbacks and camera output checks.
