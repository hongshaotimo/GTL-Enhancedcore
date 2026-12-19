"""Generate/recheck reviewed, deletion-only runtime geometry; original imports stay intact.

Usage: python tools/hollow_structures.py --write (or --check).
Requires numpy, scipy and Pillow. Asset inputs are read-only local dependencies and
the configured KubeJS directory; their hashes and opacity evidence are recorded.
"""
from __future__ import annotations

import argparse
from collections import Counter
import gzip
import hashlib
import io
import json
from pathlib import Path
import zipfile

import numpy as np
from PIL import Image

from hidden_structure_geometry import hidden_mask

ROOT = Path(__file__).resolve().parents[1]
STRUCTURES = ROOT / "src/main/resources/data/gtl_enhancedcore/structures"
ROOT_RESOURCE = "/data/gtl_enhancedcore/structures/"
MANIFEST = STRUCTURES / "hollow/manifest.json"
DEFAULT_ASSETS = Path(r"C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced/kubejs")


def digest(data):
    return hashlib.sha256(data).hexdigest()


def read_pattern(path):
    payload = gzip.decompress(path.read_bytes())
    header, *rows = payload.decode("ascii").splitlines()
    w, h, d = map(int, header.split())
    assert len(rows) == h * d and all(len(row) == w for row in rows), path
    return payload, np.frombuffer("".join(rows).encode("ascii"), dtype=np.uint8).reshape(d, h, w).copy()


def payload_for(grid):
    d, h, w = grid.shape
    return (f"{w} {h} {d}\n".encode("ascii") +
            b"\n".join(row.tobytes() for aisle in grid for row in aisle) + b"\n")


