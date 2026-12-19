"""Import the ten reviewed September 26 schematics without changing machine rules."""
import argparse
from collections import Counter
import gzip
import hashlib
import json
from pathlib import Path
import shutil

from import_megastructures import ROOT, OUT, base_block, pattern_position
from align_structure_casings import align

FIXTURES = ROOT / "src/test/resources/gtl-structure-upgrades"
CASINGS = {
    "mega_fluid_heater": "gtlcore:iridium_casing",
    "advanced_sps_crafting": "gtceu:fusion_casing_mk2",
    "dimensionally_transcendent_mixer": "gtlcore:dimensionally_transcendent_casing",
    "star_ultimate_material_forge_factory": "gtlcore:molecular_casing",
    "qft": "gtlcore:manipulator",
    "nano_core": "gtlcore:naquadah_alloy_casing",
    "gravitation_shockburst": "gtlcore:create_casing",
    "advanced_neutron_activator": "gtlcore:sps_casing",
    "dimensionally_transcendent_chemical_plant": "gtceu:inert_machine_casing",
    "antientropy_condensation_center": "gtlcore:antifreeze_heatproof_machine_casing",
}
SEPTEMBER27_CASINGS = {
    "advanced_integrated_ore_processor": "gtceu:robust_machine_casing",
    "atomic_energy_excitation_plant": "gtlcore:dimensionally_transcendent_casing",
    "component_assembly_line": "gtlcore:iridium_casing",
    "mage_assembler": "gtlcore:iridium_casing",
    "super_blast_smelter": "gtceu:high_temperature_smelting_casing",
    "superconducting_electromagnetism": "gtlcore:lafium_mechanical_casing",
}
REVIEWED_NORMALS = {
    "component_assembly_line": (1, 0, 0),
    "mage_assembler": (0, 0, -1),
    "super_blast_smelter": (-1, 0, 0),
    "superconducting_electromagnetism": (0, 0, -1),
}
# 用户 2026-10-06 指定：super_blast_smelter 主方块上方唯一的 gtceu:white_lamp 改为本机外壳
# （gtceu:high_temperature_smelting_casing）。登记在此避免将来重跑导入时静默还原成灯。
# 本轮只改仓库内已生成的数据；_audit/upgrade-20260927/snapshots 已清理，该覆盖无法用原快照重跑复现。
LAMP_OVERRIDES = {
    "super_blast_smelter": {"gtceu:white_lamp": "casing"},
}
# Reviewed source schematic coordinates. The five UEV casings and single white lamp
# on the controller's left panel must use the same lafium casing as its surround.
CASING_POSITION_OVERRIDES = {
    "superconducting_electromagnetism": {
        **{(50, y, 6): "gtceu:uev_machine_casing" for y in range(31, 36)},
        (50, 37, 6): "gtceu:white_lamp",
    },
}


def properties(state):
    if "[" not in state:
        return {}
    values = dict(part.split("=", 1) for part in state.split("[", 1)[1].removesuffix("]").split(","))
    allowed = {"bloom", "inverted", "lit", "powered"} if base_block(state).endswith("_lamp") else {"active"}
    if not values.keys() <= allowed or any(v not in {"true", "false"} for v in values.values()):
        raise ValueError(f"Unreviewed directional/stateful block: {state}")
    return values


