#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 5 ]]; then
    echo "Usage: $0 KOTLIN_LIB MORPHE_DESKTOP_JAR ANDROID_JAR ECJ_JAR D8_JAR" >&2
    exit 2
fi

kotlin_lib="$(realpath "$1")"
morphe_jar="$(realpath "$2")"
android_jar="$(realpath "$3")"
ecj_jar="$(realpath "$4")"
d8_jar="$(realpath "$5")"
cd "$(dirname "$0")"
build_dir="$(mktemp -d)"
trap 'rm -rf "$build_dir"' EXIT
mkdir -p "$build_dir"/{patch-java,patch-dex,car-java,car-dex,phone-java,phone-dex,compile-only} dist

# Use the JDK's core classes when compiling with ECJ and Android's framework classes for Android APIs.
python3 - "$android_jar" "$build_dir/framework.jar" <<'PY'
import sys
from zipfile import ZIP_STORED, ZipFile

with ZipFile(sys.argv[1]) as original, ZipFile(sys.argv[2], "w", ZIP_STORED) as framework:
    for name in original.namelist():
        if name.endswith(".class") and not name.startswith(("java/", "javax/", "org/w3c/", "org/xml/", "module-info")):
            framework.writestr(name, original.read(name))
PY

java -cp "$kotlin_lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -nowarn \
    -language-version 2.2 -api-version 2.2 -Xmetadata-version=2.2.0 \
    -module-name maps_android_auto_addon -jvm-target 17 -no-stdlib -no-reflect \
    -classpath "$morphe_jar" -d "$build_dir/patch-java" src/main/kotlin/maps/androidauto/addon/patch/*.kt
java -jar "$ecj_jar" -17 -proc:none -nowarn -classpath "$build_dir/framework.jar" \
    -d "$build_dir/compile-only" src/compileOnly/java/com/facebook/litho/*.java
java -jar "$ecj_jar" -17 -proc:none -nowarn -classpath "$build_dir/framework.jar:$build_dir/compile-only" \
    -d "$build_dir/car-java" src/main/java/org/ungoogled/addon/androidauto/*.java

# The combined build stages Yahoo separately so its runtime cannot enter Maps.
java -jar "$ecj_jar" -17 -proc:none -nowarn -classpath "$build_dir/framework.jar" \
    -d "$build_dir/phone-java" src/main/java/org/ungoogled/addon/phone/*.java

if [[ -d yahoo-java ]]; then
    mkdir -p "$build_dir"/{mail-java,mail-dex}
    java -jar "$ecj_jar" -17 -proc:none -nowarn -classpath "$build_dir/framework.jar" \
        -d "$build_dir/mail-java" yahoo-java/*.java
fi

python3 - "$build_dir" <<'PY'
import sys
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

build = Path(sys.argv[1])
for component in ("patch", "car", "phone", "mail"):
    classes = build / f"{component}-java"
    if not classes.is_dir():
        continue
    with ZipFile(build / f"{component}.jar", "w", ZIP_DEFLATED) as archive:
        for path in sorted(classes.rglob("*.class")):
            archive.write(path, path.relative_to(classes))
PY

java -cp "$d8_jar" com.android.tools.r8.D8 --min-api 26 --lib "$android_jar" \
    --classpath "$morphe_jar" --output "$build_dir/patch-dex" "$build_dir/patch.jar"
java -cp "$d8_jar" com.android.tools.r8.D8 --min-api 29 --lib "$(dirname "$(dirname "$(realpath "$(command -v java)")")")" --lib "$android_jar" \
    --classpath "$build_dir/compile-only" --output "$build_dir/car-dex" "$build_dir/car.jar"
java -cp "$d8_jar" com.android.tools.r8.D8 --min-api 29 --lib "$android_jar" \
    --output "$build_dir/phone-dex" "$build_dir/phone.jar"
if [[ -f "$build_dir/mail.jar" ]]; then
    java -cp "$d8_jar" com.android.tools.r8.D8 --min-api 24 --lib "$(dirname "$(dirname "$(realpath "$(command -v java)")")")" --lib "$android_jar" \
        --output "$build_dir/mail-dex" "$build_dir/mail.jar"
fi

python3 - "$build_dir" <<'PY'
import sys
import time
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

build = Path(sys.argv[1])
manifest = "\r\n".join((
    "Manifest-Version: 1.0",
    "Name: Maps Android Auto add-on",
    "Description: Optional phone layout and Android Auto navigation for Google Maps",
    "Version: 0.2.21",
    f"Timestamp: {int(time.time() * 1000)}",
    "License: GPLv3",
    "Patcher-Version: 2.0.0",
    "",
    "",
))
bundle = Path("dist/maps-android-auto-addon-0.2.21.mpp")
with ZipFile(bundle, "w", ZIP_DEFLATED) as archive:
    archive.writestr("META-INF/MANIFEST.MF", manifest)
    classes = build / "patch-java"
    for path in sorted(classes.rglob("*")):
        if path.is_file():
            archive.write(path, path.relative_to(classes))
    archive.write(build / "patch-dex/classes.dex", "classes.dex")
    archive.write(build / "car-dex/classes.dex", "extensions/maps-android-auto-addon.mpe")
    archive.write(build / "phone-dex/classes.dex", "extensions/maps-phone-search.mpe")
    if (build / "mail-dex/classes.dex").exists():
        archive.write(build / "mail-dex/classes.dex", "extensions/yahoo-mail-tools.mpe")
    archive.write("LICENSE")
    archive.write("NOTICE")
print(bundle)
PY
