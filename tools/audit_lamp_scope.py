"""Release 2.6.8 scope guard: only the requested lamp blueprint fix may ship."""
import hashlib
import json
from pathlib import Path
import zipfile

root = Path(__file__).resolve().parents[1]
baseline = root / "dist/2.6.7/GTL-Enhancedcore-2.6.7.jar"
artifact = root / "build/libs/GTL-Enhancedcore-2.6.8.jar"
with zipfile.ZipFile(baseline) as previous, zipfile.ZipFile(artifact) as current:
    before, after = set(previous.namelist()), set(current.namelist())
    added = sorted(after - before)
    removed = sorted(before - after)
    changed = sorted(name for name in before & after if previous.read(name) != current.read(name))
assert added == ["com/gtl/enhancedcore/integration/terminal/LampPlacement.class"], added
assert not removed, removed
assert changed == [
    "META-INF/MANIFEST.MF",
    "META-INF/mods.toml",
    "com/gtl/enhancedcore/common/data/machines/multiblock/GTLStructures.class",
], changed
report = {
    "baseline": str(baseline.relative_to(root)),
    "baseline_sha256": hashlib.sha256(baseline.read_bytes()).hexdigest(),
    "artifact": str(artifact.relative_to(root)),
    "sha256": hashlib.sha256(artifact.read_bytes()).hexdigest(),
    "added": added,
    "removed": removed,
    "changed": changed,
    "all_other_entries_identical": True,
    "incremental_builder_included": False,
}
output = root / "build/reports/lamp-scope.json"
output.parent.mkdir(exist_ok=True, parents=True)
output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report, ensure_ascii=False))