class Assets:
    """Accept only six opaque textured faces on a full cube, in every variant."""
    def __init__(self, kubejs):
        self.kubejs = kubejs
        self.jars = [zipfile.ZipFile(p) for p in sorted((ROOT / "libs").glob("*.jar"))
                     if p.name in ("gtceu-1.20.1-1.4.4.jar", "gtlcore-1.2.3.2-fix4.jar",
                                   "gtladditions-3.3.1Custom.jar", "appliedenergistics2-forge-15.4.10.jar")]
        self.evidence = {}
        self.cache = {}
        self.used = {}

    def get(self, path):
        local = self.kubejs / path
        if local.is_file():
            data = local.read_bytes()
        else:
            data = None
            for jar in self.jars:
                try:
                    data = jar.read(path)
                    break
                except KeyError:
                    continue
            if data is None:
                raise ValueError("missing asset " + path)
        self.used[path] = digest(data)
        return data

    @staticmethod
    def asset(location, kind, suffix=".json"):
        namespace, path = location.split(":", 1) if ":" in location else ("minecraft", location)
        return f"assets/{namespace}/{kind}/{path}{suffix}"

    def model(self, name, seen=()):
        if name in seen:
            raise ValueError("cyclic model " + name)
        if name in ("minecraft:block/cube_all", "minecraft:block/cube_column",
                    "minecraft:block/cube_bottom_top", "minecraft:block/cube", "block/cube_all",
                    "block/cube_column", "block/cube_bottom_top"):
            if "cube_all" in name:
                textures = {face: "#all" for face in ("up", "down", "north", "south", "east", "west")}
            elif "cube_column" in name:
                textures = {face: "#end" if face in ("up", "down") else "#side"
                            for face in ("up", "down", "north", "south", "east", "west")}
            else:
                textures = {face: "#" + (face if face in ("up", "down") else "side")
                            for face in ("up", "down", "north", "south", "east", "west")}
                if "bottom_top" in name:
                    textures["up"], textures["down"] = "#top", "#bottom"
            return {"textures": {}, "elements": [{"from": [0, 0, 0], "to": [16, 16, 16],
                    "faces": {f: {"texture": t} for f, t in textures.items()}}]}
        source = json.loads(self.get(self.asset(name, "models")))
        if any(k in source for k in ("loader", "render_type")):
            raise ValueError("custom/translucent model " + name)
        result = self.model(source["parent"], (*seen, name)) if source.get("parent") not in (
                None, "block/block", "minecraft:block/block") else {"textures": {}}
        result = dict(result)
        result["textures"] = {**result.get("textures", {}), **source.get("textures", {})}
        if "elements" in source:
            result["elements"] = source["elements"]
        return result

    def texture_opaque(self, texture):
        png = self.get(self.asset(texture, "textures", ".png"))
        with Image.open(io.BytesIO(png)) as image:
            return image.convert("RGBA").getchannel("A").getextrema() == (255, 255)

    def cube_opaque(self, model):
        elements = model.get("elements", [])
        if len(elements) != 1:
            return False
        cube = elements[0]
        if cube.get("from") != [0, 0, 0] or cube.get("to") != [16, 16, 16] or "rotation" in cube:
            return False
        faces = cube.get("faces", {})
        if set(faces) != {"down", "up", "north", "east", "south", "west"}:
            return False
        for face in faces.values():
            texture = face["texture"]
            seen = set()
            while texture.startswith("#"):
                if texture in seen:
                    return False
                seen.add(texture)
                texture = model["textures"][texture[1:]]
            if not self.texture_opaque(texture):
                return False
        return True

    def opaque(self, block):
        if not block or block.startswith("parameter:"):
            return False
        if block in self.cache:
            return self.cache[block]
        result, why = False, "unknown geometry/texture; conducts sight"
        try:
            # These renderers admit sight independently of their default item model.
            if any(word in block for word in ("glass", "frame", "lamp", "beacon", "chain", "bars")):
                why = "transparent/partial/variable renderer; conducts sight"
            elif block.startswith("minecraft:"):
                result = block in {"minecraft:iron_block", "minecraft:gold_block", "minecraft:glowstone",
                                  "minecraft:sea_lantern", "minecraft:shroomlight", "minecraft:quartz_block",
                                  "minecraft:blackstone", "minecraft:polished_blackstone"}
                why = "vanilla full opaque cube" if result else why
            elif block.startswith("kubejs:"):
                # Exact registrations read from the supplied instance's current startup script.
                script = self.kubejs / "startup_scripts/block_registration.js"
                data = script.read_bytes()
                self.used["startup_scripts/block_registration.js"] = digest(data)
                simple = {"neutronium_pipe_casing", "neutronium_gearbox", "laser_cooling_casing",
                          "dimensional_bridge_casing", "high_strength_concrete", "annihilate_core",
                          "aggregatione_core", "accelerated_pipeline", "hollow_casing",
                          "spacetime_assembly_line_unit", "spacetime_assembly_line_casing",
                          "machine_casing_circuit_assembly_line", "containment_field_generator",
                          "restraint_device"}
                name = block.split(":", 1)[1]
                if name in simple and f'"{name}"' in data.decode("utf8"):
                    result = self.texture_opaque("kubejs:block/" + name)
                    why = "reviewed KubeJS basicMetal full cube + opaque PNG"
                elif name.endswith("_coil_block") and name[:-11] in {
                        "abyssalalloy", "titansteel", "adamantine", "naquadriatictaranium",
                        "starmetal", "infinity", "hypogen", "eternity"}:
                    result = self.texture_opaque("kubejs:block/" + name)
                    why = "reviewed gtceu:coil full cube + opaque PNG"
                elif name == "speeding_pipe":
                    result = all(self.texture_opaque("kubejs:block/" + name + suffix)
                                 for suffix in ("_top", "_side"))
                    why = "reviewed KubeJS basicMetal faces + opaque PNGs"
            else:
                state = json.loads(self.get(self.asset(block, "blockstates")))
                if "multipart" in state:
                    raise ValueError("multipart state")
                variants = [value for v in state["variants"].values()
                            for value in (v if isinstance(v, list) else [v])]
                result = bool(variants) and all(self.cube_opaque(self.model(v["model"])) for v in variants)
                why = "all state variants: full cube + six fully opaque PNG faces"
        except (ValueError, KeyError, OSError) as exc:
            why = str(exc)
        self.cache[block] = bool(result)
        self.evidence[block] = {"opaque": bool(result), "evidence": why}
        return bool(result)


