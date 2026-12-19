"""Constrain 2.7.4 to two machine fixes, their text and two requested circuit ingredients."""
import hashlib
import json
from pathlib import Path
import zipfile

root = Path(__file__).resolve().parents[1]
baseline = root / "dist/2.7.3/GTL-Enhancedcore-2.7.3.jar"
artifact = root / "build/libs/GTL-Enhancedcore-2.7.4.jar"
assert hashlib.sha256(baseline.read_bytes()).hexdigest() == "f88e6254c178566bb50c3163973fcfe2ec1db44a782bc00f221ef65d4d938034"
allowed = {
    "META-INF/MANIFEST.MF", "META-INF/mods.toml",
    "assets/gtl_enhancedcore/lang/zh_cn.json", "assets/gtl_enhancedcore/lang/en_us.json",
    "data/gtl_enhancedcore/equipment_recipes.json",
    "com/gtl/enhancedcore/common/machine/CausalityTerminalMachine.class",
    "com/gtl/enhancedcore/common/machine/CausalityTerminalMachine$PatternEditorTab.class",
    "com/gtl/enhancedcore/common/machine/hatch/QuantumDataAccessHatchMachine.class",
    "com/gtl/enhancedcore/common/machine/hatch/QuantumDataAccessHatchMachine$1.class",
    "com/gtl/enhancedcore/mixin/gtceu/IvNativeTooltipMixin.class",
}
allowed_keys = {
    "tooltip.gtl_enhancedcore.causality_terminal.fishbig",
    "tooltip.gtl_enhancedcore.causality_terminal.output_random",
    "gui.gtl_enhancedcore.causality_terminal.idle",
    "gtl_enhancedcore.diagnostic.sample",
    "tooltip.gtl_enhancedcore.quantum_data_access_hatch.0",
    "tooltip.gtl_enhancedcore.quantum_data_access_hatch.1",
    "tooltip.gtl_enhancedcore.hyperstructural_chemical_distorter.tips",
    "tooltip.gtl_enhancedcore.hyperstructural_chemical_distorter.coil",
    "tooltip.gtl_enhancedcore.stellar_confinement_fusion_reactor.tips",
}
with zipfile.ZipFile(baseline) as old, zipfile.ZipFile(artifact) as new:
    before, after = set(old.namelist()), set(new.namelist())
    assert before == after, before ^ after
    changed = {name for name in before if old.read(name) != new.read(name)}
    assert changed <= allowed, changed - allowed
    for lang in ("zh_cn", "en_us"):
        path = f"assets/gtl_enhancedcore/lang/{lang}.json"
        previous, current = json.loads(old.read(path)), json.loads(new.read(path))
        assert previous.keys() == current.keys()
        assert {key for key in previous if previous[key] != current[key]} == allowed_keys
    path = "data/gtl_enhancedcore/equipment_recipes.json"
    expected, current = json.loads(old.read(path)), json.loads(new.read(path))
    replacements = {
        "stellar_confinement_fusion_reactor": ("gtceu:wetware_processor_mainframe", "kubejs:cosmic_mainframe"),
        "hyperstructural_chemical_distorter": ("gtceu:nano_processor_mainframe", "kubejs:exotic_mainframe"),
    }
    for recipe in expected["recipes"]:
        if recipe["output"] not in replacements:
            continue
        previous_item, new_item = replacements[recipe["output"]]
        ingredients = [i for i in recipe["ingredients"] if i.get("item") == previous_item]
        assert len(ingredients) == 1 and ingredients[0]["count"] == 16
        ingredients[0]["item"] = new_item
    assert expected == current, "Unrelated recipe cost or processing parameter changed"
report = {
    "baseline": str(baseline), "baseline_sha256": hashlib.sha256(baseline.read_bytes()).hexdigest(),
    "artifact": str(artifact), "sha256": hashlib.sha256(artifact.read_bytes()).hexdigest(),
    "changed": sorted(changed), "all_other_entries_byte_identical": True,
    "all_structure_resources_byte_identical": True,
    "all_other_mixins_byte_identical": True,
    "maintenance_policy_and_structure_bindings_byte_identical": True,
}
output = root / "build/reports/data-causality-scope.json"
output.parent.mkdir(parents=True, exist_ok=True)
output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report))
