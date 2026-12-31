"""Compile port eligibility from an unexpanded PanelGeometryProbe export of the release.

The bitsets only mark existing single-casing predicates. Geometry, part abilities and
all counters come from the real factory. Coordinate order is [aisle][row][column].
Requires numpy and scipy. Use the export from before the port change, never from an
already expanded jar. Inspect --report alongside the corresponding release.
"""
import argparse
import gzip
import json
import struct
import zipfile
from collections import Counter
from pathlib import Path

import numpy as np
from scipy import ndimage

from panel_clearance import protect

# These have separate stage-dependent socket validators, a per-site combined
# predicate, or a fixed work area. Duplicating candidates would bypass checks.
SPECIAL = {
    "nano_forge_series": "升级切换时重建主仓与末阶仓清单",
    "dimensionally_transcendent_plasma_forge": "90 个物料位全机共用，主控旁 6 格兼容供能、激光或并行，另有 4 个专用位",
    "star_core_stripper": "只有现有面板前方允许穿线，其余区域严查空气",
    "nano_core": "已由分级整机替代",
    "overlimit_crafting_storage": "单格设备",
}
# Colour breaks on the control fascia are reviewed by machine. Only on this
# plane are additional materials allowed. Use the real block as the empty slot.
NEAR = {
    "advanced_assembly_line": (4, 1, ["gtceu:robust_machine_casing"]),
    "advanced_integrated_ore_processor": (2, 2, ["gtceu:inert_machine_casing"]),
    "advanced_rare_earth_centrifugal": (0, 1, ["gtceu:inert_machine_casing"]),
    "advanced_sps_crafting": (1, 1, ["gtlcore:sps_casing", "gtceu:robust_machine_casing"]),
    "decay_hastener": (1, 1, ["gtceu:clean_machine_casing"]),
    "door_of_create": (2, 0, ["gtlcore:dimension_injection_casing"]),
    "engraving_laser_plant": (2, 1, ["gtceu:clean_machine_casing"]),
    "field_extruder_factory": (1, 1, ["gtceu:stress_proof_casing"]),
    "macro_atomic_resonant_fragment_stripper": (2, 1, ["gtlcore:sps_casing"]),
    "large_greenhouse": (4, 0, ["gtceu:clean_machine_casing"]),
    "mage_assembler": (1, 1, ["gtceu:inert_machine_casing"]),
    "mega_distillery": (3, 1, ["gtceu:secure_maceration_casing"]),
    "mega_extractor": (1, 1, ["gtceu:stress_proof_casing", "gtceu:clean_machine_casing"]),
    "mega_presser": (3, 2, ["gtceu:inert_machine_casing"]),
    "mega_wiremill": (3, 2, ["gtceu:inert_machine_casing"]),
    "pcb_factory": (1, 1, ["gtceu:clean_machine_casing"]),
    "star_ultimate_material_forge_factory": (1, 3, ["gtceu:inert_machine_casing"]),
    "stellar_forge": (3, 3, ["gtlcore:hyper_mechanical_casing"]),
    "compressed_fusion_reactor_series": (2, 1, ["gtceu:solid_machine_casing"]),
    "high_flux_breeder_reactor": (2, 1, ["gtlcore:iridium_casing"]),
    "hydrothermal_leaching_complex": (1, 1, ["gtlcore:hyper_mechanical_casing"]),
    "mineral_liberation_flotation_complex": (2, 1, ["gtceu:inert_machine_casing"]),
    "stellar_vortex_space_station": (1, 1, ["gtlcore:graviton_field_constraint_casing"]),
    "antientropy_condensation_center": (1, 1, ["gtceu:inert_machine_casing"]),
    "arcane_cache_vault": (2, 1, ["gtlcore:pikyonium_machine_casing"]),
    "arcanic_astrograph": (3, 1, ["gtlcore:dimension_injection_casing"]),
    "forge_of_the_antichrist": (1, 1, ["gtlcore:dragon_strength_tritanium_casing"]),
    "space_scaling_instrument": (1, 1, ["gtceu:stable_machine_casing"]),
}
for module in ("helioflare_power_forge", "heliofluix_melting_core", "heliofusion_exoticizer",
               "heliophase_leyline_crystallizer", "heliothermal_plasma_fabricator"):
    NEAR[module] = (2, 0, ["gtlcore:hyper_mechanical_casing"])


def blocks(trace):
    return list(dict.fromkeys(b for r in trace["rules"] for b in r["blocks"] if b != "minecraft:air"))


