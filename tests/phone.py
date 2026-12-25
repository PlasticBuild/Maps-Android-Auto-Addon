"""Run with python3 tests/phone.py ECJ_JAR. A simulated view tree, no Android device required."""
from pathlib import Path
import subprocess, sys, tempfile

root=Path(__file__).resolve().parents[1]
source=(root/'src/main/java/org/ungoogled/addon/phone/BottomSearch.java').read_text()
with tempfile.TemporaryDirectory() as d:
    temp=Path(d)
    # Replace Android imports with same-package doubles. The controller body is unchanged.
    (temp/'BottomSearch.java').write_text('\n'.join(
        line for line in source.splitlines() if not line.startswith('import android.')))
    subprocess.run(['java','-jar',sys.argv[1],'-17','-nowarn','-d',d,str(temp/'BottomSearch.java'),
                    str(root/'tests/PhoneLayoutTest.java')],check=True)
    subprocess.run(['java','-ea','-cp',d,'org.ungoogled.addon.phone.PhoneLayoutTest'],check=True)
