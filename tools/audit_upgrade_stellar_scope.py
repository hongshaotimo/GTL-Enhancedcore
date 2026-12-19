"""Bound the release diff against 2.7.6, including existing preview and placement behavior."""
import hashlib
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]
BASELINE = ROOT / "dist/2.7.6/GTL-Enhancedcore-2.7.6.jar"
ARTIFACT = ROOT / "build/libs/GTL-Enhancedcore-2.7.7.jar"
PACKAGE = "com/gtl/enhancedcore/"
CHANGED = {
    "META-INF/MANIFEST.MF", "META-INF/mods.toml", "gtl_enhancedcore.mixins.json",
    "assets/gtl_enhancedcore/lang/zh_cn.json", "assets/gtl_enhancedcore/lang/en_us.json",
    *{PACKAGE + path + ".class" for path in (
        "common/recipe/iv/IvMachineScope", "common/recipe/iv/IvNativeEngine",
        "common/recipe/iv/IvRecipeLogic", "common/registration/ProcessingMachineRegistration",
        "common/structure/GtlMegastructurePatterns", "mixin/gtceu/IvNativeMutableAccessor",
        "mixin/gtceu/MachineDefinitionStarUltimateForgeTooltipMixin")},
}
with zipfile.ZipFile(BASELINE) as before, zipfile.ZipFile(ARTIFACT) as after:
    old, new = set(before.namelist()), set(after.namelist())
    changed = {name for name in old & new if before.read(name) != after.read(name)}
    added, removed = new - old, old - new
    assert not removed, removed
    assert changed == CHANGED, changed ^ CHANGED
    for name in added:
        assert name.startswith((
            PACKAGE + "client/renderer/StellarForge",
            PACKAGE + "client/renderer/machine/StellarForge",
            PACKAGE + "mixin/gtceu/client/StellarForge",
            "assets/gtl_enhancedcore/shaders/core/stellar_",
            "assets/gtl_enhancedcore/stellar_forge_paths.json",
            PACKAGE + "common/recipe/IvMaintenancePolicy.",
            PACKAGE + "common/recipe/LightHunterRecipeCost.",
            PACKAGE + "mixin/gtceu/LightHunterRecipeBuilderMixin.",
            PACKAGE + "mixin/gtlcore/IvNativeMultipleAccessor.",
            "data/gtl_enhancedcore/structures/gtl/",
        )), name
    for locale in ("zh_cn", "en_us"):
        path = f"assets/gtl_enhancedcore/lang/{locale}.json"
        previous, current = json.loads(before.read(path)), json.loads(after.read(path))
        assert previous.keys() <= current.keys()
        assert "gtl_enhancedcore.tooltip.light_hunter_opv" not in current
    assert not any("LightHunterProgression" in name or "/audit/" in name for name in new)

report = {
    "baseline": str(BASELINE), "artifact": str(ARTIFACT),
    "sha256": hashlib.sha256(ARTIFACT.read_bytes()).hexdigest(),
    "changed": sorted(changed), "added": sorted(added),
    "existing_structure_resources_unchanged": True,
    "preview_and_terminal_code_unchanged": True,
    "all_other_existing_entries_byte_identical": True,
}
destination = ROOT / "build/reports/upgrade-stellar-scope.json"
destination.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report))
