"""Architecture on the fixed machine plan. All dimensions are inclusive."""

from math import cos, sin, pi
import numpy as np
from architecture import Scene, Frame, ACCENT, FACES, sorted_rect, turn, pad, dock
from grounds import SWATCH, state
from botany import MATS
from fittings import build_kit


class Park(Scene):
    def __init__(self, land, plan):
        self.land = land
        self.half = len(land.floor) // 2
        self.used = np.zeros_like(land.floor, bool)
        self.profiles = {}
        self.parts = build_kit()
        self.instances = []
        self.envelopes = {}
        self.bounds = plan['bounds']
        self.full = Frame(self, 0, 0, 0, self.bounds)
        for name, shapes in self.parts.items():
            boxes = [s['bounds'] for s in shapes]
            self.envelopes[name] = tuple(
                fn(b[i] for b in boxes) for fn, i in ((min, 0), (min, 2), (max, 3), (max, 5))
            )
        # A build envelope remains independent of the ground pattern, even
        # for levitating hosts. The first free column outside it is a path.
        self.reserve = np.zeros_like(land.floor, bool)
        self.quiet = np.zeros_like(land.floor, bool)
        land.overlooks = []
        land.facades = []
        for p in plan['plots']:
            x, z = p['x'], p['z']
            self.view(self.reserve, (x - 2, z - 2, x + p['size'][0] + 1, z + p['size'][2] + 1))[:] = True
        for p in plan['workshops']:
            x, z = p['x'], p['z']
            self.view(self.reserve, (x - 1, z - 1, x + p['width'], z + p['depth']))[:] = True
            self.view(self.quiet, (x - 14, z - 14, x + p['width'] + 13, z + p['depth'] + 13))[:] = True
        self.view(self.reserve, plan['aeBounds'])[:] = True

    def encode(self):
        names = sorted({i['template'] for i in self.instances})
        parts = {k: self.parts[k] for k in names}
        keys = {s['material'] for pieces in parts.values() for s in pieces}
        palette = {key: state(MATS[key]) for key in sorted(keys)}
        # Above-grade column states and scene shapes share the atlas swatches.
        existing = set(palette.values())
        for p in self.land.profiles:
            for v in p['above']:
                if v not in existing:
                    palette['plant_' + str(len(existing))] = v
                    existing.add(v)

        def swatch(v):
            return SWATCH[v.split(':')[1].split('[')[0]]

        palette.update(tray=state('white'), cable=state('slate'), air=state('air'), strip=state('sea'))
        return dict(
            palette=palette,
            templates=parts,
            instances=self.instances,
            shapes=gallery(),
            previewColors={k: swatch(v) for k, v in palette.items()},
        )


def gallery():
    """Keep the 160 m square's entire service void, supports and light rails."""
    shapes = []

    def box(name, *bounds):
        shapes.append(dict(type='box', material=name, bounds=list(bounds)))

    box('tray', -80, -8, -80, 79, -1, 79)
    box('air', -78, -7, -78, 77, -2, 77)
    for k in range(-72, 74, 12):
        box('cable', k, -8, -78, k, -8, 77)
        box('cable', -78, -8, k, 77, -8, k)
        box('strip', k, -1, -78, k, -1, 77)
        if abs(k) > 12:
            for z in (-36, 36):
                box('tray', k, -7, z, k, -2, z)
    return shapes


