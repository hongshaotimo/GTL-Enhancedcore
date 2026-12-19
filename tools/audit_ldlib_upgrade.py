"""Compare the exact local LDLib artifacts and the classes used by the preview mixins."""
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
OLD = ROOT / "libs/ldlib-forge-1.20.1-1.0.33.jar"
NEW = ROOT / "libs/ldlib-forge-1.20.1-1.0.33.b.jar"
JAVAP = Path(r"C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin\javap.exe")
TARGETS = (
    "com/lowdragmc/lowdraglib/client/scene/WorldSceneRenderer.class",
    "com/lowdragmc/lowdraglib/gui/widget/SceneWidget.class",
    "com/lowdragmc/lowdraglib/utils/BlockInfo.class",
    "com/lowdragmc/lowdraglib/utils/TrackedDummyWorld.class",
)


def public_api(jar, name):
    output = subprocess.check_output([str(JAVAP), "-classpath", str(jar), "-public", name],
                                     encoding="utf-8", errors="replace")
    return {line.strip() for line in output.splitlines() if line.strip().startswith("public ")}


def main():
    with zipfile.ZipFile(OLD) as old, zipfile.ZipFile(NEW) as new:
        changed = [name for name in old.namelist() if name in new.namelist() and old.read(name) != new.read(name)]
        targets = {name: old.read(name) == new.read(name) for name in TARGETS}
        assert all(targets.values()), "Review changed preview mixin targets before reusing the old hooks"
        api = {}
        for entry in changed:
            if not entry.endswith(".class"):
                continue
            name = entry[:-6].replace("/", ".")
            previous, current = public_api(OLD, name), public_api(NEW, name)
            api[name] = {"removed": sorted(previous - current), "added": sorted(current - previous)}
        report = {
            "old_sha256": hashlib.sha256(OLD.read_bytes()).hexdigest(),
            "new_sha256": hashlib.sha256(NEW.read_bytes()).hexdigest(),
            "changed_entries": changed,
            "preview_targets_byte_identical": targets,
            "public_api_changes": api,
            "limits": "Binary/API comparison only. Rendering and resource reload require the isolated client tests.",
        }
    destination = ROOT / "build/reports/ldlib-1.0.33.b-audit.json"
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"changed_entries": len(changed), "unchanged_preview_targets": len(targets),
                      "report": str(destination)}))


if __name__ == "__main__":
    main()
