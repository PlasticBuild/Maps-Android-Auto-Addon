# Maps and Yahoo Mail for Morphe

[Download 0.2.21](https://github.com/PlasticBuild/PlasticBuild-Morphe-Patches/releases/download/v0.2.21/maps-android-auto-addon-0.2.21.mpp) · [Add Maps and Yahoo Mail to Morphe](https://morphe.software/add-source?github=PlasticBuild/PlasticBuild-Morphe-Patches) · [Source JSON](https://raw.githubusercontent.com/PlasticBuild/PlasticBuild-Morphe-Patches/main/patches-bundle.json)

> [!IMPORTANT]
> **Using Android Auto with Google Maps?** We designed and tested this add-on alongside [bearinmindcat’s original Google Maps patches](https://github.com/bearinmindcat/morphe-patches). [Add bearinmindcat’s source to Morphe Manager](https://morphe.software/add-source?github=bearinmindcat/morphe-patches) and keep **Maps and Yahoo Mail** enabled too.
>
> In **Expert mode**, open the original Maps package and select patches from both sources in the same run. Include bearinmindcat’s **Customization screen** to access **Android Auto options** in Maps. Yahoo Mail users only need **Maps and Yahoo Mail**.

## Phone search in Google Maps 26.44.06.1006895251

**If Maps stopped opening after 0.2.20**, refresh the same source and repatch the original Maps package with 0.2.21. Keep the same app package name and signing key so you can install over the affected build. There is no need to open the crashing app or clear its data. Updating the source alone leaves the installed app unchanged.

The 0.2.20 phone patch overwrote a number that Maps needs for four screen measurements. Version 0.2.21 preserves that value and checks the surrounding instructions before making the change. The button stack and both UI switches are still available.

1. Refresh **Maps and Yahoo Mail** in Morphe and check for **0.2.21**. Keep bearinmindcat’s source enabled. If you tried the standalone Maps Bottom Search source or a local beta, disable that copy first.
2. Reopen the original Maps APKM in Expert mode. The **Maps and Yahoo Mail** tab now has seven Maps patches. Turn off **Selected patches only** using the funnel if needed.
3. Check **Bottom search bar and shortcuts** alongside your usual patches. Keep bearinmindcat’s **Customization screen** selected for live settings. Repatch and install with your existing signing key.

Open **Customization → UI** in Maps. Both switches start on when you select the patch. You can change either one without repatching.

- **Bottom search bar** moves search and the shortcut row together. Turn it off to put them back at the top. Typing and results always use Maps’ normal top layout.
- **Stack map buttons** groups the buttons on the lower right. From the bottom up, they are Directions, My Location, compass and Layers. Turn it off to restore the separate groups. Maps still decides when to show each button.

These settings only affect the phone’s home map. The layout can return to the usual positions when a sheet or short window leaves too little room. Android Auto and Yahoo Mail are unchanged in 0.2.21.

The layout tests simulate both versions of the phone controls, including taps, repeated layout passes, keyboard visibility and folding. The DEX regression test checks the inputs of all four calculations in the patched Maps APK. It rejects 0.2.20 and passes on 0.2.21. Testing on a physical phone is pending.

## Yahoo Mail 26.49.3

Refresh **Maps and Yahoo Mail** in Morphe and check for **0.2.21**. Select the original Yahoo Mail 26.49.3 package for your device, either build 2005680 (standalone) or 2005690 (split). Use this source alone for Yahoo Mail. Check **Hide gift guide banner** in your saved selection, then repatch and install. This hides both the large inbox banner and the green holiday gift guide below Wishlists and Storage in the sidebar. Keep the same signing key to retain local data.

If you see 19 patches or a **Hide rating prompts** failure, long-press Yahoo Mail in **Apps**, open **Patch sources** and leave only **Maps and Yahoo Mail** selected for this app. Its 14 Yahoo patches include the four JoFSlash patches.

### Mail tools

Tap the purple **⋮** tab on the left edge of the mail window. Drag it up or down or across to the other side. Each of these three patches can be selected separately. Disable all three before patching to omit the tab.

| Morphe patch | How to use it |
| --- | --- |
| **Emails to Myself** | Select **Emails to Myself**, enter your address and tap **Search**. Yahoo searches the active mailbox for messages where that address is both sender and recipient. You can untick the option to remember the address. Search uses Yahoo’s usual service and may appear in search history. |
| **Local domain blocking** | Open **Blocked domains**. Enter domains such as `example.com` separated by commas or lines, save and reopen the inbox. Matching senders and subdomains are hidden across accounts on this device. Remove a rule to see the rows again. Mixed-sender conversations, your own messages and searches stay visible. Delivery, unread counts and ordinary notifications are unchanged. |
| **Reply reminders** | Open an email and choose **Remind me to reply**. Confirm the message and choose a delay from five minutes to one week. Enable Yahoo Mail notifications. Use **Manage reminders** to reopen or remove an entry. A notification also offers **In 1 hour** and **Done**. |

Reminders are scheduled on this device for the messages you pick. Android may delay them, especially during battery saving. A matching successful reply observed in the patched app clears the reminder. If you reply elsewhere, remove it manually. No automatic inbox scan runs. Reminders store identifiers and times in private, backup-excluded files. Subjects and senders stay out of the reminder file and notification text. The patch adds no permissions. Up to 40 reminders can be saved. Remove old reminders when you no longer need them.

### Existing Yahoo patches

- **Hide deal summaries** hides the retailer discount cards above opened emails.
- In Morphe **Expert mode**, tap the gear beside **Customize message navigation** before patching. Choose **Return to folder**, **Open next message**, **Open previous message** or **Use Yahoo default**. To change this selection, repatch the original app.
- The inbox gift guide, sponsored rows, Y+ toolbar button, sidebar Upgrade shortcut and Planner introductions can all be hidden. Planner remains accessible manually.
- Four patches from [JoFSlash](https://github.com/JoFSlash/morphe-patches/tree/1dea9edbcbf19c5ab542be20582e062ed42e5f7f) under GPLv3 cover Google ads, tracking, ad permissions and rating prompts. These patches leave your account subscription unchanged.

### Testing and building

Morphe Manager 2.12.0’s patching host (patcher 2.9.1 on a Linux JVM) applied all 14 patches to both builds, including the split package merge. The checks below cover the modified code and local logic. Signed-in device testing is pending.

- Run `bash tests/yahoo.sh ECJ_JAR ANDROID_ALL_JAR` using a runnable Android framework JAR for search, filter and reminder tests.
- Run `java -cp morphe-desktop-all.jar tests/YahooInboxCheck.java 2005680 patched.apk next` on JDK 21 to check a patched APK. Supply its build code and your navigation choice (`inherit`, `folder`, `next` or `previous`). This test expects all 14 Yahoo patches.

Build the combined bundle with Python 3 and curl using `python3 build_yahoo.py KOTLIN_LIB MORPHE_DESKTOP_JAR ANDROID_JAR ECJ_JAR D8_JAR`. Tested with Java 21, Kotlin 2.4.0, Android 14 framework, ECJ 3.40 and R8 8.7.18. The original build.sh builds Maps alone.

## Optional Maps incident diagnostic

Enable **Inspect native incident alerts** with bearinmindcat’s **Customization screen**. It is off by default. Start Maps fresh for each phone or car test. After navigating, park and open Customization on the phone before closing Maps. Scroll to Native alerts. Reopen the page to refresh.

The diagnostic shows whether the navigation callback ran, the last display check and incident preference, whether selected incident types reached the filter, and the last police or camera eligibility check. Unseen means the check was not observed in this app process. An incident type does not prove a user report or guarantee an alert was shown. Disconnecting Android Auto may change the last display.

This diagnostic adds no network requests, persistent storage or sign-in requirement. It does not change alert behavior, submit reports or enable missing data. Existing Maps network behavior is unchanged.

## Maps Android Auto add-on

The Maps add-on targets Google Maps 26.44.06.1006895251.
[Add bearinmindcat’s patches to Morphe Manager](https://morphe.software/add-source?github=bearinmindcat/morphe-patches), then select your Maps patches from that source and this add-on together in one **Expert mode** run.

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

Use `python3 build_yahoo.py KOTLIN_LIB MORPHE_DESKTOP_JAR ANDROID_JAR ECJ_JAR D8_JAR` for the combined release. Running `./build.sh` directly builds the Maps portion only. Run `python3 tests/phone.py ECJ_JAR` for simulated phone checks and `java -cp morphe-desktop-all.jar tests/BottomSearchCheck.java patched.apk` to inspect a patched Maps APK.

The build uses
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