def rose(a):
    """A four-leaf compass in the plaza paving, flush even over the gallery."""
    a.rect('paver', -103, -103, 103, 103)
    a.rect('tile', -102, -102, 102, 102, 5)
    a.rect('slate', -81, -81, 81, 81, 3)
    a.rect('white', -80, -80, 80, 80)
    for n in range(4):
        f = Frame(a.s, 0, 0, n, a.bounds)
        # Four flush panels with a planting-coloured inlay and brass studs.
        f.rect('alloy', 14, 14, 77, 77, 6)
        f.rect('ivory', 15, 15, 76, 76, 5)
        f.rect('tile', 17, 17, 74, 74, 4)
        for k in (32, 48, 64):
            f.rect('paver', k, 16, k, 75)
            f.rect('paver', 16, k, 75, k)
            for t in (32, 48, 64):
                f.rect('warm', k, t)
        for w, m in ((13, 'slate'), (12, 'paver'), (10, 'teak'), (7, 'white'), (5, 'ivory')):
            f.rect(m, -w, 8, w, 103)
        for s in (-1, 1):
            f.rect('jade', 8 * s, 26, 8 * s, 103)
            for k in range(32, 103, 8):
                f.rect('warm', s * 8, k, s * 8, k + 1)
                f.rect('sea', s * 13, k + 4)
        # Deep green strips are blocks of persistent foliage level with
        # the stone, keeping all 25,600 AE columns free above ground.
        for d in (0, 1):

            def line(m, x, z, xx, zz):
                if d:
                    f.rect(m, z, x, zz, xx)
                else:
                    f.rect(m, x, z, xx, zz)

            line('slate', 15, 27, 21, 69)
            line('jade', 16, 27, 20, 69)
            line('parterre', 17, 27, 19, 69)
            for k in (36, 48, 60):
                line('teak', 15, k - 1, 21, k + 1)
                line('warm', 18, k, 18, k)
        for r, m in (
            (14, 'white'),
            (13, 'slate'),
            (12, 'teak'),
            (10, 'white'),
            (9, 'parterre'),
            (7, 'azalea_tile'),
            (5, 'parterre'),
            (3, 'jade'),
            (2, 'warm'),
        ):
            f.disc(m, 59, 59, r)
        for i in range(4):
            dx, dz = turn(9, 0, i)
            f.disc('warm', 59 + dx, 59 + dz, 1)
    for r, m in (
        (48, 'slate'),
        (47, 'white'),
        (45, 'teak'),
        (43, 'white'),
        (42, 'paver'),
        (41, 'ivory'),
        (38, 'jade'),
        (37, 'slate'),
        (35, 'tile'),
        (30, 'white'),
    ):
        a.disc(m, 0, 0, r)
    for n in range(4):
        f = Frame(a.s, 0, 0, n, a.bounds)
        # Almond-shaped inlays between the cardinal points suggest leaves.
        for z in range(5, 35):
            for x in range(5, 35):
                if x * x + z * z > 34**2:
                    continue
                d = ((x - z) / 12) ** 2 + ((x + z - 29) / 17) ** 2
                if d > 1:
                    continue
                m = 'slate' if d > 0.85 else 'jade' if d > 0.64 else 'parterre' if x > z else 'azalea_tile'
                f.rect('warm' if x == z else m, x, z)
        for z in range(10, 49):
            w = (48 - z) // 5
            f.rect('slate', -w - 1, z, w + 1, z)
            f.rect('jade', -w, z, 0, z)
            f.rect('patina', 0, z, w, z)
            if z < 41:
                f.rect('white', 0, z)
        for i in range(1, 12):
            t = pi * i / 24
            f.disc('warm' if i % 3 else 'sea', round(44 * cos(t)), round(44 * sin(t)), int(i % 3 == 0))
    for r, m in (
        (12, 'white'),
        (11, 'slate'),
        (10, 'jade'),
        (9, 'teak'),
        (7, 'white'),
        (5, 'slate'),
        (4, 'white'),
        (2, 'ivory'),
    ):
        a.disc(m, 0, 0, r)
    for i in range(8):
        t = pi * i / 4
        a.rect('warm', round(5 * cos(t)), round(5 * sin(t)))
        a.rect('warm', round(10 * cos(t)), round(10 * sin(t)))


