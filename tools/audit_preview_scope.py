"""Assert that preview/terminal performance work did not alter machines, recipes, or geometry."""
import hashlib
import json
from pathlib import Path
import zipfile

root = Path(__file__).resolve().parents[1]
before = root / "dist/2.7.5/GTL-Enhancedcore-2.7.5.jar"
version = next(line.split("=", 1)[1] for line in (root / "gradle.properties").read_text().splitlines()
               if line.startswith("modVersion="))
after = root / f"build/libs/GTL-Enhancedcore-{version}.jar"
protected = (
    "data/", "assets/gtl_enhancedcore/models/", "assets/gtl_enhancedcore/textures/",
    "com/gtl/enhancedcore/common/machine/", "com/gtl/enhancedcore/common/recipe/",
    "com/gtl/enhancedcore/common/registration/", "com/gtl/enhancedcore/integration/iv/",
)
with zipfile.ZipFile(before) as old, zipfile.ZipFile(after) as new:
    original = set(old.namelist())
    current = set(new.namelist())
    assert original <= current, f"Removed entries: {original - current}"
    changed = sorted(name for name in original if old.read(name) != new.read(name))
    assert not any(name.startswith(protected) for name in changed), changed
    report = {
        "baseline": str(before), "artifact": str(after),
        "sha256": hashlib.sha256(after.read_bytes()).hexdigest(),
        "protected_entries_identical": sum(name.startswith(protected) for name in original),
        "changed_entries": changed, "added_entries": sorted(current - original),
    }
(root / "build/reports/preview-scope.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report, ensure_ascii=False))
