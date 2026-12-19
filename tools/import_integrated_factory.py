"""Import the reviewed factory snapshot, opening only its central 11x13 panel to hatches.

Create the snapshot with tools/SchematicSnapshot.java and the existing SchemTool reader.
The original WorldEdit file is read-only; all lamp options remain in the review manifest.
"""
import argparse
from collections import Counter
import gzip
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
NAME = "integrated_universal_factory"
SYMBOLS = {
    "minecraft:air": " ",
    "minecraft:diamond_block": "C",
    "minecraft:diamond_ore": "X",
    "gtlcore:multi_functional_casing": "A",
    "gtceu:mv_machine_casing": "B",
    "gtceu:solid_machine_casing": "D",
    "gtceu:steel_gearbox": "E",
    "gtceu:steel_pipe_casing": "F",
    "gtceu:cupronickel_coil_block[active=false]": "G",
    "ae2:quartz_glass": "I",
    "gtceu:white_lamp[bloom=false,inverted=true,lit=true,powered=false]": "J",
}


def convert(source):
    w, h, d = source["width"], source["height"], source["length"]
    if [w, h, d] != [49, 31, 49] or len(source["blockData"]) != w * h * d:
        raise ValueError("The reviewed factory dimensions changed")
    if set(source["palette"]) != set(SYMBOLS):
        raise ValueError("The reviewed factory palette changed")
    palette = {value: state for state, value in source["palette"].items()}
    rows, counts = [], Counter()
    for z in reversed(range(d)):
        for y in range(h):
            row = []
            for x in reversed(range(w)):
                state = palette[source["blockData"][y * w * d + z * w + x]]
                symbol = SYMBOLS[state]
                if z == 0 and 19 <= x <= 29 and 9 <= y <= 21:
                    symbol = {"A": "Q"}.get(symbol, symbol)
                row.append(symbol)
                counts[symbol] += 1
            rows.append("".join(row))
    if counts["C"] != 1 or counts["X"] != 24 or counts["Q"] != 118 or counts["J"] != 4:
        raise ValueError("The reviewed controller/panel changed")
    if rows[(d - 1) * h + 15][24] != "C":
        raise ValueError("Unexpected controller anchor")
    payload = (f"{w} {h} {d}\n" + "\n".join(rows) + "\n").encode("ascii")
    manifest = {
        "sourceSha256": source["sourceSha256"],
        "size": [w, h, d],
        "sourceController": [24, 15, 0],
        "controllerPosition": [24, 15, 48],
        "counts": dict(sorted(counts.items())),
        "palette": SYMBOLS,
        "frontHatchSymbols": ["Q", "X"],
        "hatchPanelBounds": {"x": [19, 29], "y": [9, 21], "z": 48},
        "hatchPositions": counts["Q"] + counts["X"],
        "sha256": hashlib.sha256(payload).hexdigest(),
    }
    return payload, manifest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--snapshot", type=Path, required=True)
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    source = json.loads(args.snapshot.read_text(encoding="utf-8"))
    original = args.source.read_bytes()
    if hashlib.sha256(original).hexdigest() != source["sourceSha256"]:
        raise ValueError("Source changed since snapshot")
    payload, manifest = convert(source)
    if args.write:
        output = ROOT / "src/main/resources/data/gtl_enhancedcore/structures"
        fixtures = ROOT / "src/test/resources/integrated-factory"
        fixtures.mkdir(parents=True, exist_ok=True)
        (output / f"{NAME}.pattern.gz").write_bytes(gzip.compress(payload, mtime=0))
        (fixtures / f"{NAME}.schem").write_bytes(original)
        (fixtures / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
