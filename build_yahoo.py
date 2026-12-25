"""Combined Maps and Yahoo Mail source build. GPLv3.
Run python3 build_yahoo.py with build.sh's five arguments.
Yahoo Mail 26.49.3 builds 2005680 and 2005690.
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
    for patch in (root / "yahoo").glob("*.kt"):
        shutil.copy(patch, directory)
    shutil.copytree(root / "yahoo/java", work / "yahoo-java")
    script = (root / "build.sh").read_text()
    for old, new in [("Maps Android Auto add-on", "Maps and Yahoo Mail"),
                     ("Optional phone layout and Android Auto navigation for Google Maps", "Maps phone layout, Android Auto and Yahoo Mail patches")]:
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
                if not z.read("extensions/yahoo-mail-tools.mpe").startswith(b"dex\n"):
                    raise ValueError("Invalid Yahoo runtime")
                for suffix in ("Yahoo_HideAdsPatchKt", "Yahoo_BlockTrackingPatchKt", "Yahoo_RemovePermissionsPatchKt", "Yahoo_HideRatingPromptsPatchKt", "YahooInboxKt", "NativeNavigationPatchKt", "BottomSearchPatchKt"):
                    if not any(n.endswith("/" + suffix + ".class") for n in z.namelist()):
                        raise ValueError(suffix)
            (root / "dist").mkdir(exist_ok=True)
            shutil.copy(bundle, root / "dist")
