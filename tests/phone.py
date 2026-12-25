"""Run with python3 tests/phone.py ECJ_JAR. A simulated view tree, no Android device required."""
from pathlib import Path
import subprocess, sys, tempfile

root=Path(__file__).resolve().parents[1]
source=(root/'src/main/java/org/ungoogled/addon/phone/BottomSearch.java').read_text()
# The installed patch fills in this bridge with a write to Maps' Compose state.
# Record writes here without requiring a device or Maps classes on the JVM.
stub='private static void publish(Object state, boolean value) {}'
assert source.count(stub)==1, 'Expected one unpatched Compose bridge'
source=source.replace(stub,stub[:-1]+' ((PhoneLayoutTest.ControlsState) state).set(value); }')
with tempfile.TemporaryDirectory() as d:
    temp=Path(d)
    # Replace Android imports with same-package doubles.
    (temp/'BottomSearch.java').write_text('\n'.join(
        line for line in source.splitlines() if not line.startswith('import android.')))
    subprocess.run(['java','-jar',sys.argv[1],'-17','-nowarn','-d',d,str(temp/'BottomSearch.java'),
                    str(root/'tests/PhoneLayoutTest.java')],check=True)
    subprocess.run(['java','-ea','-cp',d,'org.ungoogled.addon.phone.PhoneLayoutTest'],check=True)
