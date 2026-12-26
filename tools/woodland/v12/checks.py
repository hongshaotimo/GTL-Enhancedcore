"""Validate the finished planting, walking surfaces and water features."""

from collections import Counter
import numpy as np
from scipy import ndimage as ndi

from estate import HALF
from grounds import view, state
from architecture import turn
from botany import TREES


def cells(parts, palette):
    # Expand only the small kit, not a 3D volume the size of the park.
    occupied = {}
    for part in parts:
        x, y, z, X, Y, Z = part['bounds']
        assert part['type'] in ('box', 'ellipsoid')
        for i in range(x, X + 1):
            for j in range(y, Y + 1):
                for k in range(z, Z + 1):
                    if part['type'] == 'ellipsoid':
                        if ((2 * i - x - X) / (X - x + 1)) ** 2 + ((2 * j - y - Y) / (Y - y + 1)) ** 2 + (
                            (2 * k - z - Z) / (Z - z + 1)
                        ) ** 2 > 1 + 1e-10:
                            continue
                    occupied[i, j, k] = palette[part['material']]
    return occupied


def skywalk(blocks):
    """Trace both flights and the elevated crossing at half-block resolution."""
    for s in (-1, 1):
        path = [(20, -7 + j, j + 1) for j in range(14)]
        path.extend((20, z, 14) for z in (7, 8))
        path.extend((x, 8, 14) for x in range(21, 25))
        path.append((24, 7, 14))
        path.extend((24, 6 - j, j + 15) for j in range(14))
        path.extend((24, z, 28) for z in (-8, -9))
        path.extend((x, -9, 28) for x in range(23, 15, -1))
        path.extend((16, z, 28) for z in range(-8, 1))
        path.extend((x, 0, 28) for x in range(15, -1, -1))
        for x, z, h in path:
            assert (s * x, h - 1, z) in blocks, ('missing step', s * x, h, z)
            assert all((s * x, h + k, z) not in blocks for k in range(4)), ('stair clearance', s * x, h, z)


