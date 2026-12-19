"""Classify the frozen quartz factory catalog by audited stage and actual function.

The factory catalog is an independent, immutable snapshot. This tool deliberately
does not read planned_campus_machines.json, so later woodland changes cannot move
factory machines. Run with --check to verify the checked-in program.
"""
from __future__ import annotations

import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "src/main/resources/data/gtl_enhancedcore/worldgen"
CATALOG = DATA / "factory_campus_machines.json"
OUTPUT = DATA / "factory_campus_program.json"
FROZEN_SHA256 = "e2012d2259da80d2e599941dd6ec727d98f35c9d756c2b9a2f6a32245947224a"

# Every live reservation/shared machine is assigned explicitly. Names alone do
# not define stage: planningTier and its evidence come from the frozen catalog.
# The function review uses its audited runtime recipe types; controllers without
# recipe types have separate role evidence below.
DEPARTMENT_IDS = {
    "steam": """
        gtceu:bronze_large_boiler
        gtl_enhancedcore:industrial_steam_platform
        gtceu:dimensionally_transcendent_steam_boiler
        gtceu:heat_exchanger
        gtceu:supercritical_mega_steam_turbine
    """.split(),
    "ore": """
        gtceu:primitive_void_ore
        gtl_enhancedcore:basic_ore_processing_plant
        gtceu:digestion_tank
        gtceu:dissolving_tank
        gtceu:void_miner
        gtceu:ev_large_miner
        gtceu:large_chemical_bath
        gtceu:large_maceration_tower
        gtceu:large_rock_crusher
        gtceu:large_sifting_funnel
        gtl_enhancedcore:platinum_refining_matrix
        gtl_enhancedcore:quantum_mass_spectrum_array
        gtceu:flotation_cell_regulator
        gtceu:isa_mill
        gtl_enhancedcore:lanthanide_refining_hub
        gtceu:integrated_ore_processor
        gtceu:large_void_miner
        gtl_enhancedcore:void_constrained_mining_field
        gtceu:advanced_infinite_driller
        gtceu:advanced_integrated_ore_processor
        gtceu:bedrock_drilling_rig
        gtceu:holy_separator
        gtceu:rare_earth_centrifugal
        gtl_enhancedcore:hydrothermal_leaching_complex
        gtceu:advanced_rare_earth_centrifugal
        gtladditions:titan_crip_earthbore
        gtladditions:space_infinity_integrated_ore_processor
    """.split(),
    "metallurgy": """
        gtceu:electric_blast_furnace
        gtl_enhancedcore:large_furnace
        gtceu:implosion_compressor
        gtceu:pyrolyse_oven
        gtl_enhancedcore:processing_plus
        gtceu:vacuum_freezer
        gtceu:alloy_blast_smelter
        gtceu:blaze_blast_furnace
        gtceu:cold_ice_freezer
        gtceu:large_arc_smelter
        gtceu:large_cutter
        gtceu:large_extruder
        gtceu:large_material_press
        gtceu:large_pyrolyse_oven
        gtceu:large_solidifier
        gtceu:large_wiremill
        gtl_enhancedcore:plasma_machine_tool
        gtceu:electric_implosion_compressor
        gtceu:mega_alloy_blast_smelter
        gtceu:mega_blast_furnace
        gtceu:mega_vacuum_freezer
        gtceu:nano_forge_1
        gtceu:stellar_forge
        gtceu:super_blast_smelter
        gtl_enhancedcore:star_core_stripper
        gtceu:field_extruder_factory
        gtceu:mega_presser
        gtceu:mega_wiremill
        gtceu:superconducting_electromagnetism
        gtceu:dimensionally_transcendent_plasma_forge
        gtceu:star_ultimate_material_forge_factory
        gtceu:nano_core
        gtceu:gravitation_shockburst
        gtladditions:subatomic_transmutatioon_core
        gtladditions:atomic_transmutation_core
        gtladditions:forge_of_the_antichrist
        gtladditions:fuxi_bagua_heaven_forging_furnace
        gtladditions:recursive_reverse_array
    """.split(),
    "chemistry": """
        gtl_enhancedcore:mixing_plus
        gtl_enhancedcore:separating_plus
        gtceu:cracker
        gtceu:desulfurizer
        gtceu:distillation_tower
        gtceu:evaporation_plant
        gtceu:large_chemical_reactor
        gtceu:vacuum_drying_furnace
        gtceu:large_gas_collector
        gtceu:large_autoclave
        gtceu:large_centrifuge
        gtceu:large_distillery
        gtceu:large_electrolyzer
        gtceu:large_electromagnet
        gtceu:large_extractor
        gtceu:large_mixer
        gtl_enhancedcore:hadron_catalytic_refinery
        gtceu:chemical_plant
        gtceu:wood_distillation
        gtceu:large_cracker
        gtceu:petrochemical_plant
        gtceu:chemical_distort
        gtceu:large_chemical_plant
        gtceu:mega_distillery
        gtceu:crystalline_infinity
        gtceu:mega_canner
        gtceu:mega_extractor
        gtceu:advanced_vacuum_drying_furnace
        gtceu:dimensionally_transcendent_mixer
        gtceu:mega_fluid_heater
        gtladditions:inferno_cleft_smelting_vault
        gtladditions:dimensionally_transcendent_chemical_plant
        gtladditions:time_space_distorter
    """.split(),
    "precision": """
        gtl_enhancedcore:assembling_plus
        gtl_enhancedcore:universal_joint_factory
        gtceu:large_packer
        gtceu:assembly_line
        gtceu:large_assembler
        gtceu:large_circuit_assembler
        gtceu:large_engraving_laser
        gtl_enhancedcore:superconducting_fusion_assembler
        gtceu:precision_assembler
        gtceu:circuit_assembly_line
        gtceu:engraving_laser_plant
        gtladditions:arcane_cache_vault
        gtceu:component_assembly_line
        gtceu:mage_assembler
        gtceu:molecular_assembler_matrix
        gtceu:pcb_factory
        gtceu:aggregation_device
        gtceu:dimensional_focus_engraving_array
        gtceu:magic_manufacturer
        gtceu:suprachronal_assembly_line
        gtceu:sps_crafting
        gtceu:advanced_sps_crafting
        gtceu:create_aggregation
        gtceu:dragon_egg_copier
        gtladditions:space_scaling_instrument
        gtladditions:draconic_collapse_core
        gtladditions:lucid_etchdreamer
        gtceu:door_of_create
    """.split(),
    "biology": """
        gtceu:greenhouse
        gtceu:fishing_ground
        gtceu:large_brewer
        gtceu:large_greenhouse
        gtceu:large_incubator
        gtladditions:biological_simulation_laboratory
        gtladditions:biosphere_iii
        gtceu:huge_incubator
    """.split(),
    "energy": """
        gtceu:fission_reactor
        gtceu:neutron_activator
        gtceu:active_transformer
        gtceu:luv_compressed_fusion_reactor
        gtceu:luv_fusion_reactor
        gtceu:large_naquadah_reactor
        gtceu:zpm_compressed_fusion_reactor
        gtceu:zpm_fusion_reactor
        gtl_enhancedcore:neutron_control_factory
        gtceu:decay_hastener
        gtceu:uv_compressed_fusion_reactor
        gtceu:uv_fusion_reactor
        gtceu:cooling_tower
        gtceu:hyper_reactor
        gtceu:plasma_condenser
        gtceu:uhv_compressed_fusion_reactor
        gtceu:uhv_fusion_reactor
        gtl_enhancedcore:high_flux_breeder_reactor
        gtceu:uev_compressed_fusion_reactor
        gtceu:uev_fusion_reactor
        gtl_enhancedcore:dragon_field_proliferation_core
        gtceu:advanced_hyper_reactor
        gtceu:atomic_energy_excitation_plant
        gtl_enhancedcore:stellar_confinement_fusion_reactor
        gtceu:advanced_neutron_activator
        gtceu:annihilate_generator
        gtl_enhancedcore:extreme_reactor
        gtladditions:skeleton_shift_rift_engine
        gtladditions:planetary_ionisation_convergence_tower
    """.split(),
    "computation": """
        gtceu:data_bank
        gtceu:high_performance_computation_array
        gtceu:network_switch
        gtceu:research_station
        gtl_enhancedcore:weather_anchor
        gtceu:super_computation
        gtceu:create_computation
        gtceu:simulation_machine
    """.split(),
    "space": """
        gtceu:large_fragment_world_collection_machine
        gtceu:super_particle_collider
        gtceu:space_elevator
        gtceu:matter_fabricator
        gtladditions:primordial_evolution_nexus
        gtceu:dyson_sphere
        gtl_enhancedcore:infinity_singularity_compressor
        gtladditions:antientropy_condensation_center
        gtladditions:quantum_syphon_matrix
        gtladditions:taixu_turbid_array
        gtceu:a_mass_fabricator
        gtceu:element_copying
        gtceu:mass_fabricator
        gtceu:qft
        gtceu:space_probe_surface_reception
        gtladditions:macro_atomic_resonant_fragment_stripper
        gtceu:space_cosmic_probe_receivers
        gtl_enhancedcore:stellar_vortex_space_station
        gtladditions:space_elevator_mkii
        gtceu:eye_of_harmony
        gtl_enhancedcore:causality_terminal
        gtladditions:apocalyptic_torsion_quantum_matrix
        gtladditions:arcanic_astrograph
        gtladditions:heart_of_the_universe
    """.split(),
}