def hub(scene):
    bounds = (-104, -104, 104, 104)
    rose(Frame(scene, 0, 0, 0, bounds))
    for n in range(4):
        f = Frame(scene, 0, 0, n, bounds)
        f.put('concourse', 0, 92)
        # Four corner trees, each in a circular stepped garden.
        for r, m in ((11, 'slate'), (10, 'teak'), (8, 'white'), (7, 'grass'), (5, 'moss')):
            f.disc(m, 92, 92, r)
        f.put(('blossom', 'plane', 'blossom', 'plane')[n], 92, 92, n)
        for k in range(4):
            dx, dz = turn(0, 9, k)
            f.put('bench', 92 + dx, 92 + dz, k + 2)
        # The water courts and pergolas alternate around the hub. Trees
        # frame the view into each pool rather than hiding the crest.
        for s in (-1, 1):
            f.rect('grass', 30 * s, 82, 80 * s, 102, 4)
            f.rect('white', 40 * s, 84, 70 * s, 100, 4)
            if s > 0:
                for i, m in ((0, 'slate'), (1, 'white'), (2, 'pool'), (4, 'reflect')):
                    f.rect(m, 41 + i, 85 + i, 69 - i, 99 - i, max(1, 3 - i))
                f.rect('slate', 48, 89, 62, 95, 2)
                f.put('spring', 55, 92)
            else:
                f.rect('teak', -69, 85, -41, 99, 4)
                f.put('pergola', -55, 92)
                for x in (-66, -44):
                    f.put('bed', x, 92, 1)
                for v in (87, 97):
                    f.put('bench', -55, v, 0 if v == 87 else 2)
            for x in (35, 75):
                f.disc('moss', s * x, 92, 4)
                f.put('cherry' if s * x in (-75, 35) else 'elm', s * x, 92, n)
                f.put('bench', x * s, 85)
                f.put('blade', x * s, 99)
            for x in (43, 55, 67):
                for z in (82, 102):
                    f.put('bollard', s * x, z)


def lateral_track(edge, side, limit, long):
    width = abs(limit - edge)
    inset = min(37, width - 8) if long else min(19, width - 5)
    return edge + side * inset, edge + side * (inset - 8 if long else max(5, inset - 6))


def knot_garden(a, base, radius, z0, z1, accent):
    """Low clipped leaves surrounding a pair of almond-shaped flower beds."""
    land = a.s.land
    flower = {
        'copper': 'orange_tulip',
        'gold': 'dandelion',
        'jade': 'blue_orchid',
        'fern': 'pink_tulip',
        'violet': 'allium',
        'blue': 'cornflower',
    }.get(accent, 'white_tulip')
    strip = np.rot90(a.area(base - radius, z0, base + radius, z1), a.n)
    h, w = strip.shape
    row, col = np.ogrid[:h, :w]
    x = abs(col - radius)
    z = abs(row - (h - 1) * 0.5)
    u = x / radius
    v = z / ((h - 1) * 0.5)
    rim = np.maximum(np.maximum(u, v), (u + v) * 0.68)
    strip[rim <= 1.03] = a.s.profile('white')
    strip[rim <= 0.93] = land.stack('moss', 'hedge')
    strip[rim <= 0.77] = land.stack('moss', 'moss_carpet')
    leaf = u**2 + ((v - 0.41) * 1.75) ** 2
    strip[leaf < 0.36] = land.stack('moss', 'daisy')
    strip[leaf < 0.21] = land.stack('moss', flower)
    strip[(leaf < 0.19) & (x == 0)] = land.stack('moss', 'flowers')
    strip[(x + z < 3) & (rim < 0.8)] = a.s.profile(accent)
    strip[(x + z <= 1)] = a.s.profile('warm')


