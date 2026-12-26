"""Street alignments, pocket squares, groups of trees and living ground cover."""

import numpy as np
from scipy import ndimage as ndi
from architecture import turn, Frame, sorted_rect
from estate import HALF, RING
from grounds import view
from botany import TREES

# A sector has a dominant spring flower and canopy. Secondary species are
# repeated in groups along an entire street, not shuffled at each block.
AVENUES = ('cherry', 'maple', 'poplar', 'elm')
FLOWERS = ('pink_tulip', 'orange_tulip', 'allium', 'cornflower')
GROVES = (
    ('laurel', 'elm', 'plane', 'grove_oak', 'birch', 'blossom'),
    ('copper_beech', 'grove_oak', 'maple', 'plane', 'poplar', 'birch'),
    ('cedar', 'fir', 'firlet', 'copper_beech', 'poplar', 'birch'),
    ('birch', 'poplar', 'elm', 'plane', 'copper_beech', 'cherry'),
)


def sector(x, z):
    if abs(x) > abs(z):
        return 1 if x < 0 else 3
    return 0 if z >= 0 else 2


def soil(land):
    return (land.floor == land.profile('grass')) | (land.floor == land.profile('moss'))


def try_place(s, key, x, z, n=0, *, overhang=False):
    r = s.envelopes[key]
    a, b = turn(*r[:2], n)
    c, d = turn(*r[2:], n)
    x0, x1 = x + min(a, c), x + max(a, c)
    z0, z1 = z + min(b, d), z + max(b, d)
    if min(x0, z0) < -HALF or max(x1, z1) >= HALF:
        return False
    rect = x0, z0, x1, z1
    if s.view(s.used, rect).any() or s.view(s.reserve, rect).any() or s.view(s.access, rect).any():
        return False
    if overhang:
        if not s.free[z + HALF, x + HALF]:
            return False
    elif not s.view(s.free, rect).all():
        return False
    return s.full.put(key, x, z, n)


