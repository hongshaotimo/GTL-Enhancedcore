"""Assert that the 2.7.2 release only changes the structure adapter and ten blueprints."""
import hashlib
import json
from pathlib import Path
import zipfile

from import_structure_upgrades import CASINGS, ROOT

baseline = ROOT / "dist/2.7.1/GTL-Enhancedcore-2.7.1.jar"
artifact = ROOT / "build/libs/GTL-Enhancedcore-2.7.2.jar"
resource = "data/gtl_enhancedcore/structures/gtl/"
allowed = {"META-INF/MANIFEST.MF", "META-INF/mods.toml",
           "com/gtl/enhancedcore/common/structure/GtlMegastructurePatterns.class"}
added_expected = {resource + name + ".pattern.gz" for name in CASINGS} | {resource + "upgrades.json"}
with zipfile.ZipFile(baseline) as before, zipfile.ZipFile(artifact) as after:
    old, new = set(before.namelist()), set(after.namelist())
    added, removed = new - old, old - new
    changed = {name for name in old & new if before.read(name) != after.read(name)}
    assert not removed, removed
    assert added == added_expected, added ^ added_expected
    assert changed <= allowed, changed - allowed
report = {"baseline": str(baseline), "baseline_sha256": hashlib.sha256(baseline.read_bytes()).hexdigest(),
          "artifact": str(artifact), "sha256": hashlib.sha256(artifact.read_bytes()).hexdigest(),
          "added": sorted(added), "changed": sorted(changed),
          "all_other_entries_byte_identical": True}
output = ROOT / "build/reports/structure-upgrade-scope.json"
output.parent.mkdir(parents=True, exist_ok=True)
output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report))
