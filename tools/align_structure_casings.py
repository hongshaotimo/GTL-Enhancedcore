"""Recolor imported solid casings, retaining native controllers and functional predicates."""
import argparse
import copy
import json
from pathlib import Path

# Reviewed against native workableCasingRenderer registrations, not arbitrary neighboring decoration.
REPLACEMENTS = {
    "crystalline_infinity": ("gtlcore:molecular_casing", "gtlcore:extreme_strength_tritanium_casing"),
    "mega_distillery": ("gtlcore:uev_hermetic_casing", "gtceu:clean_machine_casing"),
    "mega_extractor": ("gtlcore:molecular_casing", "gtlcore:hyper_mechanical_casing"),
    "suprachronal_assembly_line": ("gtlcore:dimensionally_transcendent_casing", "gtlcore:molecular_casing"),
    "mega_fluid_heater": ("gtceu:high_power_casing", "gtlcore:iridium_casing"),
    "advanced_sps_crafting": ("gtlcore:iridium_casing", "gtceu:fusion_casing_mk2"),
    "star_ultimate_material_forge_factory": ("gtlcore:iridium_casing", "gtlcore:molecular_casing"),
    # Native nano_core renders hyper casing but declares naquadah appearance. Do not alter either API.
    "nano_core": ("gtceu:inert_machine_casing", "gtlcore:hyper_mechanical_casing"),
    "gravitation_shockburst": ("gtceu:inert_machine_casing", "gtlcore:create_casing"),
    "advanced_neutron_activator": ("gtceu:inert_machine_casing", "gtlcore:sps_casing"),
    "antientropy_condensation_center": ("gtceu:inert_machine_casing", "gtlcore:antifreeze_heatproof_machine_casing"),
    "advanced_integrated_ore_processor": ("gtceu:uev_machine_casing", "gtceu:robust_machine_casing"),
    "atomic_energy_excitation_plant": ("gtceu:uev_machine_casing", "gtlcore:dimensionally_transcendent_casing"),
    "mage_assembler": ("gtceu:uhv_machine_casing", "gtlcore:iridium_casing"),
    "superconducting_electromagnetism": ("gtceu:inert_machine_casing", "gtlcore:lafium_mechanical_casing"),
}
MANIFESTS = ("manifest.json", "upgrades.json", "upgrades_20260927.json")
ROOT = Path(__file__).resolve().parents[1]
RESOURCE = ROOT / "src/main/resources/data/gtl_enhancedcore/structures/gtl"


def align(name, source):
    result = copy.deepcopy(source)
    # October 27 replacements carry the user's complete reviewed palette.
    # Their explicit hatch fallback is independent of the old body recoloring.
    if result.get("sourceRevision") == "user-request-20261027":
        return result
    if name not in REPLACEMENTS:
        return result
    old, new = REPLACEMENTS[name]
    hatch = result["bindings"]["#"]
    if result.get("casingReplacements") == {old: new}:
        return result
    if hatch["fallback"] != old:
        raise ValueError(f"{name}: imported hatch panel changed; review the palette")
    changed = 0
    for symbol, binding in result["bindings"].items():
        if symbol == "#" or binding.get("block") != old:
            continue
        if symbol == "@" or binding["mode"] not in {"literal", "original"} or binding.get("properties"):
            raise ValueError(f"{name}/{symbol}: cannot recolor a functional/stateful predicate")
        # Reuse the existing solid-casing predicate, never its hatch-capable parent.
        result["bindings"][symbol] = (
            {"mode": "casing", "sample": list(hatch["sample"]), "block": new}
            if new == hatch["block"] else {"mode": "literal", "block": new, "properties": {}}
        )
        changed += 1
    if not changed:
        raise ValueError(f"{name}: surrounding casing is absent")
    hatch["fallback"] = new
    result["hatchFallback"] = new
    result["casingReplacements"] = {old: new}
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="Apply the reviewed mechanical palette migration")
    args = parser.parse_args()
    pending = {}
    for filename in MANIFESTS:
        manifest = json.loads((RESOURCE / filename).read_text(encoding="utf-8"))
        for name, spec in manifest.items():
            # Withdraw the previous texture-only attempt and its three inconsistent panel overrides.
            spec.pop("appearance", None)
            for binding in spec["bindings"].values():
                binding.pop("override", None)
            manifest[name] = align(name, spec)
            if name in REPLACEMENTS:
                old, new = REPLACEMENTS[name]
                print(f"{name}: {old} -> {new}")
        pending[filename] = json.dumps(manifest, ensure_ascii=False, indent=2) + "\n"
    if args.write:
        for filename, text in pending.items():
            (RESOURCE / filename).write_text(text, encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
