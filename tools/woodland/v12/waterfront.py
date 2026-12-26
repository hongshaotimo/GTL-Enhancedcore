"""A continuous waterside walk, lake rooms, planted shelves and warm bridges."""

from math import sin, cos, pi
import numpy as np
from scipy import ndimage as ndi

from estate import HALF, SHOW_LAKES
from grounds import view, state, SWATCH
from architecture import sorted_rect


def pool(land, index, rect):
    """Author the walk first. All coves and shelves stay inside its inner edge."""
    x, z, X, Z = rect
    area = view(land.floor, rect)
    h, w = area.shape
    bank = view(land.garden, rect)
    assert bank.all(), rect
    tall = w < h
    if tall:
        area, bank = area.T, bank.T
    depth, length = area.shape
    v, u = np.ogrid[:depth, :length]
    a, b = np.minimum(u, length - 1 - u), np.minimum(v, depth - 1 - v)

    def point(i, j):
        return (x + j, z + i) if tall else (x + i, z + j)

    def place(key, i, j, n=0):
        land.quays.append((key, *point(i, j), (n if not tall else 3 - n) % 4))

    def fill(mask, material):
        area[np.broadcast_to(mask, area.shape)] = (
            material if isinstance(material, int) else land.profile(material)
        )

    def disc(i, j, r, m):
        fill((u - i) ** 2 + (v - j) ** 2 <= (r + 0.42) ** 2, m)

    def local(i, j, du, dv):
        return (abs(u - i) <= du) & (abs(v - j) <= dv)

    def light(i, j):
        fill(local(i, j, 0, 0), land.stack('slate', 'warm', 'lid'))

    key = index % 4
    center = length // 2
    mid = depth // 2
    show = index in SHOW_LAKES
    end = depth >= 200
    # A rounded colonnade, with a gently scalloped inner shore. The
    # circumferential boardwalk is always at least three blocks clear.
    R = min(46, round(depth * (0.32 if key % 2 else 0.42)))
    edge = np.minimum(np.minimum(a, b), R - np.hypot(np.maximum(0, R - a), np.maximum(0, R - b)))
    bank[edge >= 0] = False
    for k, material in enumerate(('paver', 'white', 'plank', 'plank', 'oak', 'teak', 'slate', 'white')):
        fill(edge >= k, material)
    fill((edge >= 6) & (edge < 7) & ((a + b) % 13 == 0), 'warm')
    width = 5 if depth >= 72 else 3
    shore = edge - 8
    wave = (
        0.46 * np.sin(u * 0.197 + v * 0.088 + index)
        + 0.44 * np.sin(v * 0.207 - u * 0.067 - index)
        + 0.9 * np.cos(u * 0.073 + v * 0.102 + index * 0.6)
    )
    shore = shore - (wave + 0.5).clip(0) * (0.95 if depth < 50 else 1.8)
    # Sand-coloured shallows break to a turquoise shelf and a slate channel.
    for k, bed, color in (
        (0, ('smooth_sandstone',), 0x85C7C4),
        (2, ('water', 'prismarine_bricks'), 0x5AB9B4),
        (5, ('water', 'water', 'prismarine'), 0x3D9FA9),
        (9, ('water',) * 3 + ('dark_prismarine',), 0x287F94),
        (17, ('water',) * 4 + ('dark_prismarine',), 0x246E8A),
    ):
        fill((edge >= 8) & (shore >= k), land.profile('water', below=bed, color=color))
    shelf = (edge >= 8) & (shore < 0)
    fill(shelf, 'moss')
    fill(shelf & (wave > 0.83), 'grass')
    fill(shelf & (wave < 0.22), 'tuff')
    # Perimeter lighting on the dry side with alternating low seating bays.
    bridges = []
    if length >= 132:
        bridges = [
            round(length * t) for t in ((0.31, 0.72) if length >= 355 else (0.34,) if index % 2 else (0.57,))
        ]
    for i in bridges:
        land.crossings.extend(point(i, v0) for v0 in range(3, depth - 3))
        cross = abs(u - i)
        for r, m in ((width, 'white'), (width - 1, 'teak'), (width - 2, 'plank'), (1, 'oak')):
            fill(cross <= r, m)
        # Transverse expansion strips and pairs of light points. The marks
        # at a turn are flush with the deck, including the access to a bay.
        seam = ((v - mid) % 30 == 0) & (b > 9)
        fill(seam & (cross < width), 'teak')
        fill(seam & (cross == width - 2), 'warm')

        def compass(j):
            diamond = abs(v - j) + cross
            for rad, m in ((width - 1, 'white'), (width - 2, 'teak'), (width - 3, 'oak'), (0, 'warm')):
                fill(diamond <= rad, m)

        for s in (-1, 1):
            k = i + width * s
            col = (u == k) & (b >= 6)
            fill(col, land.stack('slate', 'maple', 'rail'))
            fill(col & ((v - mid) % 10 == 0), land.stack('slate', 'wood', 'warm', 'lid'))
            for j in (5, depth - 6):
                light(k, j)
        # A widened, sheltered stopping place on one side, never in the lane.
        if depth > 94:
            compass(mid)
            for s in (-1, 1):
                ii = i + (width + 5) * s
                fill(local(ii, mid, 5, 10), 'white')
                fill(local(i + width * s, mid, 0, 6), 'teak')
                fill(local(ii, mid, 4, 9), 'teak')
                fill(local(ii, mid, 3, 8), 'oak')
                place('shelter' if s < 0 else 'pergola', ii, mid, 1 if s < 0 else 3)
        if depth >= 220:
            # Break the longest uninterrupted bridge spans with an alternating
            # pair of small gardens. Retain a full-width through lane.
            for sign in (-1, 1):
                j = mid + sign * round(depth * 0.258)
                side = sign if (index + bridges.index(i)) % 2 else -sign
                ii = i + side * (width + 26)
                for r, m in (
                    (15, 'white'),
                    (14, 'teak'),
                    (13, 'oak'),
                    (11, 'plank'),
                    (10, 'white'),
                    (9, 'moss'),
                ):
                    disc(ii, j, r, m)
                span = ((u - i) * side >= width) & ((u - ii) * side <= -7)
                for k, m in ((4, 'white'), (3, 'plank'), (2, 'oak')):
                    fill(span & (abs(v - j) <= k), m)
                for s in (-1, 1):
                    for k in (width + 2, width + 9):
                        light(i + side * k, j + 4 * s)
                    place('bench', ii, j + 11 * s, 0 if s < 0 else 2)
                    place('bollard', ii - side * 7, j + 9 * s)
                    place('bed', ii + side * 10, j + 5 * s, 1)
                place('willow' if side > 0 else 'blossom', ii + side, j)
                compass(j)
                fill((cross == width - 1) & (abs(v - j) == 3), 'warm')
                land.rests.append(point(ii - 11 * side, j))
    # Entrance points are picked on both sides of the long axis. A pier
    # always returns to the bank. No benches sit in the access corridor.
    nodes = []
    if show or end or min(depth, length) >= 92:
        if show:
            nodes = [(center, mid, 13)]
        elif end:
            nodes = [(int(length * 0.50), mid, min(36, depth // 5))]
        else:
            gap = [8, *bridges, length - 8]
            i, j = max(zip(gap, gap[1:]), key=lambda p: p[1] - p[0])
            r = min(27, depth // 5, (j - i - 26) // 2)
            if r >= 11:
                nodes = [((i + j) // 2, mid, r)]
    for i, j, r in nodes:
        assert all(abs(i - k) > r + 7 for k in bridges)
        land.islands.append((*point(i, j), r))
        # Offset the planted masses away from the pier to keep an island loop.
        sign = 1 if key in (0, 3) else -1
        land.island_landings.append(point(i, j + (r - 2) * sign))
        U, V = u - i, (v - j) * sign
        radial = np.hypot(U / 1.12, V)
        for delta, m in ((0, 'white'), (-1, 'slate'), (-2, 'plank'), (-4, 'oak'), (-5, 'grass')):
            fill(radial <= r + delta + 0.5, m)
        for q, m in ((4, 'white'), (3, 'teak'), (2, 'plank'), (1, 'oak')):
            fill((abs(U) <= q) & (V >= 0), m)
        for s in (-1, 1):
            rail = (U == 4 * s) & (V > r) & (b > 5)
            fill(rail, land.stack('teak', 'slab'))
            fill(rail & (V % 7 == r % 7), land.stack('slate', 'wood', 'warm', 'lid'))

        def at(name, x0, z0, n=0):
            place(name, i + x0, j + z0 * sign, n if sign > 0 else (2 - n) % 4)

        def spot(x0, z0, r0, m):
            disc(i + x0, j + z0 * sign, r0, m)

        if r >= 22:
            # A garden on either side of a straight lighted timber axis.
            for s in (-1, 1):
                spot(s * (r // 2 + 1), 0, 8, 'moss')
                at('willow' if s < 0 else 'blossom', s * (r // 2 + 1), 0)
                for z0 in (-11, 11):
                    spot(s * (r // 2 + 1), z0, 4, 'moss')
                    at('birch', s * (r // 2 + 1), z0)
                at('bench', s * 7, 12, 1 if s < 0 else 3)
            low = -r // 2
            fill((abs(U) <= 7) & (V >= low - 4) & (V <= 0), 'teak')
            at('pergola', 0, low, 2)
            if end:
                for s in (-1, 1):
                    at('plane', s * 15, -r + 11)
                    at('cherry', s * 9, r - 11)
        elif show:
            feature = {1: 'willow', 8: 'pergola', 23: 'iris', 32: 'blossom'}[index]
            spot(0, -2, 7, 'teak' if feature == 'pergola' else 'slate' if feature == 'iris' else 'moss')
            at(feature, 0, -2, 2)
            for s in (-1, 1):
                at('bench', s * 7, 7, 2)
                at('bollard', s * 5, 10)
        else:
            spot(0, -3, 5, 'moss')
            at(('willow', 'blossom', 'plane', 'laurel')[index % 4], 0, -3)
            for s in (-1, 1):
                at('bench', s * 6, 6, 2)
                if r >= 16:
                    at('birch', s * (r - 5), 0)
                    at('bed', s * 8, 9)
    # Focal points in open water. A low stone-and-flower islet works in a
    # narrow channel, a larger lake has an illuminated sculpture or gallery.
    spans = [0, *bridges, length - 1]
    for part, (start, stop) in enumerate(zip(spans, spans[1:])):
        if stop - start < 41:
            continue
        c = (start + stop) // 2
        if any(abs(c - i) < r + 17 for i, j, r in nodes):
            continue
        spacious = depth >= 72 and stop - start >= 88
        palm = (part + index) % 4
        if spacious and (palm in (0, 2) or (end and not part)):
            r = 11 if depth > 100 else 7
            disc(c, mid, r + 3, 'white')
            disc(c, mid, r + 2, 'jade')
            disc(c, mid, r + 1, 'slate')
            place('lotus' if r > 8 else 'iris', c, mid)
        elif depth > 50 and stop - start >= 62 and palm == 3:
            disc(c, mid, 11, 'white')
            disc(c, mid, 10, 'jade')
            disc(c, mid, 9, 'slate')
            place('cascade', c, mid)
        else:
            r = min(10, depth // 5)
            stone = np.hypot((u - c) / 1.38, v - mid) + wave * 0.85
            for dr, m in ((0, 'tuff'), (-1, 'moss'), (-2, 'grass')):
                fill(stone <= r + dr, m)
            place('willow' if r >= 9 else 'laurel' if r >= 7 else 'rockery', c, mid)
        # Low spaced pin lights ripple out from the centre in a broken ring.
        if spacious:
            for k in range(12):
                t = k * pi / 6
                uu, vv = c + round(17 * cos(t)), mid + round(17 * sin(t))
                mask = local(uu, vv, 0, 0)
                fill(mask, land.profile('water', below=('water',) * 3 + ('sea',), color=0x8ED7CF))
    # Recessed timber bays with a view, not a wall of identical glass shelters.
    for side in (0, 1):
        j = 4 if not side else depth - 5
        for ci, i in enumerate(range(R + 7 + side * 12, length - R - 6, 41)):
            if any(abs(i - m) <= 16 for m in [*bridges, *(ii for ii, jj, rr in nodes)]):
                continue
            k = (ci + side + index) % 4
            if k in (0, 3):
                place('bench', i, j - 2 if not side else j + 2, 2 if not side else 0)
                for s in (-1, 1):
                    light(i + s * 4, j)
            else:
                n = 2 if not side else 0
                s = 1 if not side else -1
                fill(local(i, j + s * 5, 9, 6), 'white')
                fill(local(i, j + s * 5, 8, 5), 'teak')
                fill(local(i, j + s * 5, 7, 4), 'plank')
                place('shelter' if k == 1 else 'pergola', i, j + s * 5, n)
                for q in (-1, 1):
                    light(i + 8 * q, j + 10 * s)
    if depth >= 145:
        # Drifts of low iris and ferns on shallow stone bars. Offset their
        # ends so each opens a window back across the main body of water.
        still = land.surfaces('water')[area]
        safe = ndi.distance_transform_edt(still) > 5
        for bi, i in enumerate(bridges):
            for k, pos in enumerate((0.16, 0.31, 0.415, 0.585, 0.69, 0.84)):
                side = 1 if (bi + index + k) % 2 else -1
                ii = i + side * (width + 17 + (index + k * 13) % 17)
                j = round(depth * pos)
                if not safe[j, ii]:
                    continue
                # Do not replace the marked perimeter of a fountain.
                patch = np.s_[max(0, j - 19) : j + 20, max(0, ii - 13) : ii + 14]
                v0 = v[patch[0], :] - j
                u0 = u[:, patch[1]] - ii + v0 * 0.29 * side
                sway = wave[patch]
                radius = np.hypot(u0 / (4 + k % 3), v0 / (8 + (k + index) % 7)) + 0.2 * sway
                window = area[patch]
                rim = safe[patch] & (radius < 1.13)
                window[rim] = land.profile('tuff')

                def plant(mask, plant):
                    window[mask & rim] = land.stack('moss', plant)

                plant(radius < 0.92, 'feather')
                plant((radius < 0.8) & (sway > 0.45), 'blue_orchid')
                plant((radius < 0.68) & (sway < -0.24), 'daisy')
                plant((radius < 0.47) & (abs(u0) < 2), 'flowers')
                plant((radius < 0.38) & (u0 > 1), 'hedge')
                land.reefs += 1
    # Lily pads, the reflection lights and the planted shallows are applied
    # together with the machine basins after the exact quays are known.
    view(land.water, rect)[:] = land.surfaces('water')[view(land.floor, rect)]


def wetland(land, scene, plan, fields):
    """Build a shallow littoral habitat with open channels between planted drifts."""
    floor = land.floor
    water = land.surfaces('water')[floor]
    still = water & ~scene.used
    basin = np.zeros_like(water)
    for p in plan['plots']:
        if p['elevation']:
            x, z = p['x'], p['z']
            view(basin, (x, z, x + p['size'][0] - 1, z + p['size'][2] - 1))[:] = True
    # Within the shadow of a suspended installation only the low water garden
    # is used. No tall street tree or scene instance enters a machine frame.
    dist = ndi.distance_transform_edt(water).astype('f')
    ripple, petal, coast = fields(8), fields(4), fields(23)
    rng = np.random.default_rng(9240)
    fleck = rng.random(floor.shape, dtype='f')
    edge = 0.6 * ripple + 0.4 * coast + 0.14 * petal
    stone = still & (edge > 0.898) & (dist >= 1.5) & (dist < 9)
    stone |= still & basin & (edge > 0.89) & (dist < 26)
    # A solitary pillar of fill is very visible from a bridge. Keep shoals
    # with a stable base and step the surrounding bed up to the bank.
    stone = ndi.binary_opening(stone, structure=np.ones((2, 2), bool))
    floor[stone] = land.profile('tuff')
    mound = stone & (edge > 0.93)
    floor[mound] = land.profile('moss')
    floor[stone & ~mound & (fleck < 0.36)] = land.stack('tuff', 'slab')
    floor[mound & (fleck < 0.36)] = land.stack('moss', 'hedge')
    floor[mound & (fleck < 0.22)] = land.stack('moss', 'flowers')
    floor[mound & (fleck > 0.8)] = land.stack('moss', 'snow')
    still &= ~stone
    # The exposed water at y=0 stays a source. Planted and lit lake beds
    # terminate in a solid block. Adjacent air columns cannot drain the lake.
    dist = ndi.distance_transform_edt(water & ~stone).astype('f')
    # Lower shelves are progressively wider. Preserve hand-placed light
    # rings and the dark, shallow mirrors in the individual forecourts.
    orig = np.array([len(p['below']) for p in land.profiles], np.uint8)[floor]
    luminous = np.array([state('sea') in p['below'] for p in land.profiles])[floor]
    channel = still & ~basin & ~luminous & (orig > 2)
    for k, reach, bed_material, color in (
        (4, 8, 'dark_prismarine', 0x287F94),
        (3, 5, 'prismarine', 0x3D9FA9),
        (2, 2.55, 'prismarine_bricks', 0x5AB9B4),
        (1, 1, 'smooth_sandstone', 0x85C7C4),
    ):
        slope = channel & (dist <= reach) & (orig > k)
        floor[slope] = land.profile('water', below=('water',) * (k - 1) + (bed_material,), color=color)
    bank = still & (dist <= 7)
    bed = bank & (petal > 0.48) & (fleck < 0.45)
    lily = still & (dist <= 3 + 9 * coast) & (petal + 0.45 * ripple > 0.945) & (fleck < 0.47)
    z, x = np.ogrid[: floor.shape[0], : floor.shape[1]]
    lily &= ~luminous
    pin = (
        still
        & ~lily
        & (
            ((dist < 1.1) & ((x + z) % 13 == 0))
            | ((dist >= 6) & (x % 24 == 0) & ((z + x // 24 * 12) % 24 == 0))
        )
    )
    # Preserve the local depth, including the ring of lights at a fountain.
    # A near-surface light on a column of fill looks like a post underwater.
    layers = np.array([len(p['below']) for p in land.profiles], np.uint8)[floor]
    # In deeper channels the changing stone is visible through the surface
    # in calm light. Keep pre-existing submerged spotlights at their depth.
    varied = still & (layers == 5) & ~pin & ~lily
    floor[varied & (coast > 0.55)] = land.profile(
        'water', below=('water',) * 4 + ('prismarine',), color=0x296E87
    )
    floor[varied & (coast > 0.67) & (ripple > 0.38)] = land.profile(
        'water', below=('water',) * 4 + ('prismarine_bricks',), color=0x357F94
    )
    bed &= (layers >= 2) & ~lily & ~pin & ~luminous
    for depth in range(1, 6):
        same = layers == depth
        floor[pin & same] = land.profile('water', below=('water',) * (depth - 1) + ('sea',), color=0x78B9B8)
        floor[lily & same] = land.profile(
            'water',
            below=('water',) * (depth - 1) + ('prismarine',),
            above=('lily_pad',),
            color=SWATCH['lily_pad'],
        )
        if depth > 1:
            for sample, plant, color in (
                (fleck >= 0.045, 'seagrass', 0x478F8C),
                (fleck < 0.045, 'sea_pickle[pickles=3,waterlogged=true]', 0x71BCAE),
            ):
                floor[bed & same & sample] = land.profile(
                    'water', below=('water',) * (depth - 2) + (plant, 'prismarine_bricks'), color=color
                )
    # The dry side of the shore receives pockets of stone, iris and fern.
    land.water[:] = land.surfaces('water')[floor]
    return dict(
        lilies=int(lily.sum()),
        shallowPlanting=int((bed & ~pin & ~lily).sum()),
        stoneShoals=int(stone.sum()),
        underlitWater=int(pin.sum()),
    )


def links(land, s, plan):
    """Continue the boardwalks to the nearest public streets. Keep the short
    sides of small lakes open and provide repeated entrances along long banks.
    """
    from architecture import Frame

    paths = []
    for index, (x, z, X, Z) in enumerate(plan['basins']):
        count = 0
        for n in range(4):
            # A north-facing reference frame with local z=0 at the edge.
            length = (X - x if n % 2 == 0 else Z - z) + 1
            depth = (Z - z if n % 2 == 0 else X - x) + 1
            cx, cz = ((x + X) // 2, (z + Z) // 2)
            ox, oz = ((cx, z), (X, cz), (cx, Z), (x, cz))[n]
            f = Frame(s, ox, oz, n, s.bounds)
            radius = min(46, round(min(length, depth) * (0.32 if index % 4 % 2 else 0.42)))
            span = max(0, length // 2 - radius - 4)
            stops = max(1, (span * 2 + 36) // 80)
            for slot in range(stops):
                ideal = round((slot * 2 + 1 - stops) * span / stops)
                found = False
                for offset in (0, -5, 5, -11, 11, -18, 18, -28, 28):
                    i = ideal + offset
                    if abs(i) > max(2, span):
                        continue

                    def strip(layer, start, end, r=2):
                        return view(layer, sorted_rect(f.at(i - r, start), f.at(i + r, end)))

                    if strip(s.used, 0, 3).any() or strip(land.water, 0, 3).any():
                        continue
                    for d in range(1, 220):
                        px, pz = f.at(i, -d)
                        if max(abs(px), abs(pz)) >= HALF - 3:
                            break
                        if strip(s.used, -d, -d).any() or strip(s.reserve, -d, -d).any():
                            break
                        if strip(land.roads, -d, -d).all():
                            f.rect('paver', i - 2, 1 - d, i + 2, 1)
                            f.rect('tile', i - 1, 1 - d, i + 1, 1)
                            for sign in (-1, 1):
                                f.rect('warm', i + 2 * sign, 0)
                                if d > 4:
                                    f.rect('warm', i + 2 * sign, 2 - d)
                            strip(s.access, 1 - d, 2)[:] = True
                            strip(land.garden, 1 - d, 2)[:] = False
                            paths.append((index, *f.at(i, 1)))
                            count += 1
                            found = True
                            break
                        if not strip(land.garden, -d, -d).all():
                            break
                    if found:
                        break
        if count == 0:
            raise ValueError(f'Basin {index} has no public entrance')
    return paths