def squares(s):
    """Open timber walks among the broadest planted strips, linked on two sides."""
    land = s.land
    spots = land.garden & soil(land) & ~(s.used | s.quiet | s.reserve | s.access)
    spots[[0, -1], :] = False
    spots[:, [0, -1]] = False
    depth = ndi.distance_transform_edt(spots)
    nodes = ndi.maximum_filter(depth, size=87)
    labels, _ = ndi.label((depth >= 28) & (depth == nodes), np.ones((3, 3)))
    count = 0
    for zs, xs in ndi.find_objects(labels):
        x, z = (xs.start + xs.stop) // 2 - HALF, (zs.start + zs.stop) // 2 - HALF
        if not view(spots, (x - 15, z - 15, x + 15, z + 15)).all():
            continue
        # Trace to the nearest paved edge, avoiding other courts and water.
        ways = []
        for n in range(4):
            a = Frame(s, x, z, n, s.bounds)
            for i in range(17, 100):
                px, pz = a.at(0, -i)
                if max(abs(px), abs(pz)) >= HALF - 3:
                    break
                strip = a.area(-2, -i, 2, -i)
                if land.roads[pz + HALF, px + HALF]:
                    ways.append((i, n))
                    break
                if not (strip == land.profile('grass')).all():
                    break
        if not ways:
            continue
        for distance, n in sorted(ways)[:2]:
            a = Frame(s, x, z, n, s.bounds)
            a.rect('paver', -2, 1 - distance, 2, -12)
            a.rect('tile', -1, 1 - distance, 1, -12)
            for i in range(19, distance - 2, 7):
                a.rect('warm', -2, -i)
                a.rect('warm', 2, -i)
        a = Frame(s, x, z, min(ways)[1], s.bounds)
        kind = (x // 57 + z // 39) % 5
        for r, m in ((15, 'paver'), (14, 'white'), (13, 'teak'), (10, 'white')):
            a.disc(m, 0, 0, r)
        if kind == 0:
            a.disc('slate', 0, 0, 8)
            a.disc('jade', 0, 0, 6)
            a.put('spring', 0, 0)
        elif kind == 1:
            a.rect('teak', -9, -5, 9, 5, 3)
            a.put('pergola', 0, 0)
        else:
            a.disc('grass', 0, 0, 9)
            a.disc('moss', 0, 0, 6)
            a.put(('plane', 'blossom', 'grove_oak', 'laurel')[count % 4], 0, 0, count)
        land.squares.append(a.at(0, -12))
        for k in range(4):
            dx, dz = turn(7, 7, k)
            a.put('bollard', dx, dz)
        for i in (-1, 1):
            a.put('bench', (10 if kind == 1 else 8) * i, 0, 1 if i < 0 else 3)
            a.put('bed', 0, 8 * i)
        count += 1
        view(spots, (x - 16, z - 16, x + 16, z + 16))[:] = False
    return count


def streets(s):
    """Walk both real edges of every road. The setback varies along a block."""
    land = s.land
    h = s.half
    s.free = soil(land) & ~(land.roads | s.reserve | s.quiet | s.access)
    # No low foliage on asphalt, crossings, pavement, terraces or forecourts.
    # Narrow crowns are allowed to shade the outer edge of a sidewalk.
    for n in range(4):
        dx, dz = turn(0, 1, n)
        a = s.free[1 + dz : 2 * h - 1 + dz, 1 + dx : 2 * h - 1 + dx]
        rows, cols = np.nonzero(a & land.roads[1:-1, 1:-1])
        for z, x in zip(rows, cols):
            x, z = int(x) + 1 - h, int(z) + 1 - h
            along = x if not n % 2 else z
            at = along % 32
            if at not in (0, 8, 16, 24):
                continue

            def put(key, d, n=n, overhang=False):
                return try_place(s, key, x + d * dx, z + d * dz, n, overhang=overhang)

            near = max(abs(x), abs(z)) < 335 and min(abs(x), abs(z)) > 124
            if at == 0:
                if not put('avenue', 4) and not put('blade', 1):
                    put('bollard', 1)
                continue
            if at == 16:
                if along % 96 == 16 and put('bench', 1):
                    front = Frame(s, x, z, n, s.bounds)
                    front.rect('teak', -2, 1, 2, 2)
                continue
            area = sector(x, z)
            if near and at == 24:
                continue
            # Avoid endless pink corridors. Blossoms mark whole sections,
            # alternating with a green backdrop every four street bays.
            key = AVENUES[area] if (along // 128 + area) % 3 == 0 else ('elm', 'linden', 'elm', 'maple')[area]
            r = TREES[key][0]
            if not put(key, r + 1, n + (along // 32) % 4):
                if not put('birch' if area == 3 else 'hornbeam', 2, n, True):
                    put('hornbeam', 1, n, True)
    # The slim planted strip in the centre of the four main boulevards is
    # interrupted at each crossing, with frequent level gaps between beds.
    for n in range(4):
        # A continuous clipped double border around each 17 m parterre with
        # two warm ends, groups of flowers and a small flowering shade tree.
        for k in range(158, RING - 10, 28):
            f = Frame(s, *turn(0, k, n), n, s.bounds)
            core = f.area(-1, -9, 1, 9)
            if not np.isin(core, [land.profile(v) for v in ('moss', 'jade', 'sea')]).all():
                continue
            rect = sorted_rect(f.at(-1, -9), f.at(1, 9))
            if view(s.access, rect).any() or view(s.used, rect).any():
                continue
            for u in range(-9, 10):
                for x in (-1, 1):
                    if abs(u) >= 8:
                        f.area(x, u, x, u)[:] = land.stack('slate', 'slab')
                    elif abs(u) < 2:
                        f.area(x, u, x, u)[:] = land.stack('moss', 'hedge')
                    else:
                        f.area(x, u, x, u)[:] = land.stack('moss', FLOWERS[n] if abs(u) < 6 else 'daisy')
                f.area(0, u, 0, u)[:] = land.stack('moss', 'flowers' if abs(u) in (5, 6) else 'hedge')
                if abs(u) == 9:
                    f.area(0, u, 0, u)[:] = land.stack('slate', 'warm', 'lid')
            key = ('cherry', 'maple', 'poplar', 'elm')[n] if k % 56 == 46 else 'linden'
            if not view(s.used, sorted_rect(f.at(-4, -4), f.at(4, 4))).any():
                f.rect('rooted_dirt', 0, 0)
                f.put(key, 0, 0, n)


def woodlots(s, field):
    # Soft-edged belts, never a uniform grid or a ring around each machine.
    rng = np.random.default_rng(8675309)
    room = ndi.distance_transform_edt(s.free & ~s.used)
    grove = field(41)
    clump = field(16)
    large = 0.64 * grove + 0.36 * clump
    shore = ndi.distance_transform_edt(~s.land.water)
    # Coarse canopy first. The second pass tucks slender birches and young
    # evergreens into connected groups, leaving lawns between the groups.
    for spacing, threshold in ((14, 0.50), (9, 0.68)):
        for j in range(-HALF + 7, HALF - 6, spacing):
            for i in range(-HALF + 7, HALF - 6, spacing):
                x, z = i + int(rng.integers(-2, 3)), j + int(rng.integers(-2, 3))
                a, b = z + HALF, x + HALF
                band = large[a, b]
                near = max(abs(x), abs(z)) < 340
                if near and (spacing == 9 or room[a, b] < 7 or band < 0.57):
                    continue
                if room[a, b] < 3 or band < threshold or s.used[a, b]:
                    continue
                if spacing == 14 and room[a, b] < 5:
                    continue
                side = sector(x, z)
                mix = GROVES[side]
                n = (a * 37 + b * 101) % 4
                if spacing == 14:
                    if side == 2 and band > 0.47:
                        species = ('cedar', 'fir', 'fir', 'copper_beech')[n]
                    elif shore[a, b] < 19 and room[a, b] > 7 and n == 2:
                        species = 'willow'
                    else:
                        species = mix[int((clump[a, b] * 4.4 + n * 0.47)) % len(mix)]
                    if near:
                        species = ('azalea', 'cherry', 'linden')[n % 3]
                    if try_place(s, species, x, z, n):
                        continue
                    try_place(s, 'firlet' if side == 2 else 'linden', x, z, n)
                elif band > 0.76:
                    try_place(s, 'cypress' if side == 2 else 'birch', x, z, n)
                elif n % 2 == 0:
                    try_place(s, 'hornbeam' if side in (0, 1) else 'birch', x, z, n)
    # Small knolls are focal points at breaks in the tree belt.
    for j in range(-HALF + 8, HALF - 8, 19):
        for i in range(-HALF + 8, HALF - 8, 19):
            x, z = i + int(rng.integers(-6, 7)), j + int(rng.integers(-6, 7))
            a, b = z + HALF, x + HALF
            if room[a, b] < 3 or large[a, b] < 0.49 or shore[a, b] < 9:
                continue
            try_place(s, 'rockery' if shore[a, b] < 23 else 'boxwood', x, z, (a + b) % 4)


def understorey(s, field):
    """Compose each planted column once. Nothing relies on later random ticks."""
    land = s.land
    floor = land.floor
    leaf = np.zeros_like(floor, bool)
    stem = np.zeros_like(floor, bool)
    cherry = np.zeros_like(floor, bool)
    for obj in s.instances:
        key = obj['template']
        if key not in TREES:
            continue
        r = TREES[key][0]
        x, z = obj['x'], obj['z']
        # A canopy may shade a sidewalk, a stem may not.
        box = x - r, z - r, x + r, z + r
        view(leaf, box)[:] = True
        if key in ('cherry', 'blossom'):
            view(cherry, box)[:] = True
        view(stem, (x, z, x, z))[:] = True
        if r >= 5:
            for u, v in ((0, 1), (-1, 0)) if key != 'willow' else ((1, 0), (0, -1)):
                dx, dz = turn(u, v, obj['rotation'] // 90)
                view(stem, (x + dx, z + dz, x + dx, z + dz))[:] = True
    green = soil(land)
    free = green & ~(s.reserve | s.access | land.roads | stem) & (~s.used | leaf)
    road = ndi.distance_transform_edt(~land.roads).astype('f')
    water = ndi.distance_transform_edt(~land.water).astype('f')
    tree = ndi.distance_transform_edt(~stem).astype('f')
    # Calm low lawns are the default. A broad drift of long grass echoes
    # the woodland margin instead of scattering the same weed everywhere.
    z, x = np.ogrid[-HALF:HALF, -HALF:HALF]
    region = np.where(abs(x) > abs(z), np.where(x < 0, 1, 3), np.where(z >= 0, 0, 2))
    m, n, q = field(24), field(9), field(4)
    rng = np.random.default_rng(123455)
    spread = rng.random(floor.shape, dtype='f')
    pick = rng.random(floor.shape, dtype='f')
    shade = (tree < 4.2) & (road > 2)
    bank = water < 6
    ribbon = free & (road >= 1) & (road <= 3)
    hedge = ribbon & (road == 2) & (m > 0.22) & (tree > 1.5)
    fall = 0.5 * m + 0.34 * n + 0.16 * q
    wild = free & ~ribbon
    forest = wild & shade
    petal = wild & cherry & (tree < 5.1) & (pick < 0.42)
    # Slight topographic variation in the woodland interior. Low banks
    # soften the flat plane without ever lifting a pillar or a trunk.
    hill = wild & ~s.quiet & (road > 8) & (tree > 2.4) & (water > 11) & (fall > 0.712) & ~leaf
    high = hill & (fall > 0.79)
    # Ground grass can turn to dirt under deep shade. Moss is used for
    # the shaded beds, flower planters, and all clipped hedges.
    floor[forest | hill | hedge] = land.profile('moss')
    floor[stem & green] = land.profile('rooted_dirt')

    def put(mask, *above, base='moss'):
        floor[mask] = land.stack(base, *above)

    # Transitions between quiet lawn, meadow turf and dense woodland.
    tufts = wild & ~hill & (spread < 0.05 + 0.31 * n + 0.29 * shade + 0.18 * bank)
    put(tufts, 'grass_plant', base='grass')
    put(tufts & shade, 'feather')
    put(tufts & bank & (pick < 0.4), 'feather')
    put(
        tufts & ~s.quiet & ~leaf & ~shade & ~bank & (pick < 0.12) & (n > 0.53),
        'tall_grass[half=lower]',
        'tall_grass[half=upper]',
        base='grass',
    )
    put(
        tufts & shade & ~bank & ~s.quiet & (pick < 0.095) & (tree > 2.5) & ~leaf,
        'large_fern[half=lower]',
        'large_fern[half=upper]',
    )
    put(wild & (m > 0.62) & (q > 0.53) & (n > 0.55) & ~hill, 'moss_carpet')
    put(hill, 'moss')
    put(hill & (spread < 0.31), 'moss', 'grass_plant')
    put(high, 'moss', 'moss')
    put(high & (pick < 0.45), 'moss', 'moss', 'feather')
    # Rounded masses of persistent shrub foliage are set against loose
    # ferns and small white flowers. They are kept below the tree boughs.
    shrub = wild & ~s.quiet & ~hill & (tree > 1.3) & ((q + 0.42 * n > 1.02) | ((q > 0.59) & bank))
    put(shrub, 'hedge')
    put(shrub & (pick < 0.32), 'flowers')
    put(shrub & ~leaf & ~bank & (q > 0.86), 'hedge', 'hedge')
    put(shrub & ~leaf & ~bank & (q > 0.93), 'hedge', 'flowers')
    put(shrub & (q < 0.63) & (pick > 0.6), 'seedling')
    put(shrub & (q < 0.63) & (pick < 0.22), 'bud')
    flowers = (
        wild & ~hill & ~shrub & (tree > 1.1) & (spread < 0.64) & ((n + 0.44 * q > 0.93) | ((n > 0.52) & bank))
    )
    for i, kind in enumerate(FLOWERS):
        patch = flowers & (region == i)
        put(patch, kind)
        put(patch & (pick > 0.74), ('white_tulip', 'dandelion', 'azure_bluet', 'blue_orchid')[i])
    put(flowers & (pick < 0.23), 'daisy')
    put(flowers & forest & (pick < 0.53), 'snow')
    put(flowers & bank & (pick > 0.36), 'blue_orchid')
    put(
        flowers & ~s.quiet & ~leaf & ~bank & (road > 5) & (n > 0.8) & (pick > 0.88),
        'lilac[half=lower]',
        'lilac[half=upper]',
    )
    put(petal, 'pink_petals[flower_amount=3]')
    # Parallel ribbons of dark clipped foliage, seasonal flowers and
    # groundcover. Staggered gaps leave room to step away from the path.
    put(hedge, 'hedge')
    put(hedge & (q > 0.61), 'flowers')
    flower_row = ribbon & (road < 1.8) & (tree > 1) & (m > 0.21) & (pick < 0.83)
    for i, kind in enumerate(FLOWERS):
        put(flower_row & (region == i), kind)
    put(flower_row & (n < 0.38), 'white_tulip')
    put(flower_row & (pick < 0.1), 'azure_bluet')
    back_row = ribbon & (road > 2) & (spread < 0.57)
    put(back_row, 'grass_plant', base='grass')
    put(back_row & shade, 'feather')
    put(back_row & (n > 0.55), 'daisy')
    return dict(
        greenArea=int(green.sum()),
        canopyReservations=int(leaf.sum()),
        plantedGround=int((free & ~soil(land)).sum()),
        hedgeLength=int(hedge.sum()),
        flowerBorder=int(flower_row.sum()),
        woodlandBanks=int(hill.sum()),
    )
