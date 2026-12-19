"""Generate campus bounds from the current, registered structure resources.

Run with --check in verification. Never infer a controller from the letter C:
large_furnace uses A and the singularity compressor uses ~. Coordinates in the
output are LEFT/UP/FRONT pattern coordinates, with Y increasing from bottom to top.
The machines array retains audited definitions; reservations applies the current
layout policy separately, including full-module bounds and upgrade families.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import itertools
import re
import struct
import subprocess
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
STRUCTURES = ROOT / "src/main/resources/data/gtl_enhancedcore/structures"
OUTPUT = ROOT / "src/main/resources/data/gtl_enhancedcore/worldgen/planned_campus_machines.json"
RUNTIME_FIXTURE = ROOT / "tools/fixtures/planned_campus_runtime_inventory.json"
PROGRESSION_FIXTURE = ROOT / "tools/fixtures/planned_campus_progression.json"
RESERVATIONS_FIXTURE = ROOT / "tools/fixtures/planned_campus_reservations.json"
PREFIX = "/data/gtl_enhancedcore/structures/"
MANIFESTS = ("manifest.json", "upgrades.json", "upgrades_20260927.json",
             "lucid_etchdreamer.json", "super_particle_collider.json",
             "upgrades_20261013.json", "upgrades_20261102.json")

# Registration IDs, not old/unused pattern file names. Allocation is decided
# after geometry is known; small machines share the central production floor.
OWN = {
    "large_furnace": ("large_furnace", "A", "early"),
    "industrial_steam_platform": ("steam_platform", "C", "early"),
    "basic_ore_processing_plant": ("ore_plant", "C", "early"),
    "processing_plus": ("plus_factory", "C", "early"),
    "assembling_plus": ("plus_factory", "C", "early"),
    "separating_plus": ("plus_factory", "C", "early"),
    "mixing_plus": ("plus_factory", "C", "early"),
    "platinum_refining_matrix": ("bxjljzstructure", "C", "early"),
    "plasma_machine_tool": ("plasma_machine_tool", "C", "mid"),
    "hadron_catalytic_refinery": ("hadron_catalytic_refinery", "C", "mid"),
    "quantum_mass_spectrum_array": ("quantum_mass_spectrum_array", "C", "mid"),
    "superconducting_fusion_assembler": ("superconducting_fusion_assembler", "C", "mid"),
    "universal_joint_factory": ("integrated_universal_factory", "C", "mid"),
    "lanthanide_refining_hub": ("lanthanide_refining_hub", "C", "mid"),
    "neutron_control_factory": ("zzkzgc", "C", "mid"),
    "void_constrained_mining_field": ("voidconstrainedminingfieldstructure", "C", "mid"),
    "hydrothermal_leaching_complex": ("hydrothermal_leaching_complex", "C", "mid"),
    "weather_anchor": ("weather_anchor", "C", "late"),
    "causality_terminal": ("causality_terminal", "C", "late"),
    "infinity_singularity_compressor": ("qdys", "~", "late"),
    "star_core_stripper": ("star_core_stripper", "C", "late"),
    "high_flux_breeder_reactor": ("high_flux_breeder_reactor", "C", "late"),
    "extreme_reactor": ("extreme_reactor", "C", "late"),
    "dragon_field_proliferation_core": ("dragonfieldproliferationcorestructure", "C", "late"),
    "stellar_confinement_fusion_reactor": ("stellarconfinementfusionreactorstructure", "C", "late"),
    "stellar_vortex_space_station": ("stellar_vortex_space_station", "C", "late"),
}

# Legacy extraction grouping; final stage is derived from audited planningTier.
MID = set("advanced_vacuum_drying_furnace cooling_tower field_extruder_factory holy_separator "
          "mega_canner mega_distillery mega_extractor mega_presser mega_wiremill mega_fluid_heater "
          "advanced_integrated_ore_processor component_assembly_line super_blast_smelter "
          "wood_distillation pcb_factory a_mass_fabricator huge_incubator".split())

# Current ADD definitions outside our full replacements. Method numbers are
# checked against the installed JAR, so dependency changes fail visibly.
# Fields: registration ID, pattern factory lambda, binary resource (None=inline),
# controller symbol, source relative axes. All 40 live ADD definitions are covered.
ADD_NATIVE = [
    ("atomic_transmutation_core", 12, None, "~", "LEFT UP FRONT"),
    ("subatomic_transmutatioon_core", 14, "subatomic_transmutatioon_core", "~", "LEFT UP FRONT"),
    ("astral_convergence_nexus", 16, None, "~", "LEFT UP FRONT"),
    ("nebula_reaper", 18, None, "~", "LEFT UP FRONT"),
    ("arcane_cache_vault", 24, None, "~", "LEFT UP FRONT"),
    ("space_scaling_instrument", 26, "arcane_cache_vault", "W", "LEFT UP FRONT"),
    ("draconic_collapse_core", 29, "draconic_collapse_core", "E", "LEFT UP FRONT"),
    ("biological_simulation_laboratory", 36, "biological_simulation_laboratory", "~", "LEFT UP FRONT"),
    ("taixu_turbid_array", 48, "taixu_turbid_array", "T", "RIGHT UP BACK"),
    ("planetary_ionisation_convergence_tower", 54, "planetary_ionisation_convergence_tower", "Z", "LEFT UP FRONT"),
    ("inferno_cleft_smelting_vault", 56, "inferno_cleft_smelting_vault", "L", "LEFT UP FRONT"),
    ("time_space_distorter", 60, "time_space_distorter", "~", "LEFT UP FRONT"),
    ("forge_of_the_antichrist", 67, "forge_of_the_antichrist", "~", "LEFT DOWN BACK"),
    ("recursive_reverse_array", 71, "recursive_reverse_forge", "V", "LEFT UP FRONT"),
    ("catalytic_cascade_array", 73, "recursive_reverse_forge_module", "F", "BACK UP RIGHT"),
    ("magnetorheological_convergence_core", 75, "recursive_reverse_forge_module", "F", "BACK UP RIGHT"),
    ("spacetime_stasis_device", 77, "recursive_reverse_forge_module", "F", "BACK UP RIGHT"),
    ("supratemporal_boosting_engine", 79, "recursive_reverse_forge_module", "F", "BACK UP RIGHT"),
    ("heliofusion_exoticizer", 81, "forge_of_the_antichrist_module", "~", "LEFT UP FRONT"),
    ("helioflare_power_forge", 83, "forge_of_the_antichrist_module", "~", "LEFT UP FRONT"),
    ("heliofluix_melting_core", 85, "forge_of_the_antichrist_module", "~", "LEFT UP FRONT"),
    ("heliothermal_plasma_fabricator", 87, "forge_of_the_antichrist_module", "~", "LEFT UP FRONT"),
    ("heliophase_leyline_crystallizer", 89, "forge_of_the_antichrist_module", "~", "LEFT UP FRONT"),
    ("dimension_focus_infinity_crafting_array", 94, "dimension_focus_infinity_crafting_array", "~", "LEFT UP BACK"),
    ("primordial_evolution_nexus", 99, "primordial_evolution_nexus", "H", "LEFT UP FRONT"),
    ("biosphere_iii", 101, "biosphere_iii", "|", "LEFT UP FRONT"),
    ("garden_of_hermes", 103, "biosphere_iii_module", "B", "LEFT UP FRONT"),
    ("space_elevator_mkii", 105, "space_elevator_mkii", "P", "LEFT UP FRONT"),
]


def add_binary(raw: bytes, marker: str):
    """Read GTLASB2/3 dictionary grids without expanding millions of cells."""
    assert raw[:7] in (b"GTLASB2", b"GTLASB3") and raw[7] == 1
    length = struct.unpack_from(">H", raw, 8)[0]
    offset = 10 + length
    modern = raw[:7] == b"GTLASB3"
    order_index = raw[offset] if modern else 0
    offset += modern
    a, r, w, count = struct.unpack_from(">HHHH", raw, offset)
    offset += 8
    rows = [raw[offset + i*w:offset + (i+1)*w].decode("ascii") for i in range(count)]
    offset += count*w
    indices = (list(raw[offset:]) if modern and count <= 256 else
               list(struct.unpack_from(">" + str(a*r) + "H", raw, offset)))
    assert len(indices) == a*r
    order = list(itertools.permutations(range(3)))[order_index]
    dims = [0, 0, 0]
    for target, value in zip(order, (a, r, w)):
        dims[target] = value
    anchors = []
    for index, row_index in enumerate(indices):
        for column, char in enumerate(rows[row_index]):
            if char == marker:
                point = [0, 0, 0]
                for target, value in zip(order, (index//r, index%r, column)):
                    point[target] = value
                anchors.append(point[::-1])
    assert len(anchors) == 1, (marker, anchors)
    return dims[::-1], anchors[0]


def add_native_entries(covered):
    jar = ROOT / "libs/gtladditions-3.3.1Custom.jar"
    bytecode = subprocess.run(["javap", "-c", "-p", "-classpath", str(jar),
        "com.gtladd.gtladditions.common.machine.multiblock.MultiBlockMachine"],
        check=True, capture_output=True, text=True).stdout
    factories = subprocess.run(["javap", "-c", "-p", "-classpath", str(jar),
        "com.gtladd.gtladditions.common.machine.multiblock.structure.MultiBlockStructure"],
        check=True, capture_output=True, text=True).stdout
    artifact_hash = hashlib.sha256(jar.read_bytes()).hexdigest()
    registration_parts = bytecode.split("// Method com/gtladd/gtladditions/api/registry/GTLAddRegistration.multiblock:")
    registered = {re.findall(r"// String (.*)", part)[-1] for part in registration_parts[:-1]}
    retired = {"light_hunter_space_station", *("nexus_satellite_factory_mk" + str(i) for i in range(1, 5))}
    already = {entry["id"].split(":", 1)[1] for entry in covered if entry["id"].startswith("gtladditions:")}
    assert registered - retired - already == {entry[0] for entry in ADD_NATIVE}, "Review changed ADD registrations"
    with zipfile.ZipFile(jar) as archive:
        for machine_id, number, resource, marker, axes_text in ADD_NATIVE:
            method_name = "_init_$lambda$" + str(number)
            expression = (r"private static final com\.gregtechceu\.gtceu\.api\.pattern\.BlockPattern "
                          + re.escape(method_name) + r"\([^\n]+\n    Code:\n(.*?)(?=\n  (?:private|public|static)|\Z)")
            match = re.search(expression, bytecode, re.S)
            assert match, (machine_id, method_name)
            method = match[1]
            before_controller = method[:method.index("Predicates.controller:")]
            strings = re.findall(r"// String (.*)", before_controller)
            assert strings[-1] == marker, (machine_id, "controller predicate changed")
            if resource:
                path = "assets/gtladditions/structures/multiblock/" + resource + ".bin"
                raw = archive.read(path)
                source_size, source_controller = add_binary(raw, marker)
                # Confirm directions in the real resource factory, never an old decompile.
                factory = next(body for body in re.split(r"\n  private static final ", factories)
                               if "// String multiblock/" + resource + ".bin" in body)
                actual_axes = re.findall(r"RelativeDirection\.([A-Z]+):", factory)
                assert (actual_axes or ["LEFT", "UP", "FRONT"]) == axes_text.split(), machine_id
                source = "/" + path
            else:
                # Only the four small, literal upstream factories use inline aisles.
                grid_part = method[:method.index("Predicates.controller:")]
                aisles = []
                for part in grid_part.split("FactoryBlockPattern.aisle:")[:-1]:
                    rows = re.findall(r"// String (.*)", part)
                    aisles.append(rows)
                assert len({len(rows) for rows in aisles}) == 1
                assert len({len(row) for rows in aisles for row in rows}) == 1
                source_size = [len(aisles[0][0]), len(aisles[0]), len(aisles)]
                points = [(x, y, z) for z, rows in enumerate(aisles) for y, row in enumerate(rows)
                          for x, char in enumerate(row) if char == marker]
                assert len(points) == 1
                source_controller = list(points[0])
                raw = "\n".join(row for rows in aisles for row in rows).encode("ascii")
                source = "class:com.gtladd.gtladditions.common.machine.multiblock.MultiBlockMachine#" + method_name
            repetitions = {"mode": "fixed", "sourceAisles": source_size[2],
                           "minimum": source_size[2], "maximum": source_size[2]}
            source_size = source_size.copy()
            source_controller = source_controller.copy()
            if machine_id == "taixu_turbid_array":
                assert "bipush        10" in factory and "bipush        16" in factory
                repetitions = {"mode": "maximum", "sourceAisles": source_size[2],
                               "minimum": source_size[2], "maximum": source_size[2] + 15,
                               "ranges": [{"aisle": 10, "minimum": 1, "maximum": 16}]}
                if source_controller[2] > 10:
                    source_controller[2] += 15
                source_size[2] += 15
            size = [0, 0, 0]
            controller = [0, 0, 0]
            for axis, dimension, coordinate in zip(axes_text.split(), source_size, source_controller):
                target = {"LEFT": 0, "RIGHT": 0, "UP": 1, "DOWN": 1, "FRONT": 2, "BACK": 2}[axis]
                size[target] = dimension
                controller[target] = dimension - 1 - coordinate if axis in ("RIGHT", "DOWN", "BACK") else coordinate
            x, y, z = controller
            yield {"id": "gtladditions:" + machine_id, "stage": "late", "size": size,
                "controller": controller, "frontFacing": "north", "upwardsFacing": "up", "flipped": False,
                "groundOffset": [size[0]-1-x, y, size[2]-1-z], "controllerForward": [0, 0, -1],
                "patternResource": source, "patternSha256": hashlib.sha256(raw).hexdigest(),
                "patternHashDefinition": "SHA-256 of source binary resource or inline ASCII rows joined by LF",
                "sourceManifest": "libs/gtladditions-3.3.1Custom.jar", "sourceArtifactSha256": artifact_hash,
                "sourceFactory": method_name, "sourceAxes": axes_text.split(),
                "controllerSymbol": marker, "repetitions": repetitions}


def pattern_data(relative: str, marker: str):
    raw = gzip.decompress((STRUCTURES / relative).read_bytes())
    lines = raw.decode("ascii").splitlines()
    width, height, depth = map(int, lines[0].split())
    assert len(lines) == 1 + height * depth, relative
    assert all(len(row) == width for row in lines[1:]), relative
    anchors = [(x, y, z) for z in range(depth) for y in range(height)
               for x, char in enumerate(lines[1 + z * height + y]) if char == marker]
    assert len(anchors) == 1, (relative, marker, anchors[:10])
    return [width, height, depth], list(anchors[0]), hashlib.sha256(raw).hexdigest()


def machine(machine_id, stage, relative, marker, source_manifest):
    size, controller, digest = pattern_data(relative, marker)
    width, _, depth = size
    x, y, z = controller
    return {
        "id": machine_id, "stage": stage, "size": size, "controller": controller,
        "frontFacing": "north", "upwardsFacing": "up", "flipped": False,
        "groundOffset": [width - 1 - x, y, depth - 1 - z],
        "controllerForward": [0, 0, -1],
        "patternResource": PREFIX + relative, "patternSha256": digest,
        "sourceManifest": source_manifest, "controllerSymbol": marker,
        "repetitions": {"mode": "fixed", "sourceAisles": depth, "minimum": depth, "maximum": depth},
    }


def catalog():
    entries = []
    for machine_id, (name, marker, stage) in OWN.items():
        source = name + ".json"
        if not (STRUCTURES / source).is_file():
            source = "registration:" + machine_id
        entries.append(machine("gtl_enhancedcore:" + machine_id, stage,
                               name + ".pattern.gz", marker, source))
    for manifest_name in MANIFESTS:
        source = "gtl/" + manifest_name
        for name, spec in json.loads((STRUCTURES / source).read_text(encoding="utf-8")).items():
            marker = spec["controller"]
            entry = machine(spec.get("namespace", "gtceu") + ":" + name,
                            "mid" if name in MID else "late", "gtl/" + name + ".pattern.gz", marker, source)
            assert entry["size"] == spec["size"], (name, "manifest size")
            assert entry["controller"] == spec["controllerPosition"], (name, "manifest controller")
            entries.append(entry)
    own_sources = "\n".join(path.read_text(encoding="utf-8")
                             for path in (ROOT / "src/main/java/com/gtl/enhancedcore/common/registration").glob("*.java"))
    registered_own = set(re.findall(r'\.multiblock\("([^"]+)"', own_sources))
    registered_own.update(re.findall(r'return registerTieredMultiblock\("([^"]+)"', own_sources))
    machine_source = (ROOT / "src/main/java/com/gtl/enhancedcore/common/machine/GTLEnhancedcoreMachines.java").read_text(encoding="utf-8")
    registered_own.update(re.findall(r'registerPlusFactory\("([^"]+)"', machine_source))
    registered_own = {name for name in registered_own if not retired_machine("gtl_enhancedcore:" + name)}
    assert registered_own == OWN.keys(), ("Review changed own multiblock registrations", registered_own ^ OWN.keys())
    entries.extend(add_native_entries(entries))
    runtime = runtime_inventory()
    runtime_by_id = {machine["id"]: machine for machine in runtime.get("machines", [])}
    existing = {entry["id"] for entry in entries}
    for machine_id, source in runtime_by_id.items():
        if retired_machine(machine_id) or machine_id in existing:
            continue
        size, ground = source["size"], source["groundOffset"]
        center = [size[0]-1-ground[0], ground[1], size[2]-1-ground[2]]
        geometry = {key: source[key] for key in ("gridSize", "size", "centerOffset", "groundOffset", "axes", "repeats")}
        fingerprint = hashlib.sha256(json.dumps(geometry, sort_keys=True, separators=(",", ":")).encode()).hexdigest()
        entries.append({"id": machine_id, "stage": "pending", "size": size,
            "controller": center, "frontFacing": "north", "upwardsFacing": "up", "flipped": False,
            "groundOffset": ground, "controllerForward": [0, 0, -1],
            "patternResource": "runtime:" + machine_id, "patternSha256": fingerprint,
            "patternHashDefinition": "SHA-256 of canonical runtime geometry metadata, not per-cell predicate data",
            "sourceManifest": str(RUNTIME_FIXTURE.relative_to(ROOT)).replace("\\", "/"),
            "sourceAxes": source["axes"], "sourceGridSize": source["gridSize"], "sourceCenterOffset": source["centerOffset"],
            "repetitions": {"mode": "maximum" if source["maximumAisleDepth"] != source["minimumAisleDepth"] else "fixed",
                            "sourceAisles": source["gridSize"][2], "minimum": source["minimumAisleDepth"],
                            "maximum": source["maximumAisleDepth"],
                            "ranges": [{"aisle": i, "minimum": r[0], "maximum": r[1]}
                                       for i, r in enumerate(source["repeats"]) if r != [1, 1]]}})
    progression = progression_inventory({entry["id"] for entry in entries})
    for entry in entries:
        assignment = progression["machines"][entry["id"]]
        entry["planningTier"] = assignment["planningTier"]
        entry["tierEvidence"] = assignment["tierEvidence"]
        entry["stage"] = planning_stage(entry["planningTier"])
        entry["allocation"] = campus_allocation(entry["size"])
        # For shared machines copies is a recommended concurrent capacity,
        # never a count of separate reserved plots.
        entry["copies"] = campus_copies(entry["id"], entry["planningTier"], entry["allocation"])
        source = runtime_by_id.get(entry["id"], {})
        if source:
            assert entry["size"] == source["size"], (entry["id"], "runtime size mismatch", entry["size"], source["size"])
            assert entry["groundOffset"] == source["groundOffset"], (entry["id"], "runtime controller mismatch", entry["groundOffset"], source["groundOffset"])
            entry["sourceInventorySha256"] = runtime["inventorySha256"]
        materials = source.get("materials", [])
        if entry["id"] == "gtl_enhancedcore:universal_joint_factory":
            # The archived runtime inventory predates the UJ-2 fixed grid; keep its placement evidence.
            bindings = json.loads((ROOT / "tools/hidden_structure_bindings.json").read_bytes())["resources"]
            symbols = bindings[Path(entry["patternResource"]).name]["symbols"]
            materials = sorted({rule["block"] for rule in symbols.values() if rule["mode"] == "fixed"})
        entry["theme"], entry["themeEvidence"] = campus_theme(entry["id"], source.get("recipeTypes", []), materials)
    entries.sort(key=lambda entry: (entry["planningTier"], entry["id"]))
    assert len({entry["id"] for entry in entries}) == len(entries)
    assert not any("light_hunter" in entry["id"] or "nexus_satellite_factory" in entry["id"] for entry in entries)
    if runtime_by_id:
        assert {e["id"] for e in entries} == {key for key in runtime_by_id if not retired_machine(key)}, "Full runtime multiblock coverage"
    reservations, shared_ids, reservation_policy = campus_reservations(entries)
    return {
        "schemaVersion": 3,
        "coordinateSystem": "LEFT/UP/FRONT pattern XYZ; bottom-up Y; unflipped north-facing controller",
        "northProjection": "worldFromPattern=[width-1-x,y,depth-1-z]; groundOffset is controller relative to interior west/north/bottom corner",
        "baseHeight": "structure bottom = surfaceY + 1; controller worldY = surfaceY + 1 + groundOffset[1]",
        "patternHashDefinition": "SHA-256 of uncompressed ASCII pattern including dimensions and line endings",
        "generator": "tools/generate_planned_campus_catalog.py",
        "planningPolicy": {"tierNames": progression["tierNames"],
                           "progressionSource": str(PROGRESSION_FIXTURE.relative_to(ROOT)).replace("\\", "/"),
                           "tierEvidenceBoundary": progression["evidenceBoundary"],
                           "sharedMaximumSize": [5, 7, 5],
                           "sharedCopiesMeaning": "Recommended concurrent capacity within the central free production floor; no individual reserved plot",
                           "earlyDedicatedMinimumCopies": 2, "earlyDedicatedMaximumTier": 3},
        "runtimeCoverage": {"registered": runtime.get("registered", 0), "included": len(entries),
                            "inventorySha256": runtime.get("inventorySha256", "pending"),
                            "sourceCoreSha256": runtime.get("sourceCoreSha256", "pending"),
                            "dependencies": runtime.get("dependencies", {}),
                            "excludedRetired": sorted(key for key in runtime_by_id if retired_machine(key))},
        "machines": entries,
        "reservations": reservations,
        "effectiveSharedIds": shared_ids,
        "reservationPolicy": reservation_policy,
    }


def campus_reservations(entries):
    """Apply layout choices without changing audited machine geometry or voltage."""
    policy = json.loads(RESERVATIONS_FIXTURE.read_text(encoding="utf-8"))
    assert policy["schemaVersion"] == 1
    for filename, expected in policy.get("evidenceSourceSha256", {}).items():
        assert hashlib.sha256((ROOT / filename).read_bytes()).hexdigest() == expected, (filename, "Full-module bounds evidence is stale")
    by_id = {row["id"]: row for row in entries}
    retained = set(policy["retainedMachineIds"])
    assert len(retained) == len(policy["retainedMachineIds"]), "Duplicate retained machine ID"
    assert retained <= by_id.keys(), "Unknown retained machine ID"
    explicit = policy["dedicatedCopies"]
    groups = policy["upgradeGroups"]
    modules = set(policy["moduleIds"])
    hosts = policy["fullModuleHosts"]
    grouped = {member for group in groups for member in group["memberIds"]}
    assert set(explicit) | grouped | modules | set(hosts) <= by_id.keys(), "Unknown reservation policy ID"
    assert not modules & (set(explicit) | grouped | set(hosts)), "A module cannot also reserve a machine plot"
    assert len(grouped) == sum(len(group["memberIds"]) for group in groups), "Overlapping upgrade groups"
    keys = ("id", "stage", "planningTier", "size", "groundOffset", "copies", "theme", "patternResource", "frontFacing")
    reservations = []
    for machine_id, source in by_id.items():
        if machine_id not in retained or machine_id in modules or machine_id in grouped:
            continue
        if source["allocation"] != "dedicated" and machine_id not in explicit:
            continue
        row = {key: source[key] for key in keys}
        row["allocation"] = "dedicated"
        row["placementTier"] = source["planningTier"]
        if machine_id in explicit:
            assert type(explicit[machine_id]) is int and explicit[machine_id] > 0, machine_id
            row.update(copies=explicit[machine_id], stage="early", placementTier=min(source["planningTier"], 3))
            row["reservationReason"] = "explicit-early-production-capacity"
        if machine_id in hosts:
            full = hosts[machine_id]
            assert set(full["moduleIds"]) <= modules, machine_id
            assert full["boundsMinFromController"] == [-value for value in full["groundOffset"]], machine_id
            assert full["boundsMaxFromController"] == [full["size"][axis] - 1 - full["groundOffset"][axis] for axis in range(3)], machine_id
            row.update(size=full["size"], groundOffset=full["groundOffset"])
            row["hostSize"] = source["size"]
            row["hostGroundOffset"] = source["groundOffset"]
            row["fullModuleEvidence"] = full
            row["reservationReason"] = "full-module-envelope"
        reservations.append(row)
    for group in groups:
        machine_id = group["id"]
        assert machine_id in group["memberIds"], machine_id
        member_ids = [member for member in group["memberIds"] if member in retained]
        if not member_ids:
            continue
        assert machine_id in retained, "Retained upgrade family must keep its representative ID"
        members = [by_id[member] for member in member_ids]
        size = [max(member["size"][axis] for member in members) for axis in range(3)]
        # Keep each member's original anchor as evidence; the plot marker follows
        # the maximum member, whose full box is reserved for all upgrades.
        largest = next(member for member in members if member["size"] == size)
        source = by_id[machine_id]
        row = {key: source[key] for key in keys}
        row.update(allocation="dedicated", placementTier=source["planningTier"], copies=1,
                   size=size, groundOffset=largest["groundOffset"],
                   memberIds=member_ids,
                   memberSizes={member["id"]: member["size"] for member in members},
                   memberGroundOffsets={member["id"]: member["groundOffset"] for member in members},
                   boundsMemberId=largest["id"], reservationReason="shared-upgrade-location",
                   displayNameKey=group["displayNameKey"])
        reservations.append(row)
    reservations.sort(key=lambda row: (row["placementTier"], row["id"]))
    shared = sorted(row["id"] for row in entries if row["allocation"] == "shared"
                    and row["id"] in retained and row["id"] not in modules | grouped | set(explicit))
    assert len({row["id"] for row in reservations}) == len(reservations)
    for row in reservations:
        assert all(type(value) is int and value > 0 for value in row["size"]), row["id"]
        assert all(0 <= row["groundOffset"][axis] < row["size"][axis] for axis in range(3)), row["id"]
    evidence = {"source": str(RESERVATIONS_FIXTURE.relative_to(ROOT)).replace("\\", "/"),
                "sourceSha256": hashlib.sha256(RESERVATIONS_FIXTURE.read_bytes()).hexdigest(),
                "machinesMeaning": "Audited original machine definitions; geometry, voltage, allocation and copies remain unchanged",
                "reservationsMeaning": "Independent layout plots; modules excluded and upgrade families share their maximum member envelope",
                "planningTierMeaning": "Original controller construction voltage evidence",
                "placementTierMeaning": "Layout ordering tier; explicitly requested early machines are capped at HV without lowering planningTier",
                "excludedModuleIds": sorted(modules),
                "retainedMachineIds": policy["retainedMachineIds"],
                "selectionEvidence": policy["selectionEvidence"],
                "excludedBySelectionIds": sorted(by_id.keys() - retained),
                "retainedNonModuleDefinitions": len(retained - modules),
                "dedicatedDefinitions": len(reservations),
                "dedicatedPlots": sum(row["copies"] for row in reservations),
                "sharedDefinitions": len(shared)}
    return reservations, shared, evidence


def retired_machine(machine_id):
    return machine_id in {"gtl_enhancedcore:hyperstructural_chemical_distorter", "gtceu:transfinite_computation_array", "gtceu:me_crafting_cpu_interface", "gtladditions:light_hunter_space_station"} or bool(
        re.fullmatch(r"gtladditions:nexus_satellite_factory_mk[1-4]", machine_id))


def runtime_inventory():
    if not RUNTIME_FIXTURE.is_file():
        return {}
    fixture = json.loads(RUNTIME_FIXTURE.read_text(encoding="utf-8"))
    for filename, expected in fixture["dependencies"].items():
        actual = hashlib.sha256((ROOT / "libs" / filename).read_bytes()).hexdigest()
        assert actual == expected, (filename, "Runtime structure inventory is stale for current dependency")
    assert fixture["registered"] == len(fixture["machines"])
    assert len({entry["id"] for entry in fixture["machines"]}) == len(fixture["machines"])
    assert all(not entry.get("materialErrors") for entry in fixture["machines"])
    return fixture


def progression_inventory(expected_ids):
    """Explicit source-backed assignments; never infer voltage from ID or size."""
    data = json.loads(PROGRESSION_FIXTURE.read_text(encoding="utf-8"))
    assert data["schemaVersion"] == 1
    assert set(data["machines"]) == expected_ids, "Review progression evidence for every live definition"
    for filename, expected in data["dependencies"].items():
        assert hashlib.sha256((ROOT / "libs" / filename).read_bytes()).hexdigest() == expected, (filename, "Progression evidence is stale")
    for machine_id, row in data["machines"].items():
        assert type(row["planningTier"]) is int and 0 <= row["planningTier"] <= 14, machine_id
        evidence = row["tierEvidence"]
        assert evidence["status"] in data["evidenceBoundary"] and evidence["source"] and evidence["excerpt"], machine_id
        if evidence["kind"] == "project-construction-tier":
            assert hashlib.sha256((ROOT / evidence["source"]).read_bytes()).hexdigest() == evidence["sourceSha256"], (machine_id, "Project construction evidence is stale")
    return data


def planning_stage(tier):
    return "early" if tier <= 3 else "mid" if tier <= 8 else "late"


def campus_allocation(size):
    width, height, depth = size
    return "shared" if max(width, depth) <= 5 and height <= 7 else "dedicated"


def campus_copies(machine_id, planning_tier=14, allocation="dedicated"):
    """Extra production bays for real parallel chains, not arbitrary duplication."""
    name = machine_id.split(":", 1)[1]
    if name in {"large_chemical_plant", "chemical_distort", "chemical_distorter", "dimensionally_transcendent_chemical_plant"}:
        return 4
    if name in {"chemical_reactor", "large_chemical_reactor", "electric_blast_furnace", "vacuum_freezer"}:
        return 4
    if name in {"distillation_tower", "large_distillery", "distillery", "large_chemical_bath"}:
        return 3
    if name in {"pyrolyse_oven", "cracker", "large_cracker", "large_cracking_unit", "large_centrifuge", "large_electrolyzer",
                "assembly_line", "large_circuit_assembler", "large_extractor", "large_bender",
                "large_macerator", "large_maceration_tower", "large_sifter", "large_sifting_funnel", "large_mixer", "large_autoclave"}:
        return 2
    return 2 if allocation == "dedicated" and planning_tier <= 3 else 1


def campus_theme(machine_id, recipe_types=(), materials=()):
    """Choose a functional court from real registry/recipe names; retain source palette."""
    name = machine_id.split(":", 1)[1]
    purpose_overrides = {
        "plasma_machine_tool": "assembly", "superconducting_fusion_assembler": "assembly",
        "quantum_mass_spectrum_array": "metallurgy", "hadron_catalytic_refinery": "chemistry",
        "vacuum_freezer": "metallurgy", "large_vacuum_freezer": "metallurgy",
        "stellar_confinement_fusion_reactor": "energy", "neutron_control_factory": "metallurgy",
        "high_flux_breeder_reactor": "energy", "dragon_field_proliferation_core": "energy",
        "advanced_neutron_activator": "chemistry", "dimension_focus_infinity_crafting_array": "assembly",
        "electric_blast_furnace": "metallurgy", "suprachronal_assembly_line": "assembly",
        "dimensional_focus_engraving_array": "assembly", "component_assembly_line": "assembly",
        "heart_of_the_universe": "cosmic", "stellar_vortex_space_station": "cosmic",
    }
    if name in purpose_overrides:
        return purpose_overrides[name], {"rule": "registered machine production purpose", "recipeTypes": list(recipe_types), "materials": list(materials)}
    rules = [
        ("computation", ("computer", "computation", "research", "data_bank", "network_switch")),
        ("logistics", ("storage", "warehouse", "transmission", "teleport", "world_accelerator", "weather_anchor", "space_elevator")),
        ("biology", ("bio", "incubator", "incubation", "ferment", "brew", "greenhouse", "garden", "culture", "cultivat")),
        ("chemistry", ("chemical", "chemistry", "distort", "distill", "crack", "leach", "electroly", "centrifug", "refining", "refinery", "separator", "separating", "mixing", "mixer", "bath", "extractor", "canner", "vacuum_drying", "cooling_tower", "platinum", "lanthanide")),
        ("energy", ("reactor", "turbine", "generator", "boiler", "fusion", "power", "transformer", "steam_engine", "combustion", "plasma", "energy", "confinement", "lightning")),
        ("metallurgy", ("furnace", "smelt", "blast", "forge", "forging", "cast", "alloy", "ore", "mining", "miner", "earthbore", "pyroly", "coke", "ingot", "wiremill", "extrud", "bender", "presser", "macerat", "sifter", "kiln")),
        ("cosmic", ("cosmic", "universe", "harmony", "vortex", "quantum", "atomic", "antientropy", "dimension", "star", "stellar", "causality", "singularity", "particle", "collider", "nexus", "nebula", "astrograph", "chronal", "spacetime", "supra", "annihilat", "nano_core", "taixu", "primordial", "crystalline_infinity")),
        ("assembly", ("assembl", "circuit", "pcb", "factory", "processing", "compressor", "packer", "autoclave", "engraving", "etch", "cutting", "cutter", "forming", "laser", "printer", "lathe", "freezer")),
    ]
    # Registry ID has priority over secondary recipes in universal machines.
    for theme, keywords in rules:
        matches = [word for word in keywords if word in name]
        if matches:
            return theme, {"registryKeywords": matches, "recipeTypes": list(recipe_types), "materials": list(materials)}
    joined = " ".join(recipe_types)
    for theme, keywords in rules:
        matches = [word for word in keywords if word in joined]
        if matches:
            return theme, {"recipeKeywords": matches, "recipeTypes": list(recipe_types), "materials": list(materials)}
    return "assembly", {"rule": "general production court", "recipeTypes": list(recipe_types), "materials": list(materials)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--inventory", type=Path, help="Import a successful title-screen campus-machine-inventory.json")
    args = parser.parse_args()
    if args.inventory:
        assert not args.check, "Import and check are separate operations"
        raw = args.inventory.read_bytes()
        source = json.loads(raw)
        assert not source.get("failures"), source.get("failures")
        assert source["registered"] == len(source["machines"])
        filenames = ("gtceu-1.20.1-1.4.4.jar", "gtlcore-1.2.3.2-fix4.jar", "gtladditions-3.3.1Custom.jar")
        receipt = json.loads(args.inventory.with_name("run.json").read_text(encoding="utf-8"))
        assert receipt["complete"] and receipt["exitCode"] == 0, "Runtime export did not finish successfully"
        fixture = {"schemaVersion": 1, "inventorySha256": hashlib.sha256(raw).hexdigest(),
                   "sourceCoreSha256": receipt["coreSha256"],
                   "dependencies": {name: hashlib.sha256((ROOT / "libs" / name).read_bytes()).hexdigest() for name in filenames},
                   "registered": source["registered"], "machines": sorted(source["machines"], key=lambda row: row["id"])}
        RUNTIME_FIXTURE.write_text(json.dumps(fixture, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    result = catalog()
    rendered = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
    if args.check:
        assert OUTPUT.read_text(encoding="utf-8") == rendered, "Campus catalog is stale; regenerate it"
    else:
        OUTPUT.parent.mkdir(parents=True, exist_ok=True)
        OUTPUT.write_text(rendered, encoding="utf-8", newline="\n")
    entries = result["machines"]
    print(json.dumps({"check": args.check, "machines": len(entries),
                      "reservedDefinitions": len(result["reservations"]),
                      "reservedPlots": sum(row["copies"] for row in result["reservations"]),
                      "effectiveSharedDefinitions": len(result["effectiveSharedIds"]),
                      "reservedStagePlots": {stage: sum(row["copies"] for row in result["reservations"] if row["stage"] == stage)
                                             for stage in ("early", "mid", "late")},
                      "stages": {stage: sum(e["stage"] == stage for e in entries) for stage in ("early", "mid", "late")},
                      "planningTiers": {tier: sum(e["planningTier"] == tier for e in entries) for tier in range(15)},
                      "allocation": {mode: sum(e["allocation"] == mode for e in entries) for mode in ("shared", "dedicated")},
                      "maxSize": [max(e["size"][axis] for e in entries) for axis in range(3)]}))


if __name__ == "__main__":
    main()
