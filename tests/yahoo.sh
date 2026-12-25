#!/usr/bin/env bash
# Run with ECJ and an executable Android framework jar (e.g. Robolectric android-all 14).
set -euo pipefail
compiler=$(realpath "$1")
android=$(realpath "$2")
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# Compile against JDK core types and the Android APIs used here.
python3 - "$android" "$work/framework.jar" <<'PYTHON'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as src, zipfile.ZipFile(sys.argv[2], "w") as dst:
    for name in src.namelist():
        if name.endswith(".class") and name.startswith(("android/", "org/json/")):
            dst.writestr(name, src.read(name))
PYTHON
java -jar "$compiler" -17 -proc:none -nowarn -cp "$work/framework.jar" -d "$work" \
  yahoo/java/*.java tests/{SelfMailCheck,DomainFilterCheck,ReminderQueueCheck}.java
for name in SelfMailCheck DomainFilterCheck ReminderQueueCheck; do
    java -ea -cp "$work:$android" "org.ungoogled.addon.yahoo.$name"
done
# The fixtures substitute only the Yahoo reader and local cancellation sink.
java -jar "$compiler" -17 -proc:none -nowarn -cp "$work/framework.jar" -d "$work/reply" \
  yahoo/java/ReplyTarget.java tests/reply/*.java
java -ea -cp "$work/reply:$android" org.ungoogled.addon.yahoo.ReplyTests