def inspect(source, name=None):
    size = [source["width"], source["height"], source["length"]]
    w, h, d = size
    if min(size) <= 0 or max(size) > 512 or w * h * d > 16_000_000:
        raise ValueError(f"Unsupported dimensions: {size}")
    data = source["blockData"]
    if len(data) != w * h * d:
        raise ValueError("Invalid block data length")
    palette = {v: k for k, v in source["palette"].items()}
    for state in palette.values():
        properties(state)
    markers = {"minecraft:diamond_block": [], "minecraft:diamond_ore": []}
    marker_values = {v: k for v, k in palette.items() if k in markers}
    for i, value in enumerate(data):
        if value in marker_values:
            markers[marker_values[value]].append((i % w, i // (w * d), i // w % d))
    cores, ports = markers["minecraft:diamond_block"], markers["minecraft:diamond_ore"]
    if len(cores) != 1 or len(ports) != 24:
        raise ValueError(f"Expected one controller and 24 hatch markers, got {len(cores)}/{len(ports)}")
    core = cores[0]
    panel = set(cores + ports)

    def block_at(p):
        x, y, z = p
        if not (0 <= x < w and 0 <= y < h and 0 <= z < d):
            return "minecraft:air"
        return base_block(palette[data[y * w * d + z * w + x]])

    normals = []
    for normal in ((0, 0, -1), (0, 0, 1), (-1, 0, 0), (1, 0, 0)):
        axis = 0 if normal[0] else 2
        if len({p[axis] for p in panel}) != 1:
            continue
        if all(block_at(tuple(a + b for a, b in zip(p, normal))) == "minecraft:air" for p in panel):
            normals.append(normal)
    if len(normals) > 1:
        outward = [n for n in normals if any(core[a] + n[a] < 0 or core[a] + n[a] >= size[a] for a in (0, 2))]
        if len(outward) == 1:
            normals = outward
    if name in REVIEWED_NORMALS:
        if REVIEWED_NORMALS[name] not in normals:
            raise ValueError(f"{name}: reviewed front is no longer unobstructed")
        normals = [REVIEWED_NORMALS[name]]
    if len(normals) != 1:
        raise ValueError(f"Controller orientation needs review: core={core}, candidates={normals}")
    normal = normals[0]
    rim = Counter()
    for p in panel:
        for axis in range(3):
            if normal[axis]:
                continue
            for delta in (-1, 1):
                neighbor = list(p)
                neighbor[axis] += delta
                block = block_at(neighbor)
                if tuple(neighbor) not in panel and block != "minecraft:air":
                    rim[block] += 1
    if not rim:
        raise ValueError("No surrounding panel material")
    casing_rim = Counter({block: count for block, count in rim.items()
                          if "casing" in block or block in CASINGS.values()})
    if not casing_rim:
        for p in panel:
            for axis in range(3):
                if normal[axis]:
                    continue
                for delta in (-2, 2):
                    neighbor = list(p)
                    neighbor[axis] += delta
                    block = block_at(neighbor)
                    if tuple(neighbor) not in panel and ("casing" in block or block in CASINGS.values()):
                        casing_rim[block] += 1
    if not casing_rim:
        raise ValueError("No nearby structural casing for the empty hatch panel")
    fallback = sorted(casing_rim, key=lambda block: (-casing_rim[block], block))[0]
    return size, core, ports, normal, fallback, palette


def convert(name, source, original):
    size, core, ports, normal, fallback, palette = inspect(source, name)
    casing = (CASINGS | SEPTEMBER27_CASINGS)[name]
    candidates = [p for p in original["predicates"] if not p["controller"] and not p["any"]]
    hatches = [p for p in candidates if len(p["simple"]) > 1
               and any(s["blocks"] == [casing] for s in p["simple"])]
    if name == "component_assembly_line":
        hatches.sort(key=lambda p: -len(p["simple"]))
    elif len(hatches) != 1:
        raise ValueError(f"{name}: ambiguous original hatch rule ({len(hatches)})")
    hatch = hatches[0]
    bindings = {
        " ": {"mode": "any"},
        "@": {"mode": "original", "sample": original["controller"]},
        "#": {"mode": "hatch", "sample": hatch["sample"], "block": casing, "fallback": fallback},
    }
    if name == "component_assembly_line":
        extras = [{"sample": p["sample"], "block": casing} for p in hatches[1:]]
        extras += [{"sample": p["sample"], "block": "gtceu:tungsten_steel_frame"} for p in candidates
                   if len(p["simple"]) > 1 and any(s["blocks"] == ["gtceu:tungsten_steel_frame"] for s in p["simple"])]
        bindings["#"]["additionalSources"] = extras
    relocated = [p for p in candidates if len(p["simple"]) == 1 and p["simple"][0]["blocks"]
                 and all(b.endswith("_muffler_hatch") for b in p["simple"][0]["blocks"])]
    if relocated:
        bindings["#"]["requiredParts"] = [{"sample": p["sample"], "count": p["count"]} for p in relocated]
    symbols = {}
    used_samples = set()
    for state in sorted(set(palette.values()) - {"minecraft:air", "minecraft:diamond_block", "minecraft:diamond_ore"}):
        block = base_block(state)
        symbol = chr(ord("A") + len(symbols))
        if symbol in {"@", "#", " "}:
            raise ValueError("Too many palette symbols")
        symbols[state] = symbol
        options = [p for p in candidates if len(p["simple"]) == 1 and block in p["simple"][0]["blocks"]]
        if block == casing:
            binding = {"mode": "casing", "sample": hatch["sample"], "block": block}
        elif options:
            if len(options) != 1:
                raise ValueError(f"{name}: ambiguous original predicate for {block}")
            binding = {"mode": "original", "sample": options[0]["sample"], "block": block}
            used_samples.add(tuple(options[0]["sample"]))
        else:
            binding = {"mode": "literal", "block": block, "properties": properties(state)}
        bindings[symbol] = binding
    # A native multi-choice predicate may carry machine state (e.g. CoilType).
    for p in candidates:
        if len(p["simple"]) == 1 and len(p["simple"][0]["blocks"]) > 1:
            if tuple(p["sample"]) not in used_samples and p not in relocated:
                raise ValueError(f"{name}: functional predicate missing from new structure: {p['sample']}")
    counts_by_block = Counter()
    for value, count in Counter(source["blockData"]).items():
        counts_by_block[base_block(palette[value])] += count
    minimum = next(s["min"] for s in hatch["simple"] if s["blocks"] == [casing])
    if counts_by_block[casing] < max(0, minimum):
        raise ValueError(f"{name}: not enough original casing for preserved minimum")
    w, h, d = size
    pw, ph, pd = [d, h, w] if normal[0] else size
    grid = [bytearray(b" " * pw) for _ in range(ph * pd)]
    lookup = {value: ord({"minecraft:air": " ", "minecraft:diamond_block": "@",
                         "minecraft:diamond_ore": "#"}.get(state, symbols.get(state)))
              for value, state in palette.items()}
    overrides = LAMP_OVERRIDES.get(name, {})
    position_overrides = CASING_POSITION_OVERRIDES.get(name, {})
    casing_symbol = next((symbols[state] for state in symbols if base_block(state) == casing), None)
    overridden = position_overridden = 0
    for i, value in enumerate(source["blockData"]):
        if palette[value] == "minecraft:air":
            continue
        source_position = (i % w, i // (w * d), i // w % d)
        x, y, z = pattern_position(source_position, size, normal)
        symbol = lookup[value]
        block = base_block(palette[value])
        if source_position in position_overrides:
            if block != position_overrides[source_position]:
                raise ValueError(f"{name}: unexpected block at {source_position}: {block}")
            if casing_symbol is None:
                raise ValueError(f"{name}: casing symbol missing for position override")
            symbol = ord(casing_symbol)
            position_overridden += 1
        elif overrides.get(block) == "casing":
            if casing_symbol is None:
                raise ValueError(f"{name}: casing symbol missing for lamp override")
            symbol = ord(casing_symbol)
            overridden += 1
        grid[z * ph + y][x] = symbol
    if overrides and overridden == 0:
        raise ValueError(f"{name}: reviewed lamp override did not match any block")
    if position_overridden != len(position_overrides):
        raise ValueError(f"{name}: reviewed position override matched {position_overridden}/{len(position_overrides)} blocks")
    payload = f"{pw} {ph} {pd}\n".encode("ascii") + b"".join(bytes(row) + b"\n" for row in grid)
    counts = Counter(chr(symbol) for row in grid for symbol in row)
    bindings = {symbol: binding for symbol, binding in bindings.items() if counts[symbol]}
    spec = {
        "namespace": original["id"].split(":")[0], "originalSize": original["size"],
        "sourceSize": size, "size": [pw, ph, pd], "sourceController": list(core),
        "sourceNormal": list(normal), "controllerPosition": list(pattern_position(core, size, normal)),
        "bindings": bindings, "counts": dict(sorted(counts.items())), "hatches": ["#"], "controller": "@",
        "diamondOreMarkers": len(ports), "hatchFallback": fallback,
        "sourceSha256": source["sourceSha256"], "sha256": hashlib.sha256(payload).hexdigest(),
    }
    return payload, align(name, spec)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--snapshots", type=Path, required=True)
    parser.add_argument("--source", type=Path)
    parser.add_argument("--original", type=Path)
    parser.add_argument("--write", action="store_true")
    parser.add_argument("--group", choices=("september26", "september27"), default="september26")
    args = parser.parse_args()
    names = CASINGS if args.group == "september26" else SEPTEMBER27_CASINGS
    fixtures = FIXTURES if args.group == "september26" else FIXTURES.with_name("gtl-structure-upgrades-20260927")
    manifest_name = "upgrades.json" if args.group == "september26" else "upgrades_20260927.json"
    originals = json.loads(args.original.read_text(encoding="utf-8")) if args.original else None
    manifest, payloads, raw_sources = {}, {}, {}
    for name in names:
        source = json.loads((args.snapshots / f"{name}.json").read_text(encoding="utf-8"))
        size, core, ports, normal, fallback, _ = inspect(source, name)
        print(name, size, "core", core, "normal", normal, "ports", len(ports), "fallback", fallback, flush=True)
        if originals is None:
            continue
        raw = (args.source / f"{name}.schem").read_bytes()
        if hashlib.sha256(raw).hexdigest() != source["sourceSha256"]:
            raise ValueError(f"{name}: source changed since snapshot")
        raw_sources[name] = raw
        payloads[name], manifest[name] = convert(name, source, originals[name])
    if args.write:
        if not originals or set(manifest) != set(names):
            raise ValueError("Incomplete reviewed import")
        fixtures.mkdir(parents=True, exist_ok=True)
        for name, payload in payloads.items():
            (OUT / f"{name}.pattern.gz").write_bytes(gzip.compress(payload, mtime=0))
            (fixtures / f"{name}.schem").write_bytes(raw_sources[name])
        shutil.copy2(args.original, fixtures / "original-bindings.json")
        (OUT / manifest_name).write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