DEPARTMENTS = {
    "steam": ("B89457", "boiler-turbine-hall", "Steam supply and the universal steam production floor"),
    "ore": ("B7A779", "mineral-processing-hall", "Resource extraction, crushing, beneficiation and hydrometallurgy"),
    "metallurgy": ("C7795E", "foundry-sawtooth-hall", "Smelting, forming, cooling and advanced material forging"),
    "chemistry": ("68AAB0", "process-plant-hall", "Reaction, distillation, separation and bulk fluid processing"),
    "precision": ("7399B8", "clean-assembly-hall", "Mechanical components, electronics, assembly and packaging"),
    "biology": ("8DA16B", "glass-conservatory-hall", "Cultivation, fermentation, incubation and biological modules"),
    "energy": ("BE9B5C", "reactor-vault-hall", "Power generation, fusion, nuclear irradiation and thermal services"),
    "computation": ("8E8AB6", "research-control-hall", "Research data, computation, pattern storage and site control"),
    "space": ("998DB8", "orbital-gantry-hall", "Space logistics, exotic matter and cosmic-scale infrastructure"),
}

ROLE_EVIDENCE = {
    "gtceu:active_transformer": ("gtceu", "gtceu.machine.active_transformer.tooltip.1", "Aggregates and distributes energy inputs/outputs"),
    "gtceu:data_bank": ("gtceu", "gtceu.multiblock.data_bank.description", "Stores and supplies assembly-line research data"),
    "gtceu:high_performance_computation_array": ("gtceu", "gtceu.machine.high_performance_computation_array.tooltip.1", "Generates computation while consuming coolant and energy"),
    "gtceu:network_switch": ("gtceu", "gtceu.multiblock.network_switch.description", "Routes and allocates computation to research consumers"),
    "gtceu:advanced_infinite_driller": ("gtlcore", "gtceu.machine.advanced_infinite_driller.drilled_fluid.tooltip.1", "Extracts drilling fluid and requires active heat management"),
    "gtceu:super_computation": ("gtlcore", "gtceu.machine.super_computation.tooltip.0", "Generates computation according to supplied voltage tier"),
    "gtceu:create_computation": ("gtlcore", "gtceu.machine.create_computation.tooltip.0", "Creative computation source requiring MAX voltage"),
    "gtceu:simulation_machine": ("gtlcore", "gtceu.machine.simulation_machine.tooltip.0", "Copies and previews a scanned multiblock structure"),
    "gtladditions:biosphere_iii": ("gtladditions", "gtladditions.multiblock.biosphere_iii.tooltip.2", "Supplies power to Garden of Hermes modules"),
    "gtladditions:recursive_reverse_array": ("gtladditions", "gtladditions.multiblock.recursive_reverse_array.tooltip.0", "Binds to Forge of the Antichrist and supplies module slots"),
}