def features(scene, land):
    # Verify supporting faces down to the bottom of each instance. Test the
    # final occupancy after overlaps within each template, including slabs.
    groups = {}
    for name, parts in scene['templates'].items():
        voxels = cells(parts, scene['palette'])

        def halves(material):
            if 'type=bottom' in material:
                return (0,)
            if 'type=top' in material:
                return (1,)
            return (0, 1)

        occupied = {(x, 2 * (y - 1) + half, z) for (x, y, z), m in voxels.items() for half in halves(m)}
        if name == 'concourse':
            skywalk(occupied)
        stack = [p for p in occupied if p[1] == 0]
        assert stack, ('no ground contact', name)
        while stack:
            point = stack.pop()
            if point not in occupied:
                continue
            occupied.remove(point)
            x, y, z = point
            stack.extend(
                ((x - 1, y, z), (x + 1, y, z), (x, y, z - 1), (x, y, z + 1), (x, y + 1, z), (x, y - 1, z))
            )
        assert not occupied, ('unsupported half-block', name, min(occupied))
        # No exposed source faces. Every falling stream ends in the basin.
        for (x, y, z), material in voxels.items():
            if material == 'minecraft:water':
                for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
                    assert (x + dx, y - (dx == dz == 0), z + dz) in voxels, ('open source', name, x, y, z)
            if material == 'minecraft:water[level=8]':
                assert voxels.get((x, y - 1, z), '').startswith('minecraft:water'), (
                    'dry fall',
                    name,
                    x,
                    y,
                    z,
                )
        ground = {(x, z) for x, y, z in voxels if y <= 1}
        groups[name] = [np.array([turn(x, z, n) for x, z in ground], int).T for n in range(4)]
    above = np.array([bool(p['above']) for p in land.profiles])[land.floor]
    for obj in scene['instances']:
        a, b = obj['x'] + HALF, obj['z'] + HALF
        x, z = groups[obj['template']][obj['rotation'] // 90]
        assert not land.water[b + z, a + x].any(), ('unfounded', obj)
        assert not above[b + z, a + x].any(), ('covered roots', obj)


def landscape(plan, land, scene):
    features(scene, land)
    # Conservatively exclude all occupied columns even when shade begins
    # above eye level. An explicit access must connect every lake to the hub.
    free = np.array([p['surface'] != 'minecraft:water' and not p['above'] for p in land.profiles])[land.floor]
    for p in plan['plots']:
        x, z = p['x'], p['z']
        view(free, (x - 1, z - 1, x + p['size'][0], z + p['size'][2]))[:] = False
    free[HALF, HALF] = False
    cnt = Counter()
    obstacles = np.zeros_like(free)
    for obj in scene['instances']:
        for part in scene['templates'][obj['template']]:
            x, y, z, X, Y, Z = part['bounds']
            n = obj['rotation'] // 90
            a, b = turn(x, z, n)
            c, d = turn(X, Z, n)
            ox, oz = obj['x'], obj['z']
            rect = ox + min(a, c), oz + min(b, d), ox + max(a, c), oz + max(b, d)
            if y <= 2:
                view(free, rect)[:] = False
            if Y > 1:
                view(obstacles, rect)[:] = True
        cnt[obj['template']] += 1
    # A successful route should not require a shortcut across a lawn.
    lawn = {state(k) for k in ('grass', 'moss', 'rooted_dirt', 'tuff')}
    free &= np.array([p['surface'] not in lawn for p in land.profiles])[land.floor]
    labels, _ = ndi.label(free)
    target = labels[HALF + 3, HALF]
    assert target
    for i, x, z in land.lake_paths:
        assert labels[z + HALF, x + HALF] == target, ('unreachable waterfront', i, x, z)
    for x, z in land.overlooks:
        assert (view(labels, (x - 1, z - 1, x + 1, z + 1)) == target).all(), ('disconnected overlook', x, z)
    for x, z in [*land.island_landings, *land.crossings, *land.rests, *land.squares, *land.seating]:
        assert labels[z + HALF, x + HALF] == target, ('disconnected pier', x, z)
    assert len(land.terraces) == len(plan['workshops'])
    for rect in land.terraces:
        assert (view(labels, rect) == target).all(), ('blocked rear entrance', rect)
    heights = np.array([len(p['above']) for p in land.profiles], np.uint8)[land.floor]
    obstacles |= heights > 1
    for mid, rect, tier in land.facades:
        assert not view(obstacles, rect).any(), ('screened face', mid, rect, tier)
    pref = np.array([state('lily_pad') in p['above'] for p in land.profiles])[land.floor]
    for i, box in enumerate(plan['basins']):
        assert view(land.water, box).any() and view(pref, box).any(), ('bare lake', i)
    for p in plan['plots']:
        x, z = p['x'], p['z']
        h = view(heights, (x - 1, z - 1, x + p['size'][0], z + p['size'][2]))
        assert h.max() <= p['elevation'], p['id']
        if not p['elevation']:
            pad = view(land.water, (x, z, x + p['size'][0] - 1, z + p['size'][2] - 1))
            assert not pad.any(), ('water under a foundation', p['id'])
    for district in plan['districts']:
        assert view(heights, district['bounds']).any(), district['id']
    assert all(cnt[key] for key in TREES)
    return dict(
        seatingBays=len(land.seating),
        openViews=len(land.facades),
        openLargeViews=sum(t == 2 for _, _, t in land.facades),
        bridgeGardens=len(land.rests),
        waterGardens=land.reefs,
        overlooks=len(land.overlooks),
        workshopPromenades=len(land.terraces),
        islandLandings=len(land.island_landings),
        bridgeCenterline=len(land.crossings),
        skywalks=cnt['concourse'],
        fountains=sum(cnt[k] for k in ('spring', 'iris', 'cascade', 'lotus')),
    )


def references(scene):
    """Match CampusScene's 16x16 spatial index budget, also for rotated crowns."""
    from courts import gallery

    total = 0
    for shape in gallery():
        a, _, b, c, _, d = shape['bounds']
        total += (c // 16 - a // 16 + 1) * (d // 16 - b // 16 + 1)
    for obj in scene.instances:
        x, z = obj['x'], obj['z']
        for part in scene.parts[obj['template']]:
            a, _, b, c, _, d = part['bounds']
            for _ in range(obj['rotation'] // 90):
                a, b, c, d = -d, a, -b, c
            total += ((x + c) // 16 - (x + a) // 16 + 1) * ((z + d) // 16 - (z + b) // 16 + 1)
    return total