def donor_indices(key, rules, counts):
    # Keep dedicated, ordered, exhaust, computation and tier-specific power
    # sockets in their assigned positions. Never derive an ability by name.
    choices = [i for i, t in enumerate(rules) if t["chamber"] and blocks(t)]
    if not choices:
        return []
    if key in ("assembly_line", "advanced_assembly_line"):
        return [i for i in choices if blocks(rules[i]) == ["gtceu:solid_machine_casing"]]
    if key in ("compressed_fusion_reactor_series", "fusion_reactor_series"):
        # Only the permanent group can use extra fluid sockets. Energy is
        # resolved via a separate list read by the voltage preflight.
        return [i for i in choices if any("output_hatch" in b and "energy" not in b
                for r in rules[i]["rules"] for b in r["machines"])]
    if key == "neutron_activator":
        # Upper inputs remain on the upper segment. The lower ring carries
        # the standard output, maintenance and sensor alternatives.
        return [i for i in choices if any("neutron_sensor" in b
                for r in rules[i]["rules"] for b in r["machines"])]
    return [max(choices, key=lambda i: counts[i])]


def exposed(grid, rules, protected, axes):
    # A cable must be able to reach outside through face-adjacent ANY cells.
    # Forced air belongs to the machine and cannot be treated as a conduit.
    free = np.array([t["any"] for t in rules], dtype=bool)[grid]
    empty = free & ~protected
    clear = np.zeros_like(free)
    # The cable must be able to leave on a straight axis through a free
    # exterior face. Do not assume space to excavate under a foundation.
    # Some towers have vertical aisles, not vertical rows.
    up = np.asarray(axes)[::-1, 1]
    for axis in range(3):
        for step in (1, -1):
            if up[axis] == step:
                continue
            slices = [slice(None)] * 3
            slices[axis] = slice(None, None, step)
            source = np.moveaxis(empty[tuple(slices)], axis, 0)
            out = np.moveaxis(clear[tuple(slices)], axis, 0)
            out[0] = True
            out[1:] |= np.logical_and.accumulate(source[:-1], axis=0)
    return clear & ~free & ~protected


def filter_shared(key, valid):
    if key == "large_gas_collector":
        # LGC-1 spacing 17 x 13, including diagonal overlaps.
        valid[:, [0, -1], :] = False
        valid[:, :, :6] = False
        valid[:, :, -6:] = False
    if key == "large_fragment_world_collection_machine":
        # WFC-2 shares two horizontal/vertical strips and three rear slices.
        valid[:3, :, :] = False
        valid[:, :2, :] = False
        valid[:, -2:, :] = False
        valid[:, :, :2] = False
        valid[:, :, -2:] = False