DEPENDENCY_JARS = {
    "gtceu": "gtceu-1.20.1-1.4.4.jar",
    "gtlcore": "gtlcore-1.2.3.2-fix4.jar",
    "gtladditions": "gtladditions-3.3.1Custom.jar",
}


def role_sources(catalog: dict) -> dict:
    """Resolve evidence to real JAR paths, including GTLCore's gtceu namespace."""
    sources = {}
    for namespace, filename in DEPENDENCY_JARS.items():
        artifact = ROOT / "libs" / filename
        digest = hashlib.sha256(artifact.read_bytes()).hexdigest()
        if digest != catalog["runtimeCoverage"]["dependencies"][filename]:
            raise ValueError(f"Function review dependency changed: {filename}")
        with zipfile.ZipFile(artifact) as jar:
            languages = [(name, json.loads(jar.read(name))) for name in jar.namelist()
                         if name.endswith("/lang/zh_cn.json")]
            for machine_id, (owner, key, role) in ROLE_EVIDENCE.items():
                if owner != namespace:
                    continue
                matches = [name for name, data in languages if key in data]
                if len(matches) != 1:
                    raise ValueError(f"Missing or ambiguous function text: {machine_id}/{key}")
                sources[machine_id] = {
                    "basis": "dependency-role-text",
                    "source": f"dependency:{filename}!{matches[0]}#{key}",
                    "sourceSha256": digest,
                    "role": role,
                }
            if namespace == "gtladditions":
                guide = "assets/gtladditions/guides/gtladditions/guide/machine/controller/planetary_ionisation_convergence_tower.md"
                text = jar.read(guide).decode("utf-8-sig")
                if "internal energy buffer outputs power to the outside" not in text:
                    raise ValueError("Planetary tower guide no longer confirms power output")
                sources["gtladditions:planetary_ionisation_convergence_tower"] = {
                    "basis": "dependency-controller-guide",
                    "source": f"dependency:{filename}!{guide}",
                    "sourceSha256": digest,
                    "role": "Pulsed EU generator with thermal containment, stored energy and dynamo/laser power output",
                }
    return sources