def promenade(a, box, edges, accent, tier, seed):
    """An unobstructed axis over low gardens, with a choice of viewing distances.

    Leave the arrival marker near the controller. At the street end, a second
    seating area sets the machine against the sky and the flanking trees.
    """
    x, z, r, b = box
    l, t, u, v = edges
    if tier == 0 or t > -17:
        return
    s = a.s
    long = tier == 2
    q = 9 if long else 6
    depth = t + q + 1
    s.land.overlooks.append(a.at(0, depth))
    half = min(-l, u, 31 if long else 20)
    for k, m in enumerate(('slate', 'white', 'teak', 'tile')):
        a.rect(m, -half + k, depth - q + k, half - k, depth + q - k, q // 2)
    for rad, m in ((q, 'white'), (q - 1, accent), (q - 2, 'plank'), (q - 3, 'oak')):
        a.disc(m, 0, depth, rad)
    for sign in (-1, 1):
        # The seats are behind the viewing point. The opening between
        # them coincides with the central walk, including the turning radius.
        a.put('bench', sign * (half - 7), depth - q + 3, 2)
        a.rect('warm', sign * (q + 2), depth)
        a.rect('warm', sign * (half - 2), depth)
        a.rect(accent, sign * q, depth + q, sign * q, -5)
    a.disc('sea', 0, depth, 1)
    if depth + q >= -21:
        return
    # Paired low planting and water mirrors open onto the flanking walks.
    # At each lane change the brass and white bands are flush with the paving.
    radius = max(3, min(12, (min(-x, r) - 12) // 2))
    centre = q + 5 + radius
    start, end = depth + q + 6, -10
    if centre + radius > min(-l, u) - 2 or end - start < 15:
        return
    count = 1 + (end - start) // 65
    for sign in (-1, 1):
        _, outer = lateral_track(x if sign < 0 else r, sign, l if sign < 0 else u, long)
        a.rect('white', sign * (q - 2), depth + q, sign * (q - 2), -8)
        for j in range(depth + q + 4, -10, 12):
            a.rect('warm', sign * q, j, sign * q, j + 1)
            a.rect('teak', sign * (q - 2), j + 4, sign * (q - 2), j + 6)
            a.rect('warm', sign * (q - 2), j + 5)
        for i in range(count):
            z0 = start + (end - start + 1) * i // count
            z1 = start + (end - start + 1) * (i + 1) // count - 6
            if z1 - z0 <= 9:
                continue
            if i > 0:
                cross = z0 - 3
                a.rect('paver', 0, cross - 2, outer, cross + 2)
                a.rect('ivory', 0, cross - 1, outer, cross + 1)
                a.rect(accent, sign * q, cross, sign * (q + 4), cross)
                a.rect('warm', sign * (q + 3), cross)
                for radius0, material in (
                    (q - 1, 'white'),
                    (q - 2, accent),
                    (q - 3, 'tile'),
                    (2, 'teak'),
                    (1, 'warm'),
                ):
                    a.disc(material, 0, cross, radius0)
            base = sign * centre
            if radius >= 5 and (i % 2 == 1 if count >= 2 else seed % 2 == 0):
                knot_garden(a, base, radius, z0, z1, accent)
                continue
            for j, m in enumerate(('white', 'slate', 'pool', 'deep')):
                a.rect(m, base - radius + j, z0 + j, base + radius - j, z1 - j, max(0, radius // 2 - j))
            for zz in range(z0 + 5, z1 - 2, 11):
                for dx in (1 - radius, radius - 1):
                    a.rect('warm', base + dx, zz)
                a.rect('reflect', base, zz)


def gallery_walk(a, box, edges, tier, sp, k):
    """Clear the centre. Keep lighting, kiosks and trees on the outer flanks."""
    x, z, r, b = box
    l, t, u, v = edges
    long = tier == 2
    for s in (-1, 1):
        edge = -l if s < 0 else u
        ex = x if s < 0 else r
        lateral = edge - abs(ex)
        centre, outer = lateral_track(ex, s, u if s > 0 else l, long)
        reach = abs(centre)
        # A thin wrap-around promenade returns from either side, with
        # access to the operating walk at both ends and at regular intervals.
        if long:
            a.rect('paver', outer - 2, z - 12, outer + 2, b + 12, 2)
            a.rect('ivory', outer - 1, z - 11, outer + 1, b + 11)
            for u0 in range(z + 16, b - 6, 42):
                a.rect('tile', ex + 5 * s, u0 - 1, outer, u0 + 1)
                a.rect('warm', outer, u0)
        a.rect('tile', s * 6, z - 11, outer, z - 9)
        if not long and t >= -31:
            a.disc('white', outer, z - 10, 3)
            a.disc('teak', outer, z - 10, 2)
            a.rect('warm', outer, z - 10)
        if t < -31:
            # Side return paths keep the far terrace connected to the walk.
            a.rect('paver', outer - 1, t + 10, outer + 1, z - 10)
            a.rect('tile', outer, t + 10, outer, z - 10)
            a.rect('tile', s * 12, t + 8, outer, t + 10)
        if long and reach >= 23:
            a.put('beacon', centre, 1)
        else:
            a.put('blade', centre, 1)
        if long and t < -56:
            for j in range(-23, t + 17, -23):
                a.disc('moss', centre, j, 4)
                a.put(sp, centre, j, (j + k) % 4)
                a.put('blade', centre, j - 8)
        if lateral > 43 and t < -32:
            a.rect('teak', centre - 7, -16, centre + 7, -7, 2)
            a.put('shelter' if k % 2 else 'pergola', centre, -11, 2)
        spacing = 23 if long else 18
        # Align the first bay beyond the marker and outside the facade.
        for i, pos in enumerate(range(z + 4, b + 1, spacing)):
            if long and i % 4 == 2:
                a.rect('teak', centre - 4, pos - 7, centre + 4, pos + 7, 2)
                a.put('arcade', centre, pos, 1 if s < 0 else 3)
            else:
                a.put(sp if i % 3 else 'poplar', centre, pos, (i + k) % 4)
                if pos + 9 <= b + 1:
                    a.put('bed' if i % 3 == 0 else 'verge', centre, pos + 8, 1)
            if long and pos + 9 < b + 1:
                a.put('avenue', centre + s * 6, pos + 11, 1 if s < 0 else 3)
    rear = min(37, v - b - 8) if long else min(19, v - b - 5)
    if long:
        a.rect('paver', x - 10, b + 9, r + 10, b + 13, 2)
        a.rect('ivory', x - 9, b + 10, r + 9, b + 12)
        for sign, edge in [(-1, x), (1, r)]:
            side = abs((u if sign > 0 else l) - edge)
            a.rect('ivory', edge, b + 10, edge + sign * (min(37, side - 8) - 8), b + 12)
    for i, j in enumerate(range(x + 4, r - 3, 19)):
        a.put(sp if (i + k) % 3 else 'birch', j, b + rear, i)
        if long:
            a.put('bench', j, b + rear + 6, 2)
        if j + 10 < r:
            a.put('bollard', j + 7, b + rear)


def court(scene, p):
    """A clear apron, paired gardens and a continuous service walk at every scale."""
    face = p['frontFacing']
    n = FACES.index(face if face in FACES else p['upwardsFacing'])
    a = Frame(scene, *p['forecourt'], n, p['courtBounds'])
    x, z = p['x'], p['z']
    box = sorted_rect(a.local(x, z), a.local(x + p['size'][0] - 1, z + p['size'][2] - 1))
    l, t, u, v = sorted_rect(a.local(*a.bounds[:2]), a.local(*a.bounds[2:]))
    x, z, r, b = box
    tier = 2 if z >= 20 else 1 if z >= 10 else 0
    theme = scene.land.rows[p['id']]['theme']
    accent = ACCENT.get(theme, 'jade')
    lift = p['elevation']
    k = sum(map(ord, p['id'])) + p['slotIndex']
    sp = ('elm', 'cherry', 'maple', 'elm', 'poplar', 'elm', 'maple')[k % 7]
    # Keep a quiet apron around the four faces. For the principal facade,
    # extend its entire clear width all the way to the viewing terrace.
    setback = (4, 9, 16)[tier]
    if tier:
        viewpoint = min(0, t + (10 if tier == 2 else 7))
        face = sorted_rect(a.at(x, viewpoint), a.at(r, z - 2))
        scene.land.facades.append((p['id'], face, tier))
    shadow = sorted_rect(a.at(x - setback, t), a.at(r + setback, b + setback))
    scene.view(scene.quiet, shadow)[:] = True
    # All planted strips are inside this parcel, not borrowed from the next.
    a.rect('grass', l, t, u, v)
    w = (4, 5, 7)[tier]
    a.rect('paver', x - w, z - w, r + w, b + w, 3)
    a.rect('tile', x - w + 1, z - w + 1, r + w - 1, b + w - 1, 3)
    if lift:
        dock(a, box, accent, 'station' in p['id'])
    else:
        pad(a, box, accent, theme in ('energy', 'cosmic', 'biology'))
        floor_inlay(
            scene, (p['x'], p['z'], p['x'] + p['size'][0] - 1, p['z'] + p['size'][2] - 1), accent, theme
        )
        if min(r - x, b - z) > 44:
            # Inlaid perimeter service band and restrained bay numbers in light.
            for inset, m in ((4, 'paver'), (5, 'white'), (7, 'paver')):
                for i in (-1, 1):
                    ex = x + inset if i < 0 else r - inset
                    ez = z + inset if i < 0 else b - inset
                    a.rect(m, ex, z + inset, ex, b - inset)
                    a.rect(m, x + inset, ez, r - inset, ez)
            for j in range(x + 12, r - 10, 12):
                for i in (z + 5, b - 6):
                    a.rect('warm', j, i, j + 1, i + 1)
            for j in range(z + 12, b - 10, 12):
                for i in (x + 5, r - 6):
                    a.rect('warm', i, j, i + 1, j + 1)
    width = (3, 5, 8)[tier]
    for delta, m in ((1, 'white'), (0, 'slate'), (-1, 'tile')):
        a.rect(m, -width - delta, t, width + delta, z - 3)
    a.rect(accent, 0, t, 0, z - 3)
    for rad, m in ((width, 'white'), (width - 1, accent), (width - 2, 'tile'), (0, 'sea')):
        a.disc(m, 0, 0, rad)
    for s in (-1, 1):
        edge = -l if s < 0 else u
        ex = x if s < 0 else r
        if not tier:
            # A short feeder turns onto the operating apron. Wider gardens
            # end at a sitting bay, with the seat clear of the crossing.
            reach = ex + s * 2
            stop = s * (edge - 5) if edge >= 13 else reach
            a.rect('paver', s * 4, -1, stop, 2)
            a.rect('tile', s * 4, 0, stop, 1)
            a.rect('tile', reach - s, 0, reach + s, z - 2)
            if edge >= 13:
                for radius, material in ((4, 'white'), (3, 'teak'), (2, 'plank')):
                    a.disc(material, stop, 0, radius)
                a.rect('warm', stop, 2)
                a.put('bench' if (k + s) % 3 else 'verge', stop, -3, 2)
                scene.land.seating.append(a.at(stop, 0))
            a.put('bollard', s * 5, -1)
            # One shady back pair per small installation, without filling
            # the 3-wide operating walk between foliage and the frame.
            if s == (1 if k % 2 else -1):
                a.put('hornbeam' if k % 3 else 'birch', ex + 5 * s, b + 3)
            else:
                a.put('boxwood', ex + 5 * s, b + 3)
            if b - z >= 10:
                a.put('verge', ex + 6 * s, z + 3, 1)
            continue
    if not tier:
        a.rect('teak', -3, b + 4, 3, b + 6)
        a.put(('alcove', 'bench', 'bed', 'bench')[k % 4], 0, b + 5)
    else:
        gallery_walk(a, box, (l, t, u, v), tier, sp, k)
    promenade(a, box, (l, t, u, v), accent, tier, k)
    cx, cz = a.local(p['controller'][0], p['controller'][2])
    a.rect(accent, 0, z - 2, cx, z - 2)
    if lift:
        a.disc('ivory', cx, cz, 3)
        a.disc(accent, cx, cz, 2)
    else:
        a.rect(accent, cx, z - 2, cx, cz)
    a.rect('sea', cx, cz)


def floor_inlay(s, rect, accent, kind):
    """A legible service floor before the player builds, clear at all heights.

    Recessed track pairs follow the long dimension. The centre marks a
    drop-off with a seed, rotor or inlaid circuit depending on the district.
    """
    left, front, right, back = rect
    floor = s.view(s.land.floor, rect)
    if floor.shape[0] > floor.shape[1]:
        floor = floor.T
    d, w = floor.shape
    if d < 25 or w < 33:
        return

    def paint(mask, key):
        floor[np.broadcast_to(mask, floor.shape)] = s.profile(key)

    v, u = np.ogrid[:d, :w]
    x, y = np.abs(u - (w - 1) / 2), np.abs(v - (d - 1) / 2)
    a = (w - 1) / 2 - x
    b = (d - 1) / 2 - y
    cut = min(10, d // 7)
    inset = np.minimum(np.minimum(a, b), (a + b - cut) * 0.707)
    inside = inset >= 3
    paint(inside, 'tile')
    # Cool-gray maintenance tracks and restrained brass corner fasteners.
    pitch = 16 if d > 72 else 12
    paint(inside & ((np.floor(x) % pitch == pitch // 2) | (np.floor(y) % pitch == pitch // 2)), 'paver')
    paint(inside & (np.floor(x) % pitch == pitch // 2) & (np.floor(y) % pitch == pitch // 2), 'alloy')
    for h, m in ((1, 'slate'), (2, 'white'), (3, accent), (4, 'paver')):
        paint((inset >= h) & (inset < h + 1), m)
    paint((inset >= 2) & (inset < 4) & ((a + b) % 16 <= 1) & (a + b > cut + 5), 'warm')
    paint((inset >= 1) & (inset < 3) & (a + b <= cut + 5), 'white')
    # Glazed alignment tracks mark the central axial strip on elongated sites.
    if d >= 32:
        for delta, m in ((3, 'alloy'), (2, 'white'), (1, 'paver')):
            paint((inset >= 5) & (y <= delta + 0.49), m)
        paint((a % 12 < 2) & (inset >= 5) & (y <= 0.6), 'sea')
    if d < 40:
        return
    r = int(min(d * 0.36, 70))
    radius = np.hypot(x, y)
    octagon = np.maximum(np.maximum(x, y), (x + y) * 0.707)
    is_ring = kind in ('energy', 'cosmic', 'biology', 'chemistry')
    contour = radius if is_ring else octagon
    # A white outer setting, fine ticks and four breaks in the colour band.
    for dr, key in ((0, 'white'), (1, 'steel'), (2, accent), (3, 'white'), (4, 'tile')):
        paint(contour <= r - dr + 0.5, key)
    angle = np.arctan2(y, x)
    paint((contour >= r - 3) & (contour <= r + 0.5) & (np.minimum(x, y) < max(1, r // 9)), 'white')
    paint((contour >= r - 3) & (contour <= r + 0.5) & (np.minimum(x, y) < 0.9), 'warm')
    if r >= 22:
        paint((abs(radius - r * 0.75) < 1.3) & (np.cos(24 * angle) > 0.69), 'paver')
    core = r * 0.53
    if kind in ('biology', 'chemistry', 'garden'):
        leaves = ((x - y) / (r * 0.27)) ** 2 + ((x + y - 0.56 * r) / (0.39 * r)) ** 2
        paint(leaves < 1, 'white')
        paint(leaves < 0.72, accent)
        paint((leaves < 0.72) & (x > y), 'patina')
        paint((leaves < 0.68) & (abs(x - y) < 0.65), 'sea')
    elif is_ring:
        rotor = (
            (np.sin(8 * angle + (radius / r) * pi) > 0.03) & (radius < core * 1.25) & (radius > core * 0.6)
        )
        paint(rotor, 'white')
        paint(rotor & (radius < core * 1.05), accent)
        paint(abs(radius - core * 0.62) < 1, 'steel')
    else:
        chips = (octagon <= core) & (x + y < 0.74 * r)
        paint(chips, 'white')
        paint(chips & (x + y < 0.55 * r), 'paver')
        paint(chips & (abs(x - y) < 0.75), accent)
        paint((octagon < r * 0.82) & (np.minimum(x, y) < 1.5), 'white')
        paint((octagon < r * 0.77) & (np.minimum(x, y) < 0.6), accent)
        paint(abs(x - r * 0.36) + abs(y - r * 0.36) <= 1.5, 'sea')
    for dist, m in ((0.27, 'steel'), (0.22, accent), (0.16, 'white'), (0.08, 'sea')):
        paint(contour <= r * dist, m)


def workshop(s, p, side):
    """Small gathering places tucked into the six-block apron of each hall."""
    x, z, w, d = [p[k] for k in ('x', 'z', 'width', 'depth')]
    floor_inlay(
        s,
        (x, z, x + w - 1, z + d - 1),
        ('jade', 'copper', 'gold', 'blue')[side],
        ('garden', 'metallurgy', 'energy', 'assembly')[side],
    )
    # Plant on the perimeter only. No tree overhangs a workshop footprint.
    for n in range(4):
        X, Z = x + w - 1, z + d - 1
        ox, oz = ((x + w // 2, z), (X, z + d // 2), (x + w // 2, Z), (x, z + d // 2))[n]
        a = Frame(s, ox, oz, n, s.bounds)
        rear = n == (side + 3) % 4
        extent = (d if n % 2 else w) // 2
        for sign in (-1, 1):
            for pos in (12, extent - 6):
                k = pos * sign
                a.rect('grass', k - 5, -6, k + 5, -3, 1)
                a.rect('moss', k - 3, -5, k + 3, -4)
                a.put('birch' if (n + side) % 2 else 'hornbeam', k, -5)
            for pos in range(18, extent - 10, 12):
                a.put('bench' if (side + n) % 2 else 'bed', sign * pos, -4, 0 if rear else 2)
        if rear:
            # The four workshop courts share an axis with the nearest lake.
            # Carry the strip of oak into the timber walk, keeping the view
            # between the birches clear at the height of a seated player.
            approach = sorted_rect(a.at(-3, -17), a.at(3, -1))
            assert not s.view(s.land.water, approach).any()
            s.view(s.access, approach)[:] = True
            s.view(s.land.garden, approach)[:] = False
            s.land.terraces.append(approach)
            a.rect('white', -3, -17, 3, -1)
            a.rect('plank', -2, -17, 2, -1)
            a.rect('oak', -1, -17, 1, -1)
            for sign in (-1, 1):
                a.rect('warm', sign * 3, -14)
                a.rect('warm', sign * 3, -4)
                a.put('blade', sign * 5, -5)
                a.put('bed', sign * 7, -10, 3 if sign > 0 else 1)
                a.put('bollard', sign * 5, -14)
        elif n != (side + 1) % 4:
            a.rect('teak', -7, -6, 7, -3)
            a.put('bench', 0, -5, 2)
            for sign in (-1, 1):
                a.put('blade', sign * 6, -5, 2)