def generate(args):
    bindings = json.loads((ROOT / "tools/hidden_structure_bindings.json").read_text(encoding="utf8"))
    assets = Assets(args.kubejs)
    result = {"schema": 1, "algorithm": "exterior-26-once; immutable-visible-shell; removed-to-any",
              "resources": {}}
    outputs = {}
    report = []
    for name, spec in bindings["resources"].items():
        resource = spec["resource"]
        relative = resource.removeprefix(ROOT_RESOURCE)
        original, grid = read_pattern(STRUCTURES / relative)
        symbols = spec["symbols"]
        if spec.get("preserveSource", False):
            # Authored air and solids are mandatory; keep both runtime routes byte-identical.
            target = "hollow/" + relative
            outputs[STRUCTURES / target] = (STRUCTURES / relative).read_bytes()
            opaque = sorted(c for c, rule in symbols.items() if rule.get("opaqueOccluder") is True
                            or ("opaqueOccluder" not in rule and rule.get("mode") == "fixed" and assets.opaque(rule.get("block"))))
            entry = {"resource": resource, "size": list(reversed(grid.shape)), "sourceSha256": digest(original),
                     "removed": 0, "removedBySymbol": {}, "opaqueSymbols": "".join(opaque),
                     "remaining": int(((grid != ord(" ")) & (grid != ord("."))).sum()),
                     "optimizedResource": ROOT_RESOURCE + target, "optimizedSha256": digest(original)}
            result["resources"][resource] = entry
            report.append({"file": relative, **entry})
            continue
        opaque = [ord(c) for c, rule in symbols.items()
                  if not rule.get("protected", False) and not rule.get("context")
                  and rule.get("mode") not in ("hatch", "controller", "any", "unmapped", "air", "heating_coils", "tier")
                  and assets.opaque(rule.get("block"))]
        hidden = hidden_mask(grid, opaque)
        removed = np.zeros_like(hidden)
        counts = Counter()
        for char, rule in symbols.items():
            if not rule.get("removableHidden", False):
                continue
            cells = grid == ord(char)
            candidate = hidden & cells
            # Keep representative dynamic coil/tier cells and every required casing minimum.
            minimum = max(0, rule.get("minimumRetained", 0))
            indexes = np.flatnonzero(candidate)
            spare = int(cells.sum()) - minimum
            if spare < len(indexes):
                candidate.flat[indexes[max(0, spare):]] = False
            layer_min = max(0, rule.get("minimumRetainedPerLayer", 0))
            if layer_min:
                for z in range(len(grid)):
                    indexes = np.flatnonzero(candidate[z])
                    spare = int(cells[z].sum()) - layer_min
                    candidate[z].flat[indexes[max(0, spare):]] = False
            removed |= candidate
            if candidate.any():
                counts[char] = int(candidate.sum())
        # Keep a closed visible shell: new voids may not open any possible exterior sight region.
        # Opaque positions removed in a sealed interior remain sealed as a union, not a peel loop.
        after_grid = grid.copy()
        after_grid[removed] = ord(" ")
        if removed.any():
            assert hidden_mask(after_grid, opaque)[removed].all(), f"Opened exterior sight in {relative}"
        # Deleting interior cells must leave every exterior sight cell unreachable from the new void.
        output = after_grid
        assert np.array_equal(output[~removed], grid[~removed])
        entry = {"resource": resource, "size": list(reversed(grid.shape)),
                 "sourceSha256": digest(original), "removed": int(removed.sum()),
                 "removedBySymbol": dict(sorted(counts.items())),
                 "opaqueSymbols": "".join(chr(c) for c in sorted(opaque)),
                 "remaining": int(((output != 32)).sum())}
        if removed.any():
            payload = payload_for(output)
            target = "hollow/" + relative
            outputs[STRUCTURES / target] = gzip.compress(payload, mtime=0)
            entry["optimizedResource"] = ROOT_RESOURCE + target
            entry["optimizedSha256"] = digest(payload)
        result["resources"][resource] = entry
        report.append({"file": relative, **entry})
        print(f'{relative}: remove {entry["removed"]:,}', flush=True)
    result["opacity"] = dict(sorted(assets.evidence.items()))
    result["assetHashes"] = dict(sorted(assets.used.items()))
    result["bindingsSha256"] = digest((ROOT / "tools/hidden_structure_bindings.json").read_bytes())
    data = (json.dumps(result, ensure_ascii=False, indent=2) + "\n").encode("utf8")
    outputs[MANIFEST] = data
    if args.write:
        for path, payload in outputs.items():
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    else:
        for path, payload in outputs.items():
            assert path.read_bytes() == payload, f"Stale optimized resource: {path}; rerun --write"
        expected = {p for p in outputs if p.suffix == ".gz"}
        assert set((STRUCTURES / "hollow").rglob("*.pattern.gz")) == expected, "Orphan optimized geometry"
    changed = [x for x in report if x["removed"]]
    print(f'PASS: {len(report)} reviewed resources, {len(changed)} optimized, '
          f'{sum(x["removed"] for x in report):,} blocks removed')


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kubejs", type=Path, default=DEFAULT_ASSETS)
    choice = parser.add_mutually_exclusive_group(required=True)
    choice.add_argument("--write", action="store_true")
    choice.add_argument("--check", action="store_true")
    generate(parser.parse_args())
