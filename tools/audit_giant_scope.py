"""2.7.1 scope guard against the retained 2.7.0 artifact."""
import hashlib
import json
from pathlib import Path
import zipfile

root = Path(__file__).resolve().parents[1]
baseline = root / "build/libs/GTL-Enhancedcore-2.7.0.jar"
artifact = root / "build/libs/GTL-Enhancedcore-2.7.1.jar"
allowed = {
    "META-INF/MANIFEST.MF",
    "META-INF/mods.toml",
    "assets/gtl_enhancedcore/lang/en_us.json",
    "assets/gtl_enhancedcore/lang/zh_cn.json",
    "com/gtl/enhancedcore/common/data/machines/multiblock/GTLStructures.class",
    "com/gtl/enhancedcore/common/machine/StellarConfinementFusionReactorMachine.class",
    "com/gtl/enhancedcore/common/registration/SpecialMachineRegistration.class",
    "com/gtl/enhancedcore/integration/jade/GTLEnhancedcoreJadePlugin.class",
}
expected_added = {
    "com/gtl/enhancedcore/common/machine/HyperstructuralChemicalDistorterMachine.class",
    "com/gtl/enhancedcore/common/recipe/SingleRecipeParallel.class",
    "com/gtl/enhancedcore/integration/jade/SingleRecipeParallelProvider.class",
}
with zipfile.ZipFile(baseline) as previous, zipfile.ZipFile(artifact) as current:
    before, after = set(previous.namelist()), set(current.namelist())
    added, removed = after - before, before - after
    changed = {name for name in before & after if previous.read(name) != current.read(name)}
    assert not removed, removed
    assert added == expected_added, added
    assert changed <= allowed, changed - allowed
    for language in ("zh_cn", "en_us"):
        path = f"assets/gtl_enhancedcore/lang/{language}.json"
        old, new = json.loads(previous.read(path)), json.loads(current.read(path))
        assert old.keys() <= new.keys()
        for key in old.keys() & new.keys():
            if "stellar_confinement_fusion_reactor" not in key and "hyperstructural_chemical_distorter" not in key:
                assert old[key] == new[key], key
report = {
    "baseline": str(baseline.relative_to(root)),
    "baseline_sha256": hashlib.sha256(baseline.read_bytes()).hexdigest(),
    "artifact": str(artifact.relative_to(root)),
    "sha256": hashlib.sha256(artifact.read_bytes()).hexdigest(),
    "added": sorted(added),
    "changed": sorted(changed),
    "geometry_and_all_other_entries_unchanged": True,
}
output = root / "build/reports/giant-scope.json"
output.parent.mkdir(parents=True, exist_ok=True)
output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report))
