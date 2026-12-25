"""Experimental combined build. Run python3 build_yahoo.py with build.sh's five
arguments. --prepare-only checks source assembly without compiling. GPLv3.
The three XML selectors are hypotheses pending a signed 26.49.3 test.
Do not publish until verified on a signed-in device. No APK is bundled.
"""
import hashlib
import io
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

REV = "1dea9edbcbf19c5ab542be20582e062ed42e5f7f"
SHA = "43019d93c1f7bbb1d1042167b8c9c0d70f3cec96cd366e91ea1a8eb6038651ec"
SOURCE = "https://github.com/JoFSlash/morphe-patches"
PATCH = r'''
package app.jofslash.patches.yahoomail.ads

import app.jofslash.patches.shared.elements
import app.jofslash.patches.yahoomail.shared.Constants.COMPATIBILITY_YAHOO_MAIL
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch

// Match dedicated view IDs only. Never inspect message text or hide a parent.
private fun hideDedicatedViews(title: String, vararg ids: String) = resourcePatch(
    name = title,
    description = "Experimental for Yahoo Mail 26.49.3. Disable if no dedicated layout is found.",
    default = false
) {
    category("Ads")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        var hits = 0
        val resources = get("res")
        for (dir in resources.listFiles().orEmpty()) {
            if (dir.name != "layout" && !dir.name.startsWith("layout-")) continue
            for (file in dir.listFiles().orEmpty()) {
                if (file.extension != "xml" || file.readText().let { text -> ids.none { text.contains("/$it\"") } }) continue
                document("res/${dir.name}/${file.name}").use { xml ->
                    for (view in xml.elements("*")) {
                        val id = view.getAttribute("android:id")
                        if (ids.none { id == "@id/$it" || id == "@+id/$it" }) continue
                        if (view.tagName in setOf("merge", "fragment", "ViewStub", "include")) continue
                        view.setAttribute("android:visibility", "gone")
                        view.setAttribute("android:layout_height", "0dp")
                        view.setAttribute("android:layout_width", "0dp")
                        hits++
                    }
                }
            }
        }
        if (hits == 0) throw PatchException("$title found no dedicated views. Disable this option.")
    }
}

val yahooBannerPatch = hideDedicatedViews("Hide promotional banners",
    "inbox_promo_banner", "shopping_promo_banner", "gift_guide_banner")
val yahooSponsoredPatch = hideDedicatedViews("Hide sponsored inbox rows",
    "inbox_ad_row", "native_ad_row", "message_list_ad_container")
val yahooPlusPatch = hideDedicatedViews("Hide Yahoo Plus promotions",
    "yahoo_plus_button", "mail_plus_upsell", "ymail_plus_upsell_button", "toolbar_upsell_button")
'''

def prepare(root, work):
    data = subprocess.check_output(["curl", "-fsSL", "https://codeload.github.com/JoFSlash/morphe-patches/zip/" + REV])
    if hashlib.sha256(data).hexdigest() != SHA:
        raise ValueError("Unexpected upstream archive")
    directory = work / "src/main/kotlin/maps/androidauto/addon/patch"
    directory.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        base = "morphe-patches-" + REV + "/patches/src/main/kotlin/app/jofslash/patches/"
        names = [n for n in archive.namelist() if n.startswith(base + "yahoomail/") and n.endswith(".kt")]
        if len(names) != 5:
            raise ValueError(names)
        names += [base + "shared/" + n + ".kt" for n in ("AdSdks", "Manifest", "MethodLookup", "RatingPrompts", "Trackers")]
        for name in names:
            dest = directory / ("Yahoo_" + Path(name).name)
            if dest.exists():
                raise ValueError(dest)
            dest.write_bytes(archive.read(name))
    (directory / "YahooLayouts.kt").write_text(PATCH)
    script = (root / "build.sh").read_text()
    for old, new in [("0.2.11", "0.2.12-dev.1"), ("Maps Android Auto add-on", "Maps and Yahoo Mail"),
                     ("Optional Android Auto navigation for Google Maps", "Maps Android Auto and Yahoo Mail patches")]:
        if old not in script:
            raise ValueError("Recheck Maps build script before combining")
        script = script.replace(old, new)
    (work / "build.sh").write_text(script)
    with (work / "NOTICE").open("a") as notice:
        notice.write(f"\nYahoo Mail and shared Kotlin sources by JoFSlash and contributors, GPLv3. {SOURCE}/tree/{REV}\n")

if __name__ == "__main__":
    root = Path(__file__).resolve().parent
    check = sys.argv[1:] == ["--prepare-only"]
    if not check and len(sys.argv) != 6:
        sys.exit(__doc__)
    with tempfile.TemporaryDirectory() as temp:
        work = Path(temp)
        if not check:
            shutil.copytree(root / "src", work / "src")
            for name in ("LICENSE", "NOTICE"):
                shutil.copy(root / name, work)
        prepare(root, work)
        subprocess.run(["bash", "-n", work / "build.sh"], check=True)
        if not check:
            subprocess.run(["bash", work / "build.sh", *sys.argv[1:]], check=True)
            bundle, = (work / "dist").glob("*.mpp")
            with zipfile.ZipFile(bundle) as z:
                for suffix in ("Yahoo_HideAdsPatchKt", "Yahoo_BlockTrackingPatchKt", "Yahoo_RemovePermissionsPatchKt", "Yahoo_HideRatingPromptsPatchKt", "YahooLayoutsKt", "NativeNavigationPatchKt"):
                    if not any(n.endswith("/" + suffix + ".class") for n in z.namelist()):
                        raise ValueError(suffix)
            (root / "dist").mkdir(exist_ok=True)
            shutil.copy(bundle, root / "dist")
