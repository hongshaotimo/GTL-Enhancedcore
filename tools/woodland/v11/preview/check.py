"""Independent half-height connectivity and placement audit of the supplied V11 scene."""

import argparse
from pathlib import Path

import numpy as np
from views import WORLDGEN, load, turn


def solid(shapes, palette):
    """Reconstruct the final template, including superseded shapes and half slabs."""
    cells = {}
    for s in shapes:
        a, b, c, d, e, f = s["bounds"]
        assert s["type"] in ("box", "ellipsoid")
        for x in range(a, d + 1):
            for y in range(b, e + 1):
                for z in range(c, f + 1):
                    if (
                        s["type"] == "ellipsoid"
                        and ((2 * x - a - d) / (d - a + 1)) ** 2
                        + ((2 * y - b - e) / (e - b + 1)) ** 2
                        + ((2 * z - c - f) / (f - c + 1)) ** 2
                        > 1 + 1e-10
                    ):
                        continue
                    cells[x, y, z] = palette[s["material"]]
    exact = {
        (x, 2 * (y - 1) + half, z)
        for (x, y, z), v in cells.items()
        for half in range(2)
        if not ("type=bottom" in v and half == 1 or "type=top" in v and half == 0)
    }
    support = [p for p in exact if p[1] == 0]
    # Start from all cells touching grade. Every non-air half cell must be reachable.
    active = support.copy()
    while active:
        x, y, z = pos = active.pop()
        if pos not in exact:
            continue
        exact.remove(pos)
        active.extend(
            [(x - 1, y, z), (x + 1, y, z), (x, y - 1, z), (x, y + 1, z), (x, y, z - 1), (x, y, z + 1)]
        )
    assert not exact, ("floating geometry", list(exact)[:6])
    return [(x, z) for x, y, z in support], [(x, z) for x, y, z in cells]


def check(plan, scene, floor, profiles):
    h = floor.shape[0] // 2
    water = np.array([p["surface"] == "minecraft:water" for p in profiles], bool)[floor]
    obstacles = np.zeros_like(water)
    failures = []
    coverage = {}
    for name, parts in scene["templates"].items():
        bases, points = solid(parts, scene["palette"])
        coverage[name] = []
        for n in range(4):
            x, z = np.array([turn(i, j, n) for i, j in bases], int).T
            u, v = np.array([turn(i, j, n) for i, j in set(points)], int).T
            coverage[name].append((x, z, u, v))
    for inst in scene["instances"]:
        assert inst["y"] == 0 and inst["rotation"] in (0, 90, 180, 270), inst
        x, z, u, v = coverage[inst["template"]][inst["rotation"] // 90]
        ox, oz = inst["x"] + h, inst["z"] + h
        assert np.all((ox + u >= 0) & (ox + u < 2 * h) & (oz + v >= 0) & (oz + v < 2 * h)), inst
        if water[oz + z, ox + x].any():
            failures.append(("water", inst))
        if obstacles[oz + v, ox + u].any():
            failures.append(("overlap", inst))
        obstacles[oz + v, ox + u] = True
    for p in plan["plots"]:
        x, z = p["x"] + h, p["z"] + h
        w, _, d = p["size"]
        assert not obstacles[z - 1 : z + d + 1, x - 1 : x + w + 1].any(), p["id"]
        fx, fz = p["forecourt"]
        fx += h
        fz += h
        assert not water[fz - 1 : fz + 2, fx - 1 : fx + 2].any(), p["id"]
        assert not obstacles[fz - 1 : fz + 2, fx - 1 : fx + 2].any(), p["id"]
    for p in plan["workshops"]:
        x, z = p["x"] + h, p["z"] + h
        w, d = p["width"], p["depth"]
        assert not obstacles[z : z + d, x : x + w].any(), p
    for layer in [obstacles, water]:
        assert not layer[h - 80 : h + 80, h - 80 : h + 80].any()
    print(
        f"Checked {len(coverage)} templates and {len(scene['instances'])} instances, {len(plan['plots'])} machine courts, {len(plan['workshops'])} workshops, {int(obstacles.sum())} prop columns"
    )
    print("Support or projected overlap violations:", len(failures), failures[:8])
    assert not failures


if __name__ == "__main__":
    if not __debug__:
        raise RuntimeError("Geometry checks require assertions enabled")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--worldgen", type=Path, default=WORLDGEN)
    args = parser.parse_args()
    check(*load(args.worldgen))
