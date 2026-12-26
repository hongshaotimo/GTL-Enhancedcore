"""Render an empty V11 campus directly from WLG1 and the file-campus resources.

Camera poses use world X, height above grade, world Z. Each crop is rasterized
in [half-height Y, Z, X] order for the CPU ray tracer. See README.md for the
limits of this preview relative to a real Forge client.
"""

import argparse
import gzip
import json
import os
import struct
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
from PIL import Image, ImageFilter

HERE = Path(__file__).resolve().parent
CORE = HERE.parents[3]
WORLDGEN = CORE / "src/main/resources/data/gtl_enhancedcore/worldgen"
PRESET = "natural_woodland_v11"
MODELS = CORE / "src/main/resources/assets/gtl_enhancedcore/models/block/campus"
# Avoid expanding a dense volume up to every orbital marker. The tallest
# V11 architecture is 26 blocks. Unsupported future scenery fails explicitly.
HEIGHT = 60
COLORS = {
    "gray_concrete": 0x3C4149,
    "light_gray_concrete": 0x989894,
    "white_concrete": 0xD5DCE0,
    "polished_andesite": 0x909393,
    "polished_diorite": 0xC4C4BF,
    "stone_bricks": 0x85888A,
    "smooth_quartz": 0xF1ECE6,
    "quartz_bricks": 0xE1D9CE,
    "smooth_quartz_slab": 0xF1ECE6,
    "deepslate_tile_slab": 0x393E47,
    "deepslate_tiles": 0x343840,
    "waxed_oxidized_cut_copper": 0x379480,
    "waxed_exposed_cut_copper": 0xB66F4D,
    "waxed_weathered_cut_copper": 0x528D80,
    "yellow_terracotta": 0xB88335,
    "cyan_stained_glass": 0x218194,
    "light_blue_stained_glass": 0x73BED3,
    "gray_stained_glass": 0x364249,
    "spruce_slab": 0xA27552,
    "stripped_spruce_wood": 0x966A4C,
    "dark_oak_wood": 0x533C2A,
    "birch_wood": 0xD6CDBC,
    "oak_leaves": 0x5C8C48,
    "birch_leaves": 0x83AA52,
    "azalea_leaves": 0x56823B,
    "flowering_azalea_leaves": 0x94836A,
    "grass_block": 0x8FAC59,
    "moss_block": 0x739648,
    "diorite": 0xCBC9C5,
    "sea_lantern": 0xB5F9FA,
    "ochre_froglight": 0xFFDF92,
    "water": 0x408CA0,
    "device": 0x61D4EC,
    "marker": 0x438BA2,
}
STONE, LEAF, GLASS, WATER, LIGHT, WARM, WOOD, GRASS, STEEL, QUARTZ, DEVICE, MARKER = range(12)


def kind(s):
    if "leaves" in s:
        return LEAF
    if "glass" in s:
        return GLASS
    if "wood" in s or "planks" in s or s == "spruce_slab":
        return WOOD
    if "concrete" in s or "deepslate" in s:
        return STEEL
    if "quartz" in s:
        return QUARTZ
    return {
        "water": WATER,
        "ochre_froglight": WARM,
        "sea_lantern": LIGHT,
        "device": DEVICE,
        "grass_block": GRASS,
        "moss_block": GRASS,
        "marker": MARKER,
    }.get(s, STONE)


def turn(x, z, n):
    """The four clockwise rotations supported by CampusScene."""
    return ((x, z), (-z, x), (-x, -z), (z, -x))[n % 4]


