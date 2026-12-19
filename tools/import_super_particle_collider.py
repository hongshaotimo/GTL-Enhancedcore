"""Bind the reviewed SchemTool geometry to the installed collider's original rules.

First run tools/SchematicSnapshot.java and SchemTool's resource command on the
preserved SchemTool/input/super_particle_collider.schem. Neither input is modified.
"""
import argparse
from collections import Counter
import gzip
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/data/gtl_enhancedcore/structures/gtl"
CASING = "gtlcore:lafium_mechanical_casing"
# Symbols from the reviewed SchemTool output; active state never locks formation.
MATERIALS = {
    "A": CASING,
    "B": "gtceu:enriched_naquadah_frame",
    "D": "gtlcore:naquadah_alloy_casing",
    "E": "gtceu:superconducting_coil",
    "F": "gtceu:laminated_glass",
    "G": "gtceu:cyan_lamp",
    "I": "gtceu:orange_lamp",
    "J": "kubejs:accelerated_pipeline",
    "K": "gtceu:fusion_casing_mk2",
    "L": "gtceu:zpm_machine_casing",
    "N": "gtceu:tungstensteel_pipe_casing",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--snapshot", type=Path, required=True)
    parser.add_argument("--generated", type=Path, required=True)
    args = parser.parse_args()
    source = ROOT / "SchemTool/input/super_particle_collider.schem"
    source_hash = hashlib.sha256(source.read_bytes()).hexdigest()
    snapshot = json.loads(args.snapshot.read_text(encoding="utf-8"))
    if snapshot["sourceSha256"] != source_hash:
        raise ValueError("Stale schematic snapshot")
    size = [snapshot[k] for k in ("width", "height", "length")]
    if size != [197, 83, 209]:
        raise ValueError(f"Unreviewed schematic dimensions: {size}")
    width, height, depth = size
    raw = gzip.decompress(args.generated.read_bytes()).decode("ascii")
    lines = raw.splitlines()
    if lines[0] != f"{width} {height} {depth}" or len(lines) != depth * height + 1:
        raise ValueError("Unexpected SchemTool resource dimensions")
    rows = lines[1:]
    if any(len(row) != width for row in rows):
        raise ValueError("Invalid resource row width")
    palette = {value: state for state, value in snapshot["palette"].items()}
    symbols = {block: char for char, block in MATERIALS.items()} | {
        "minecraft:air": " ", "minecraft:diamond_block": "C", "minecraft:diamond_ore": "X"}
    states = {}
    # MAX_Z: no axis flip. Check every source position against the independent
    # SchemTool resource, including air and the controller's complete hatch panel.
    for i, value in enumerate(snapshot["blockData"]):
        x, y, z = i % width, i // (width * depth), i // width % depth
        state = palette[value]
        block = state.split("[", 1)[0]
        if block not in symbols or rows[z * height + y][x] != symbols[block]:
            raise ValueError(f"Schematic/resource mismatch at {(x, y, z)}: {state}")
        states.setdefault(block, set()).add(state)
    counts = Counter("".join(rows))
    if counts["C"] != 1 or counts["X"] != 24:
        raise ValueError("Expected one controller and 24 hatch markers")
    for z in range(depth):
        for y in range(height):
            for x, char in enumerate(rows[z * height + y]):
                if char == "C" and (x, y, z) != (93, 41, 208):
                    raise ValueError("Controller moved")
                if char == "X" and not (z == 208 and 91 <= x <= 95 and 39 <= y <= 43
                                        and (x, y) != (93, 41)):
                    raise ValueError("Hatch marker outside the reviewed front panel")
    original = json.loads((ROOT / "src/test/resources/gtl-structure-upgrades-20261013/original-bindings.json")
                          .read_text(encoding="utf-8"))["super_particle_collider"]
    samples = {p["symbol"]: p["sample"] for p in original["predicates"]}
    bindings = {
        " ": {"mode": "any"},
        "@": {"mode": "original", "sample": samples["a"]},
        "#": {"mode": "hatch", "sample": samples["b"], "block": CASING, "fallback": CASING},
    }
    for char, block in MATERIALS.items():
        if char == "A":
            binding = {"mode": "casing", "sample": samples["b"], "block": block}
        elif char in ("B", "E", "J"):
            binding = {"mode": "original", "sample": samples[{"B": "f", "E": "e", "J": "d"}[char]],
                       "block": block}
        else:
            properties = {}
            block_states = states[block]
            if len(block_states) != 1:
                raise ValueError(f"Multiple states need review: {block_states}")
            state = next(iter(block_states))
            if "[" in state:
                properties = dict(part.split("=", 1) for part in state.split("[", 1)[1][:-1].split(","))
            if not properties.keys() <= {"active", "bloom", "inverted", "lit", "powered"}:
                raise ValueError(f"Unreviewed block state: {state}")
            binding = {"mode": "literal", "block": block, "properties": properties}
        bindings[char] = binding
    payload = (raw.translate(str.maketrans({"C": "@", "X": "#"}))).encode("ascii")
    counts = dict(Counter(payload.decode("ascii").split("\n", 1)[1].replace("\n", "")))
    spec = {
        "namespace": "gtceu", "originalSize": original["size"], "sourceSize": size, "size": size,
        "sourceController": [93, 41, 208], "sourceNormal": [0, 0, 1],
        "controllerPosition": [93, 41, 208], "bindings": bindings, "counts": counts,
        "hatches": ["#"], "controller": "@", "diamondOreMarkers": 24, "hatchFallback": CASING,
        "sourceSha256": source_hash, "sha256": hashlib.sha256(payload).hexdigest(),
    }
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "super_particle_collider.pattern.gz").write_bytes(gzip.compress(payload, mtime=0))
    (OUT / "super_particle_collider.json").write_text(
        json.dumps({"super_particle_collider": spec}, indent=2) + "\n", encoding="utf-8")
    print(f"Imported {width}x{height}x{depth}; controller=(93,41,208); hatches=24; fallback={CASING}")
    print(f"Verified all {width * height * depth:,} schematic positions; source SHA256={source_hash}")


if __name__ == "__main__":
    main()
