"""Import reviewed WorldEdit geometry without changing GTL recipe or hatch rules.

SchematicSnapshot supplies the validated NBT data. Source hashes and interface
metadata prevent accidentally importing the old desktop exports or stale JSON.
"""
import argparse
from collections import Counter, defaultdict
import gzip
import hashlib
import json
from pathlib import Path
from align_structure_casings import align

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/data/gtl_enhancedcore/structures/gtl"
FIXTURES = ROOT / "src/test/resources/gtl-megastructures"
NORMALS = {(0, 0, -1), (0, 0, 1), (-1, 0, 0), (1, 0, 0)}


def base_block(state):
    return state.split("[", 1)[0]


def pattern_position(point, size, normal):
    """Sponge XYZ -> default GTCEu LEFT/UP/FRONT (character,row,aisle)."""
    x, y, z = point
    width, _, depth = size
    if normal == (0, 0, -1):
        return width - 1 - x, y, depth - 1 - z
    if normal == (0, 0, 1):
        return x, y, z
    if normal == (-1, 0, 0):
        return z, y, width - 1 - x
    if normal == (1, 0, 0):
        return depth - 1 - z, y, x
    raise ValueError(f"Unsupported controller normal {normal}")


def import_structure(name, source, metadata, original):
    size = [source["width"], source["height"], source["length"]]
    normal = tuple(metadata["controllerNormal"])
    if normal not in NORMALS or size != metadata["dimensions"]:
        raise ValueError(f"{name}: invalid dimensions/controller normal")
    width, height, depth = size
    if len(source["blockData"]) != width * height * depth:
        raise ValueError(f"{name}: invalid block count")
    for state in source["palette"]:
        if "[" in state and state.split("[", 1)[1] not in {"active=false]", "active=true]"}:
            raise ValueError(f"{name}: directional/stateful block needs explicit review: {state}")
    palette = {value: base_block(key) for key, value in source["palette"].items()}
    data = source["blockData"]

    def block_at(point):
        x, y, z = point
        if not (0 <= x < width and 0 <= y < height and 0 <= z < depth):
            return "minecraft:air"
        return palette[data[y * width * depth + z * width + x]]

    controller, ports = [], []
    for index, value in enumerate(data):
        block = palette[value]
        if block in {"minecraft:diamond_block", "minecraft:diamond_ore"}:
            point = [index % width, index // (width * depth), (index // width) % depth]
            (controller if block.endswith(":diamond_block") else ports).append(point)
    if controller != [metadata["core"]]:
        raise ValueError(f"{name}: expected exactly the reviewed controller")
    if not ports or sorted(ports) != sorted(port["position"] for port in metadata["ports"]):
        raise ValueError(f"{name}: hatch markers differ from reviewed interface")
    if any(port["normal"] != list(normal) for port in metadata["ports"]):
        raise ValueError(f"{name}: inconsistent hatch normals")
    for point in controller + ports:
        if block_at([a + b for a, b in zip(point, normal)]) != "minecraft:air":
            raise ValueError(f"{name}: obstructed interface at {point}")

    by_block = defaultdict(list)
    for symbol, binding in original["predicates"].items():
        by_block[binding["block"]].append((symbol, binding))
    hatch_bindings = [b for b in original["predicates"].values() if b["note"].startswith("hatch")]
    if len(hatch_bindings) != 1:
        raise ValueError(f"{name}: explicit per-hatch-type mapping required")
    hatch = hatch_bindings[0]

    # Sample the edge of the marker panel, not its inner decorative machinery.
    rim = Counter()
    panel = {tuple(p) for p in controller + ports}
    for point in panel:
        for axis in range(3):
            if normal[axis]:
                continue
            for delta in (-1, 1):
                neighbor = list(point)
                neighbor[axis] += delta
                if tuple(neighbor) not in panel:
                    block = block_at(neighbor)
                    if block in by_block and any(
                            not b["note"] or b["note"].startswith(("hatch", "literal"))
                            for _, b in by_block[block]):
                        rim[block] += 1
    if not rim:
        raise ValueError(f"{name}: no surrounding casing for empty hatch positions")
    fallback = sorted(rim, key=lambda b: (-rim[b], b != hatch["block"], b))[0]

    bindings = {
        " ": {"mode": "any"},
        "@": {"mode": "original", "sample": original["controller"]},
        "#": {"mode": "hatch", "sample": hatch["sample"],
              "block": hatch["block"], "fallback": fallback},
    }
    symbols = {}
    for block in sorted(set(palette.values()) - {
            "minecraft:air", "minecraft:diamond_block", "minecraft:diamond_ore"}):
        options = by_block.get(block)
        if not options:
            raise ValueError(f"{name}: unreviewed structural block {block}")
        # Keep the original shared casing counter, but never allow hatches in the body.
        binding = hatch if block == hatch["block"] else options[0][1]
        symbol = chr(ord("A") + len(symbols))
        symbols[block] = symbol
        bindings[symbol] = {
            "mode": "casing" if binding is hatch else "original",
            "sample": binding["sample"], "block": block,
        }

    pattern_size = [depth, height, width] if normal[0] else size
    pw, ph, pd = pattern_size
    grid = [[[" "] * pw for _ in range(ph)] for _ in range(pd)]
    for index, value in enumerate(data):
        block = palette[value]
        symbol = {"minecraft:air": " ", "minecraft:diamond_block": "@",
                  "minecraft:diamond_ore": "#"}.get(block, symbols.get(block))
        if symbol is None:
            raise ValueError(f"{name}: missing symbol for {block}")
        point = (index % width, index // (width * depth), (index // width) % depth)
        x, y, z = pattern_position(point, size, normal)
        grid[z][y][x] = symbol
    rows = ["".join(row) for aisle in grid for row in aisle]
    counts = Counter("".join(rows))
    payload = f"{pw} {ph} {pd}\n" + "".join(row + "\n" for row in rows)
    spec = {
        "originalSize": original["size"], "sourceSize": size, "size": pattern_size,
        "sourceController": controller[0], "sourceNormal": list(normal),
        "controllerPosition": list(pattern_position(controller[0], size, normal)),
        "bindings": bindings, "counts": dict(counts), "hatches": ["#"], "controller": "@",
        "diamondOreMarkers": len(ports), "hatchFallback": fallback,
        "sourceSha256": metadata["sha256"],
        "sha256": hashlib.sha256(payload.encode("ascii")).hexdigest(),
    }
    return payload.encode("ascii"), align(name, spec)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--snapshots", type=Path, required=True)
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--metadata", type=Path, required=True)
    args = parser.parse_args()
    originals = json.loads((FIXTURES / "original/bindings.json").read_text(encoding="utf-8"))
    metadata = {}
    for path in args.metadata.glob("*.metadata.json"):
        item = json.loads(path.read_text(encoding="utf-8"))
        if item["machine"] in metadata:
            raise ValueError(f"Duplicate metadata for {item['machine']}")
        metadata[item["machine"]] = item
    manifest, payloads = {}, {}
    for name, original in sorted(originals.items()):
        raw = (args.source / f"{name}.schem").read_bytes()
        if hashlib.sha256(raw).hexdigest() != metadata[name]["sha256"]:
            raise ValueError(f"{name}: source schematic differs from reviewed metadata")
        if (FIXTURES / f"{name}.schem").read_bytes() != raw:
            raise ValueError(f"{name}: update the immutable source fixture first")
        source = json.loads((args.snapshots / f"{name}.json").read_text(encoding="utf-8"))
        if source.get("sourceSha256") != metadata[name]["sha256"]:
            raise ValueError(f"{name}: stale snapshot; rerun SchematicSnapshot")
        payloads[name], manifest[name] = import_structure(name, source, metadata[name], original)
    # Validate the complete set before replacing any runtime resource.
    OUT.mkdir(parents=True, exist_ok=True)
    for name, payload in payloads.items():
        (OUT / f"{name}.pattern.gz").write_bytes(gzip.compress(payload, mtime=0))
        spec = manifest[name]
        print(name, "x".join(map(str, spec["size"])), f"ports={spec['diamondOreMarkers']}",
              f"fallback={spec['hatchFallback']}")
    (OUT / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
