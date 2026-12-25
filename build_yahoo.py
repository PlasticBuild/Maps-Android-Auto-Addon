"""Combined Maps and Yahoo Mail source build. GPLv3.
Run python3 build_yahoo.py with build.sh's five arguments.
Tested against the standalone 26.49.3 APK, build 2005680.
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

import app.jofslash.patches.shared.methodOf
import app.jofslash.patches.yahoomail.shared.Constants.COMPATIBILITY_YAHOO_MAIL
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.Opcode

private const val flux = "Lcom/yahoo/mail/flux/"
private const val modules = flux + "modules/"
private const val listType = "Ljava/util/List;"
private val stateArgs = listOf(flux+"state/m;", flux+"state/m7;")

val yahooBannerPatch = bytecodePatch(name="Hide gift guide banner",
    description="Skip gift guide insertion in the inbox.", default=true) {
    category("Ads")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        val m = methodOf(modules+"emaillist/composables/f7;", "g", stateArgs + listType)
        val code = m.implementation!!.instructions
        require(m.returnType == listType && m.accessFlags and 8 != 0 &&
            code.any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == modules+"wishlist/giftguides/h0;" } &&
            code[57].opcode == Opcode.RETURN_OBJECT && (code[57] as OneRegisterInstruction).registerA == m.implementation!!.registerCount-1)
        m.addInstructions(0, "return-object p2")
    }
}

val yahooSponsoredPatch = bytecodePatch(name="Hide sponsored inbox rows",
    description="Return no inbox ad slots. Leaves mail and search results alone.", default=true) {
    category("Ads")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        val m = methodOf(modules+"emaillist/selectors/a;", "a", listOf(modules+"coremail/contextualstates/d6;") + stateArgs)
        require(m.returnType == listType && m.implementation!!.instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "getEmailListAdSlotItems"
        })
        m.addInstructions(0, """
            invoke-static {}, Ljava/util/Collections;->emptyList()Ljava/util/List;
            move-result-object v0
            return-object v0
        """.trimIndent())
    }
}

val yahooPlusPatch = bytecodePatch(name="Hide Yahoo Plus header icon",
    description="Remove the Y+ offer from the mail toolbar.", default=true) {
    category("Ads")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        val m = methodOf(modules+"coremail/uimodel/v;", "a", stateArgs)
        val code = m.implementation!!.instructions
        require((code[5] as ReferenceInstruction).reference.toString() == flux+"z;->MAIL_PLUS_HEADER_NEW_ICON:"+flux+"z;" &&
            code[6].opcode == Opcode.INVOKE_STATIC && code[7].opcode == Opcode.MOVE_RESULT &&
            (code[7] as OneRegisterInstruction).registerA == 1 && code[8].opcode == Opcode.IF_EQZ &&
            (code[8] as OneRegisterInstruction).registerA == 1)
        m.replaceInstruction(7, "const/4 v1, 0x0")
    }
}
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
            data = archive.read(name)
            if name.endswith("yahoomail/shared/Constants.kt"):
                data = data.replace(b"ApkFileType.APKS", b"ApkFileType.APK").replace(b"            AppTarget(version = null, isExperimental = true),", b"")
            dest.write_bytes(data)
    (directory / "YahooLayouts.kt").write_text(PATCH)
    script = (root / "build.sh").read_text()
    for old, new in [("0.2.11", "0.2.12"), ("Maps Android Auto add-on", "Maps and Yahoo Mail"),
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