def load(worldgen=WORLDGEN):
    plan = json.loads((worldgen / f"{PRESET}_layout.json").read_bytes())
    arch = json.loads((worldgen / f"{PRESET}_architecture.json").read_bytes())
    profiles = arch["groundMap"]["profiles"]
    with gzip.open(worldgen / f"{PRESET}.ground.gz", "rb") as stream:
        magic, w, d, num = struct.unpack(">4sIII", stream.read(16))
        if (
            magic != b"WLG1"
            or w != d
            or w % 2
            or not 0 < w <= 4096
            or not 0 < num <= 256
            or num != len(profiles)
            or plan["bounds"] != [-w // 2, -d // 2, w // 2 - 1, d // 2 - 1]
        ):
            raise ValueError("Unexpected WLG1 header, palette or world bounds")
        floor = np.frombuffer(stream.read(w * d), np.uint8).reshape((d, w))
        if floor.max() >= num or stream.read(5) != bytes(4):
            raise ValueError("Invalid WLG1 palette indices or unexpected runtime trees")
    if any(p["above"] or p["habitat"] != -1 for p in profiles):
        raise ValueError("Expected the template-only V11 landscape")
    scene = arch["scene"]
    if any(s["bounds"][4] >= 0 for s in scene["shapes"]):
        raise ValueError("Expected all direct shapes to be below grade")
    return plan, scene, floor, profiles


class Model:
    """Expand the small template instances once, then voxelize per camera."""

    def __init__(self, plan, scene, floor, profiles):
        self.floor = floor
        self.half = len(floor) // 2
        self.ids = {}
        self.palette = {}
        self.blocks = np.array([self.material(p["surface"], p["color"]) for p in profiles], np.uint8)
        self.shapes = []
        for inst in scene["instances"]:
            if inst["rotation"] not in (0, 90, 180, 270):
                raise ValueError("Unsupported rotation")
            x, y, z = inst["x"], inst["y"], inst["z"]
            n = inst["rotation"] // 90
            for shape in scene["templates"][inst["template"]]:
                if shape["type"] not in ("ellipsoid", "box") or shape.get("inner"):
                    raise ValueError(f"Unsupported V11 shape {shape}")
                a, b, c, d, e, f = shape["bounds"]
                left, near = turn(a, c, n)
                right, far = turn(d, f, n)
                state = scene["palette"][shape["material"]]
                start = 2 * (b + y) + int("type=top" in state)
                end = 2 * (e + y) + 1 - int("type=bottom" in state)
                if not 2 <= start <= end < HEIGHT or ("_slab" in state and b != e):
                    raise ValueError(f"Unsupported height or slab {shape}")
                self.shapes.append(
                    (
                        x + min(left, right),
                        start,
                        z + min(near, far),
                        x + max(left, right),
                        end,
                        z + max(near, far),
                        self.material(state),
                        shape["type"] == "ellipsoid",
                    )
                )
        self.shapes.append((0, 2, 0, 0, 2, 0, self.material("device"), False))
        self.high_markers = []
        for plot in plan["plots"]:
            for item in [plot, *plot.get("controllerMarkers", [])]:
                x, y, z = item["controller"]
                if 2 * y >= HEIGHT:
                    self.high_markers.append((x, 2 * y, z, self.material("marker")))
                else:
                    self.shapes.append((x, 2 * y, z, x, 2 * y, z, self.material("marker"), False))
        print(
            f"{len(self.shapes)} elements, {len(self.ids)} materials. "
            f"{len(self.high_markers)} high markers indexed separately.",
            flush=True,
        )

    def material(self, state, override=None):
        name = state.split(":")[-1].split("[")[0]
        if name == "air":
            return 0
        key = (name, override)
        if key not in self.ids:
            index = len(self.ids) + 1
            if index >= 256:
                raise ValueError("Preview palette exceeds 255 non-air materials")
            self.ids[key] = index
            color = override if override is not None else COLORS[name]
            self.palette[index] = (color >> 16, (color >> 8) & 255, color & 255, kind(name))
        return self.ids[key]

    def crop(self, eye, target, radius):
        """Place the blocks in scene order. The last shape at a voxel wins."""
        cx, cz = round(eye[0]), round(eye[2])
        h = self.half
        left, top = max(-h, cx - radius), max(-h, cz - radius)
        right, bottom = min(h, cx + radius), min(h, cz + radius)
        if not (-h <= cx < h and -h <= cz < h and 1 <= radius <= 1024):
            raise ValueError("Invalid camera position or rendering distance")
        floor = self.floor[top + h : bottom + h, left + h : right + h]
        voxels = np.zeros((HEIGHT, bottom - top, right - left), np.uint8)
        voxels[0] = voxels[1] = self.blocks[floor]
        for x, y, z, xx, yy, zz, material, ellipse in self.shapes:
            if x >= right or z >= bottom or xx < left or zz < top:
                continue
            x0, z0 = max(x, left), max(z, top)
            x1, z1 = min(right, xx + 1), min(bottom, zz + 1)
            block = voxels[y : yy + 1, z0 - top : z1 - top, x0 - left : x1 - left]
            if ellipse:
                # Match CampusScene.normalized, including the inclusive ends.
                row, depth, col = np.ogrid[y : yy + 1, z0:z1, x0:x1]
                distance = (
                    ((2 * col - x - xx) / (xx - x + 1)) ** 2
                    + ((2 * depth - z - zz) / (zz - z + 1)) ** 2
                    + ((2 * (row // 2) - y // 2 - yy // 2) / (yy // 2 - y // 2 + 1)) ** 2
                )
                block[distance <= 1 + 1e-10] = material
            else:
                block[:] = material

        def local(p):
            return p[0] - left + 0.5, p[1] + 1, p[2] - top + 0.5

        markers = [
            (x - left, y, z - top, marker)
            for x, y, z, marker in self.high_markers
            if left <= x < right and top <= z < bottom
        ]
        return voxels, local(eye), local(target), markers


def device_geometry():
    """Central teleporter and virtual marker, with model coordinates in sixteenths."""
    for name in ("central_teleporter", "virtual_marker"):
        parts = json.loads((MODELS / f"{name}.json").read_bytes())["elements"]
        if any("rotation" in p or p["to"][1] > 8 for p in parts):
            raise ValueError("Expected upright status devices shorter than half a block")
        yield [tuple(value / 16 for value in p["from"] + p["to"]) for p in parts]


def render(model, runner, options, name, eye, target, fov, night=False, radius=380):
    """Send a short ASCII header followed by the raw voxel bytes to trace.cpp."""
    voxels, eye, target, markers = model.crop(eye, target, radius)
    sy, sz, sx = voxels.shape
    w = options.width
    h = round(w * 9 / 16)
    scene = runner.parent / "scene.bin"
    raw = runner.parent / "view.rgb"
    with scene.open("wb") as out:

        def line(*items):
            out.write((" ".join(map(str, items)) + "\n").encode("ascii"))

        line(sx, sy, sz, w, h, options.aa, options.threads, int(night), radius, fov)
        line(*eye, *target, -0.6, 0.78, -0.46)
        line(len(model.ids))
        for index, values in model.palette.items():
            line(index, *values)
        for parts in device_geometry():
            line(len(parts))
            for part in parts:
                line(*part)
        line(len(markers))
        for marker in markers:
            line(*marker)
        voxels.tofile(out)
    del voxels
    subprocess.run([str(runner), scene.name, raw.name], cwd=runner.parent, check=True)
    image = Image.frombytes("RGB", (w, h), raw.read_bytes())
    if night:
        rgb = np.asarray(image).astype(np.float32)
        highlights = Image.fromarray(np.clip((rgb - 160) * 3, 0, 255).astype(np.uint8))
        for sigma, blend in [(w / 500, 0.25), (w / 180, 0.20), (w / 53, 0.13)]:
            rgb += np.asarray(highlights.filter(ImageFilter.GaussianBlur(sigma))) * blend
        image = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8))
    destination = options.output / f"{name}.png"
    image.save(destination)
    print("Saved", destination, flush=True)


# Camera, target, horizontal field of view, night lighting, maximum distance.
VIEWS = {
    "ae": ([-120, 64, 167], [10, 0, 9], 78, False, 500),
    "blue": ([-72, 35, 44], [-3, 7, 95], 84, True, 385),
    "campus": ([-147, 157, -141], [0, 0, 1], 75, False, 580),
    "entry": ([0, 1.62, 3], [0, 7, 86], 72, False, 410),
    "junction": ([-34, 27, 157], [6, 0, 117], 79, False, 400),
    "lake": ([-259, 7, 22], [-296, 0, 52], 83, False, 330),
    "orbit": ([41, 6, 77], [58, 5, 93], 73, False, 380),
    "factory": ([-420, 57, -165], [-445, 3, -259], 76, False, 420),
    "thermal": ([-360, 35, -85], [-479, 0, -141], 77, False, 405),
    "steam": ([197, 22, -113], [251, 2, -177], 76, False, 380),
    "floating": ([17, 23, 820], [-22, 2, 930], 84, False, 450),
    "orbital": ([-176, 246, -715], [0, 0, -1053], 85, False, 830),
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--worldgen", type=Path, default=WORLDGEN)
    parser.add_argument("--output", type=Path, default=CORE / "build/woodland-v11/preview")
    parser.add_argument("--width", type=int, default=1920)
    parser.add_argument("--aa", type=int, choices=range(1, 5), default=2)
    parser.add_argument("--threads", type=int, default=min(12, os.cpu_count() or 1))
    parser.add_argument("--cxx", default="g++", help="C++17 compiler with g++ style flags")
    parser.add_argument("shots", nargs="*", help="Default is all: " + ", ".join(VIEWS))
    args = parser.parse_args()
    if not 160 <= args.width <= 4096 or not 1 <= args.threads <= 64:
        parser.error("Expected width 160..4096 and threads 1..64.")
    if not set(args.shots) <= VIEWS.keys():
        parser.error("Unknown shot name. Use --help to list cameras.")
    model = Model(*load(args.worldgen))
    args.output.mkdir(exist_ok=True, parents=True)
    # Always compile from the source beside this script. A private working
    # directory also prevents readers from racing a partially written volume.
    with TemporaryDirectory(prefix="render-", dir=args.output.resolve()) as work:
        runner = Path(work) / ("trace.exe" if os.name == "nt" else "trace")
        subprocess.run(
            [args.cxx, "-std=c++17", "-O3", "-pthread", str(HERE / "trace.cpp"), "-o", str(runner)],
            cwd=work,
            check=True,
        )
        for name in args.shots or VIEWS:
            render(model, runner, args, name, *VIEWS[name])


if __name__ == "__main__":
    main()