def phase(tier: int) -> str:
    return "early" if tier <= 3 else "mid" if tier <= 8 else "late"


def build_program() -> dict:
    raw = CATALOG.read_bytes()
    sha = hashlib.sha256(raw).hexdigest()
    if sha != FROZEN_SHA256:
        raise ValueError("Factory catalog changed; published factory geometry and identity are frozen")
    catalog = json.loads(raw)
    reviewed_roles = role_sources(catalog)
    originals = {entry["id"]: entry for entry in catalog["machines"]}
    reservations = {entry["id"]: entry for entry in catalog["reservations"]}
    shared = set(catalog["effectiveSharedIds"])
    effective = set(reservations) | shared
    assignment = {}
    for department, ids in DEPARTMENT_IDS.items():
        for machine_id in ids:
            if machine_id in assignment:
                raise ValueError(f"Duplicate function assignment: {machine_id}")
            assignment[machine_id] = department
    if set(assignment) != effective:
        raise ValueError(f"Unassigned={sorted(effective-set(assignment))}; extra={sorted(set(assignment)-effective)}")
    entries = []
    for machine_id in sorted(effective):
        original = originals[machine_id]
        entry = reservations.get(machine_id, original)
        tier = entry["planningTier"]
        placement = entry.get("placementTier", tier)
        department = assignment[machine_id]
        recipe_types = original.get("themeEvidence", {}).get("recipeTypes", [])
        evidence = {
            "basis": "audited-runtime-recipe-types",
            "source": f"factory_campus_machines.json#machines/{machine_id}/themeEvidence/recipeTypes",
            "recipeTypes": recipe_types,
        }
        if machine_id in reviewed_roles:
            evidence = reviewed_roles[machine_id]
        if recipe_types in ([], ["gtceu:dummy"]) and evidence["basis"] == "audited-runtime-recipe-types":
            raise ValueError(f"Missing role evidence: {machine_id}")
        tier_evidence = original["tierEvidence"]
        entries.append({
            "id": machine_id,
            "allocation": "dedicated" if machine_id in reservations else "shared",
            "copies": entry["copies"],
            "planningTier": tier,
            "placementTier": placement,
            "stage": entry["stage"],
            "placementStage": phase(placement),
            "department": department,
            "hallGroup": department + "-" + phase(placement),
            "tierEvidenceStatus": tier_evidence["status"],
            "tierEvidenceSource": tier_evidence["source"],
            "functionEvidence": evidence,
        })
    by_department = Counter(entry["department"] for entry in entries)
    dedicated_slots = Counter()
    for entry in entries:
        if entry["allocation"] == "dedicated":
            dedicated_slots[entry["department"]] += entry["copies"]
    return {
        "schemaVersion": 1,
        "presetIdentity": "CAMPUS_FACTORY",
        "reviewedDate": "2026-11-04",
        "catalogResource": "factory_campus_machines.json",
        "catalogSha256": sha,
        "frozenFrom": "planned_campus_machines.json on 2026-11-04; byte-identical independent snapshot",
        "boundary": "Stage uses audited construction voltage/component floor, not an exhaustive quest or material unlock graph. Function departments are architectural planning groups, not a change to recipes, machine behavior or binding range.",
        "groupingPolicy": "department + placementStage; early ULV-HV, mid EV-UV, late UHV-MAX. User-requested early machines retain original planningTier with the existing placementTier override. Large machines may occupy their own hall. Shared machines use the relevant departmental production floor without standalone machine markers.",
        "departments": [{
            "id": department,
            "nameKey": "gtl_enhancedcore.factory.department." + department,
            "accentRgb": details[0],
            "architecture": details[1],
            "function": details[2],
            "machineKinds": by_department[department],
            "dedicatedSlots": dedicated_slots[department],
        } for department, details in DEPARTMENTS.items()],
        "adjacencyHints": [
            {"ids": ["gtladditions:forge_of_the_antichrist", "gtladditions:recursive_reverse_array"], "reason": "The recursive array binds to one forge; keep their independent host/module envelopes nearby"},
            {"ids": ["gtceu:digestion_tank", "gtceu:dissolving_tank", "gtl_enhancedcore:basic_ore_processing_plant"], "reason": "Early mineral preparation and hydrometallurgy form one resource-processing department"},
            {"ids": ["gtceu:flotation_cell_regulator", "gtceu:isa_mill", "gtceu:integrated_ore_processor"], "reason": "Mid-stage ore-beneficiation process chain"},
            {"ids": ["gtceu:research_station", "gtceu:high_performance_computation_array", "gtceu:data_bank", "gtceu:network_switch"], "reason": "Research, computation and recipe data services belong near precision assembly"},
            {"ids": ["gtceu:bronze_large_boiler", "gtl_enhancedcore:industrial_steam_platform"], "reason": "The explicitly requested early steam capacity forms a common boiler/production complex"},
        ],
        "counts": {"machineKinds": len(entries), "dedicatedKinds": len(reservations), "dedicatedSlots": sum(dedicated_slots.values()), "sharedKinds": len(shared), "excludedModuleKinds": len(catalog["reservationPolicy"]["excludedModuleIds"])},
        "entries": entries,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    output = json.dumps(build_program(), ensure_ascii=False, indent=2) + "\n"
    if args.check:
        if OUTPUT.read_text(encoding="utf-8") != output:
            raise SystemExit("Factory campus program is stale")
        print("Factory catalog snapshot and 201 function/stage assignments verified")
    else:
        OUTPUT.write_text(output, encoding="utf-8", newline="\n")
        print(OUTPUT.relative_to(ROOT))


if __name__ == "__main__":
    main()
