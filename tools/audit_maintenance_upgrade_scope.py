"""Keep 2.7.3 limited to two optional maintenance ports; preserve all upgraded structures."""
import hashlib
import json
from pathlib import Path
import zipfile

root = Path(__file__).resolve().parents[1]
baseline = root / "dist/2.7.2/GTL-Enhancedcore-2.7.2.jar"
artifact = root / "build/libs/GTL-Enhancedcore-2.7.3.jar"
added_expected = {
    "com/gtl/enhancedcore/common/structure/MegastructureMaintenancePolicy.class",
}
allowed = {
    "META-INF/MANIFEST.MF", "META-INF/mods.toml",
    "assets/gtl_enhancedcore/lang/zh_cn.json", "assets/gtl_enhancedcore/lang/en_us.json",
    "com/gtl/enhancedcore/common/structure/GtlMegastructurePatterns.class",
    "com/gtl/enhancedcore/mixin/gtceu/IvNativeTooltipMixin.class",
}
with zipfile.ZipFile(baseline) as old, zipfile.ZipFile(artifact) as new:
    before, after = set(old.namelist()), set(new.namelist())
    assert not before - after, before - after
    assert after - before == added_expected, (after - before) ^ added_expected
    changed = {name for name in before & after if old.read(name) != new.read(name)}
    assert changed <= allowed, changed - allowed
report = {
    "baseline": str(baseline), "baseline_sha256": hashlib.sha256(baseline.read_bytes()).hexdigest(),
    "artifact": str(artifact), "sha256": hashlib.sha256(artifact.read_bytes()).hexdigest(),
    "added": sorted(added_expected), "changed": sorted(changed),
    "all_other_entries_byte_identical": True,
    "all_structure_resources_byte_identical": True,
    "all_recipe_logic_byte_identical": True,
}
output = root / "build/reports/maintenance-upgrade-scope.json"
output.parent.mkdir(parents=True, exist_ok=True)
output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report))