def compile_machine(d, folder, release, models):
    key = d["id"].split(":")[1]
    w, h, depth = d["size"]
    raw = gzip.decompress((folder / (d["id"].replace(":", "_") + ".bin.gz")).read_bytes())
    grid = np.frombuffer(raw, np.uint8).reshape(depth, h, w)
    x, y, z = d["anchor"][:3]
    rules = d["dictionary"]
    assert rules[grid[z, y, x]]["controller"]
    counts = np.bincount(grid.ravel(), minlength=len(rules))
    donors = donor_indices(key, rules, counts)
    summary = {"title": d["title"], "before": sum(int(counts[i]) for i, t in enumerate(rules) if t["chamber"]),
               "added": 0}
    if key in SPECIAL or not donors:
        summary["reason"] = SPECIAL.get(key, "没有可迁移的普通仓位")
        return None, None, summary
    materials = {blocks(rules[i])[0] for i in donors}
    if key == "universal_joint_factory":
        materials.update(blocks(rules[donors[0]]))
    # Synthetic and tier rules may show a single sample. Limit the target
    # set to plain, homogeneous single-block predicates, reviewed below.
    ordinary = {}
    for i, t in enumerate(rules):
        b = blocks(t)
        if not (t["air"] or t["any"] or t["controller"] or t["chamber"]) and len(b) == 1 and len(t["rules"]) == 1:
            rule = t["rules"][0]
            if not rule["machines"] and rule["counts"][1:] == [-1, -1, -1]:
                ordinary[i] = b[0]
    allowed = [i for i, b in ordinary.items() if b in materials]
    valid = np.isin(grid, allowed) if allowed else np.zeros_like(grid, dtype=bool)
    if key in ("fusion_reactor_series", "compressed_fusion_reactor_series"):
        # Do not admit hatches into the extension rings/coils or frames.
        path = "data/gtl_enhancedcore/structures/" + key + ".pattern.gz"
        content = gzip.decompress(release.read(path)).split(b"\n", 1)[1].replace(b"\n", b"")
        symbols = np.frombuffer(content, "S1").reshape(grid.shape)
        valid &= symbols == b"C"
    if key == "infinity_singularity_compressor":
        # Impulse-2 hides and replaces a subset of mysterious cubes.
        mask = gzip.decompress(release.read("data/gtl_enhancedcore/collision/infinity_singularity_compressor.mask.gz"))
        assert mask[:4] == b"IQM1"
        for a, b, c, symbol in struct.iter_unpack(">hhhB", mask[8:]):
            valid[141 - c, 30 + b, 141 - a] = False
    if key in NEAR:
        rx, ry, near = NEAR[key]
        # The control plane may be perpendicular to column, row or aisle.
        axes = np.asarray(d["axes"])
        for j in range(-ry, ry + 1):
            for i in range(-rx, rx + 1):
                a, b, c = [x, y, z] + (axes @ [-i, j, 0])
                if 0 <= a < w and 0 <= b < h and 0 <= c < depth and ordinary.get(grid[c, b, a]) in near:
                    valid[c, b, a] = True
    filter_shared(key, valid)
    if not valid.any():
        summary["reason"] = "没有同类独立壳位，或原面板已开放"
        return None, None, summary
    protected, review = protect(models, d, grid, release)
    summary["model"] = review
    if review.get("bankOnly") or key in ("assembly_line", "neutron_activator"):
        # No aligned swept data. Only extend the existing banks on the same
        # service plane, including the reviewed panel around the controller.
        bank = np.isin(grid, donors)
        bank[z, y, x] = True
        up = int(np.abs(np.array(d["axes"])[:, 1]).argmax())
        right = int(np.abs(np.array(d["axes"])[:, 0]).argmax())
        for axis, radius in ((2-right, 5), (2-up, 3)):
            bank = ndimage.maximum_filter1d(bank, 2*radius+1, axis=axis, mode="constant")
        valid &= bank
    reps = np.asarray(d["repeats"])
    loop = np.nonzero((reps != 1).any(axis=1))[0]
    if len(loop):
        assert len(loop) == 1 and reps[loop[0], 0] > 0
        # Intersection over the entry, middle and exit copies of the repeat.
        idx = int(loop[0])
        repeat = np.ones(depth, dtype=int)
        repeat[idx] = max(3, reps[idx, 0])
        projected = exposed(np.repeat(grid, repeat, axis=0), rules, np.repeat(protected, repeat, axis=0), d["axes"])
        end = idx + repeat[idx]
        valid[:idx] &= projected[:idx]
        valid[idx] &= projected[idx:end].all(axis=0)
        valid[idx + 1:] &= projected[end:]
    else:
        valid &= exposed(grid, rules, protected, d["axes"])
    if key == "door_of_create":
        # DC-1 is a walk-on service deck. A straight vertical line encounters
        # the arch. Route across the top and out over the front rim instead.
        for a in [x-2, x-1, x+1, x+2]:
            if (ordinary.get(grid[z, y, a]) == "gtlcore:dimension_injection_casing"
                    and not protected[z:z+5, y:y+2, a].any()
                    and all(rules[i]["any"] for i in grid[z:z+5, y+1, a])):
                valid[z, y, a] = True
    ids = np.unique(grid[valid])
    if not len(ids):
        summary["reason"] = "无额外外接面"
        return None, None, summary
    samples = []
    for i in donors:
        assert all(not (r["blocks"] and r["machines"]) and r["counts"][2:] == [-1, -1] for r in rules[i]["rules"])
        sample = int(np.argmax(grid.ravel() == i))
        samples.append([sample % w, sample // w % h, sample // w // h])
    summary["added"] = int(valid.sum())
    summary["materials"] = dict(Counter(ordinary[idx] for idx in grid[valid]))
    plan = {"size": d["size"], "anchor": d["anchor"][:3], "samples": samples,
            "casings": sorted({ordinary[i] for i in ids}), "sites": summary["added"]}
    return plan, gzip.compress(np.packbits(valid, bitorder="little").tobytes(), mtime=0), summary


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("probe", type=Path)
    p.add_argument("release", type=Path)
    p.add_argument("out", type=Path)
    p.add_argument("--report", required=True, type=Path)
    p.add_argument("--models", type=Path, default=Path(__file__).resolve().parents[3] / "机器结构")
    args = p.parse_args()
    if not args.models.is_dir():
        p.error("Missing design workspace. Specify --models.")
    args.out.mkdir(exist_ok=True, parents=True)
    plans = {}
    report = {}
    with zipfile.ZipFile(args.release) as release:
        for f in sorted(args.probe.glob("*_*.json")):
            d = json.loads(f.read_bytes())
            machine = d["id"]
            plan, bits, report[machine] = compile_machine(d, args.probe, release, args.models)
            if plan:
                plans[machine] = plan
                (args.out / (machine.replace(":", "_") + ".mask.gz")).write_bytes(bits)
    (args.out / "layouts.json").write_text(json.dumps(plans, indent=2) + "\n", encoding="utf-8", newline="\n")
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print("Registered", len(report), "expanded", len(plans), "additional template cells",
          sum(p["sites"] for p in plans.values()))


if __name__ == "__main__":
    main()
