"""Public realm and installation courts for natural_woodland_v11.

Paving is part of the ground map, so the map preview samples the same
material plan as the generator. Above-grade objects are reusable, bounded
CampusScene instances. All dimensions here are inclusive block coordinates.
"""
from math import cos, pi, sin

import numpy as np

if __package__:
    from .furniture import PALETTE, templates
else:
    from furniture import PALETTE, templates

FACES = ('north', 'east', 'south', 'west')
ACCENT = {
    'metallurgy': 'copper', 'ore': 'copper', 'steam': 'copper', 'energy': 'gold',
    'logistics': 'gold', 'assembly': 'jade', 'chemistry': 'patina', 'biology': 'fern',
    'computation': 'blue', 'cosmic': 'violet', 'space': 'blue',
}
# Additional floor materials. Other keys, including grass and all lighting,
# are shared with the terrain generator.
FLOOR = {
    'alloy': ('light_gray_concrete', 0x969797), 'steel': ('gray_concrete', 0x41464b),
    'fern': ('green_terracotta', 0x566237), 'blue': ('light_blue_concrete', 0x2980a9),
    'violet': ('purple_terracotta', 0x71455c), 'ivory': ('white_concrete', 0xd6dbdc),
}


def turn(x, z, n):
    return ((x, z), (-z, x), (-x, -z), (z, -x))[n % 4]


def within(a, b):
    return a[0] >= b[0] and a[1] >= b[1] and a[2] <= b[2] and a[3] <= b[3]


def sorted_rect(a, b):
    return tuple(op(i, j) for op in (min, max) for i, j in zip(a, b))


class Scene:
    def __init__(self, land):
        self.land = land
        self.half = len(land.floor) // 2
        self.used = np.zeros_like(land.floor, dtype=bool)
        self.profiles = {}
        self.parts = templates()
        self.instances = []
        self.envelopes = {}
        for key, shapes in self.parts.items():
            limits = [s['bounds'] for s in shapes]
            self.envelopes[key] = (min(b[0] for b in limits), min(b[2] for b in limits),
                                   max(b[3] for b in limits), max(b[5] for b in limits))

    def profile(self, material):
        if material not in self.profiles:
            if material in FLOOR:
                block, color = FLOOR[material]
                i = self.land.profile(block, color=color)
            elif material in ('pool', 'reflect', 'deep'):
                bed, color = {'pool': ('jade', 0x3897a2), 'reflect': ('sea', 0x78c9c5),
                              'deep': ('slate', 0x225e7b)}[material]
                i = self.land.profile('water', below=('water', bed), color=color)
            else:
                i = self.land.profile(material)
            self.profiles[material] = i
        return self.profiles[material]

    def view(self, layer, rect):
        x, z, xx, zz = rect
        h = self.half
        return layer[h+z:h+zz+1, h+x:h+xx+1]

    def encode(self):
        used = {it['template'] for it in self.instances}
        parts = {k: self.parts[k] for k in sorted(used)}
        keys = {s['material'] for shapes in parts.values() for s in shapes}
        return {'palette': {k: 'minecraft:' + PALETTE[k] for k in sorted(keys)},
                'templates': parts, 'instances': self.instances, 'shapes': []}


class Frame:
    """Work in a north-facing reference frame, including odd/even plots."""
    def __init__(self, scene, x, z, n, bounds):
        self.s, self.x, self.z, self.n = scene, int(x), int(z), n % 4
        self.bounds = bounds

    def at(self, x, z):
        dx, dz = turn(x, z, self.n)
        return self.x + dx, self.z + dz

    def local(self, x, z):
        return turn(x - self.x, z - self.z, -self.n)

    def area(self, x, z, xx, zz):
        bounds = sorted_rect(self.at(x, z), self.at(xx, zz))
        if not within(bounds, self.bounds):
            raise ValueError(f'Paving {bounds} exceeds court {self.bounds}')
        return self.s.view(self.s.land.floor, bounds)

    def rect(self, m, x, z, xx=None, zz=None, cut=0):
        view = self.area(x, z, x if xx is None else xx, z if zz is None else zz)
        color = self.s.profile(m)
        if cut:
            h, w = view.shape
            row, col = np.ogrid[:h, :w]
            view[np.minimum(row, h-1-row) + np.minimum(col, w-1-col) >= cut] = color
        else:
            view[:] = color

    def disc(self, m, x, z, r, width=0):
        if r < 0:
            return
        view = self.area(x-r, z-r, x+r, z+r)
        row, col = np.ogrid[-r:r+1, -r:r+1]
        d = row*row + col*col
        mask = d <= (r+0.5)**2
        if width and r >= width:
            mask &= d > (r+0.5-width)**2
        view[mask] = self.s.profile(m)

    def put(self, name, x, z, n=0, *, garden=False):
        """Never clip a prop. Optional verge pieces need their entire footprint free."""
        u, v = self.at(x, z)
        rot = (n + self.n) % 4
        l, t, r, b = self.s.envelopes[name]
        dx, dz = turn(l, t, rot)
        ex, ez = turn(r, b, rot)
        box = sorted_rect((u+dx, v+dz), (u+ex, v+ez))
        if not within(box, self.bounds):
            if garden:
                return False
            raise ValueError(f'{name} {box} exceeds {self.bounds}')
        occupied = self.s.view(self.s.used, box)
        if garden and (occupied.any() or not self.s.view(self.s.land.garden, box).all()):
            return False
        if occupied.any():
            raise ValueError(f'Furniture overlap at {name} {box}')
        occupied[:] = True
        self.s.instances.append({'template': name, 'x': int(u), 'y': 0, 'z': int(v), 'rotation': 90*rot})
        return True


def compass(a):
    """The unobstructed AE square, with four routes inset in its floor."""
    a.rect('paver', -103, -103, 103, 103)
    a.rect('alloy', -100, -100, 100, 100, 9)
    a.rect('tile', -82, -82, 82, 82, 8)
    a.rect('ivory', -79, -79, 79, 79, 10)
    for n in range(4):
        f = Frame(a.s, 0, 0, n, a.bounds)
        # Flush service courts, with paired recessed light strips between
        # the panels. No water, kerbs or landscaping in the construction square.
        for x, z, u, v in ((16, 16, 46, 46), (49, 16, 76, 46), (16, 49, 76, 76)):
            f.rect('paver', x, z, u, v, 4)
            f.rect('tile', x+1, z+1, u-1, v-1, 4)
            for k in range(x+7, u-4, 12):
                f.rect('ivory', k, z+2, k, v-2)
                f.rect('sea', k, z+1)
                f.rect('sea', k, v-1)
        f.rect('steel', -12, 10, 12, 103)
        f.rect('paver', -11, 10, 11, 103)
        f.rect('tile', -8, 10, 8, 103)
        f.rect('ivory', -5, 10, 5, 103)
        for side in (-1, 1):
            f.rect('jade', 7*side, 18, 7*side, 103)
            for z in range(24, 104, 8):
                f.rect('sea', 7*side, z, 7*side, z+1)
                f.rect('warm', 11*side, z)
    for r, m in ((49, 'paver'), (48, 'ivory'), (46, 'jade'), (45, 'tile'),
                 (36, 'paver'), (34, 'steel'), (32, 'white'), (29, 'tile'),
                 (23, 'alloy'), (22, 'ivory'), (19, 'paver'), (18, 'steel')):
        a.disc(m, 0, 0, r)
    for i in range(48):
        angle = pi*i/24
        x, z = round(33*cos(angle)), round(33*sin(angle))
        a.disc('warm' if i % 3 else 'sea', x, z, int(i % 3 == 0))
        if i % 2 == 0:
            a.disc('sea', round(46*cos(angle)), round(46*sin(angle)), 1)
    for n in range(4):
        f = Frame(a.s, 0, 0, n, a.bounds)
        for z in range(9, 44):
            w = (43-z)//4
            f.rect('steel', -w-1, z, w+1, z)
            f.rect('jade', -w, z, 0, z)
            f.rect('patina', 0, z, w, z)
            if z < 35:
                f.rect('white', 0, z)
        for d in range(8, 28):
            w = (27-d)//4
            f.rect('copper', d-w, d, d+w, d)
            f.rect('warm' if d % 5 == 0 else 'ivory', d, d)
    for r, m in ((13, 'steel'), (12, 'jade'), (10, 'sea'), (9, 'ivory'),
                 (6, 'slate'), (5, 'copper'), (4, 'tile'), (2, 'white')):
        a.disc(m, 0, 0, r)


def hub(scene):
    bounds = (-103, -103, 103, 103)
    compass(Frame(scene, 0, 0, 0, bounds))
    for n in range(4):
        a = Frame(scene, 0, 0, n, bounds)
        # Only the outer 23 blocks host above-grade architecture. The two
        # opposing research streets have a slightly lower skyline.
        a.rect('steel', 82, 82, 101, 101, 3)
        a.rect('plank', 83, 83, 100, 100, 3)
        a.rect('oak', 87, 87, 97, 97, 2)
        a.put('atrium', 92, 92)
        for side in (-1, 1):
            wing = 'left' if side < 0 else 'right'
            a.rect('ivory', 14*side, 82, 33*side, 101, 3)
            a.rect('steel', 15*side, 83, 32*side, 100, 3)
            a.put(('north_' if n % 2 == 0 else 'east_') + wing, 23*side, 92)
            a.rect('grass', 34*side, 83, 79*side, 100, 4)
            a.rect('ivory', 42*side, 85, 70*side, 98, 3)
            if side == 1:
                a.rect('steel', 43, 86, 69, 97, 2)
                a.rect('pool', 44, 87, 68, 96, 2)
                a.rect('reflect', 46, 89, 66, 94, 2)
                a.rect('slate', 49, 90, 63, 94, 1)
                a.put('orbit', 56, 92)
            else:
                a.rect('plank', -69, 86, -43, 97, 2)
                a.put('arcade', -56, 91)
                for x in (-46, -66):
                    a.put('bed', x, 92, 1)
            for x in (38, 75):
                a.disc('moss', x*side, 92, 4)
                a.put(('linden', 'azalea')[(n+x) % 2], x*side, 92, n)
                a.put('bench', x*side, 85)
                a.put('blade', x*side, 98, 2)
            for x in (44, 55, 66):
                a.put('bollard', x*side, 82)
                a.put('bollard', x*side, 101)


def pad(a, box, accent, radial):
    """Inlaid full-block service slab. The light inlay ends at the controller."""
    x, z, r, b = box
    w, d = r-x+1, b-z+1
    a.rect('steel', x-2, z-2, r+2, b+2, 2)
    a.rect(accent, x-1, z-1, r+1, b+1, 1)
    a.rect('alloy', x, z, r, b)
    if min(w, d) >= 11:
        a.rect('paver', x+1, z+1, r-1, b-1, 2)
        a.rect('tile', x+2, z+2, r-2, b-2, 2)
    if max(w, d) >= 22:
        for u in range(x+8, r-4, 12):
            a.rect('alloy', u, z+1, u, b-1)
            a.rect('sea', u, z-2)
            a.rect('sea', u, b+2)
        for v in range(z+8, b-4, 12):
            a.rect('alloy', x+1, v, r-1, v)
            a.rect('warm', x-2, v)
            a.rect('warm', r+2, v)
    if radial and min(w, d) >= 17:
        cx, cz, radius = (x+r)//2, (z+b)//2, (min(d, w)-5)//2
        a.disc('steel', cx, cz, radius, 2)
        a.disc(accent, cx, cz, radius-2, 1)
        a.disc('ivory', cx, cz, radius//2, 2)
        a.disc('paver', cx, cz, radius//3)
        for i in range(16):
            a.rect('sea' if i % 4 else 'warm', cx+round(radius*cos(pi*i/8)), cz+round(radius*sin(pi*i/8)))
    for xx, sx in ((x, 1), (r, -1)):
        for zz, sz in ((z, 1), (b, -1)):
            a.rect('ivory', xx, zz, xx+sx*min(6, w//3), zz)
            a.rect('ivory', xx, zz, xx, zz+sz*min(6, d//3))
            a.rect('warm', xx, zz)


def pontoons(a, cx, cz, rx, rz, accent, station):
    """Break up the long ends of the launch basin with accessible berths."""
    radius, length = min(rx, rz), max(rx, rz)
    if length-radius < 34:
        return

    def point(along, across):
        return (cx+along, cz+across) if rx > rz else (cx+across, cz+along)

    for sign in (-1, 1):
        lo, hi = radius+5, length-6
        axis = sign*((lo+hi)//2)
        span = (hi-lo)//2
        for side in (-1, 1):
            end = side*round(.78*radius)
            for width, m in ((4, 'ivory'), (3, accent), (2, 'steel')):
                a.rect(m, *point(axis-width, 0), *point(axis+width, end))
            if station:
                # Pairs of illuminated fingers flanking each transfer spine.
                for j in range(13, abs(end)-4, 15):
                    for width, m in ((4, 'steel'), (3, 'ivory'), (2, 'blue')):
                        a.rect(m, *point(axis-span, side*j-width), *point(axis+span, side*j+width), cut=2)
                    for k in range(-span+4, span-3, 8):
                        a.rect('sea', *point(axis+k, side*j))
            else:
                # An unbroken stone link between the quays and the two salons.
                size = min(span-1, radius//4)
                for fraction in (.47, .95):
                    p = point(axis, round(end*fraction))
                    for delta, m in ((0, 'ivory'), (2, accent), (3, 'steel'), (5, 'tile')):
                        a.disc(m, *p, size-delta)
                    a.disc('sea', *p, size//3, 2)


def dock(a, box, accent, station):
    """A navigable outer quay and cross-deck even when the hull is absent.

    The rotor-shaped basin is executed entirely at or below grade. No lights
    or cranes protrude into even the lowest optional machine-frame segment.
    """
    x, z, r, b = box
    cx, cz = (x+r)//2, (z+b)//2
    rx, rz = (r-x)//2, (b-z)//2
    radius = min(rx, rz)
    a.rect('steel', x-2, z-2, r+2, b+2)
    a.rect('ivory', x-1, z-1, r+1, b+1)
    a.rect('pool', x, z, r, b, min(radius//2, 12))
    a.rect('deep', x+3, z+3, r-3, b-3, min(radius//2, 12))
    pontoons(a, cx, cz, rx, rz, accent, station)
    # Rings of stone set flush with the surrounding water. Short radial
    # gangways cross all four sides with a continuous, lighted walking band.
    for ring in (radius-4, round(radius*0.64)):
        a.disc('ivory', cx, cz, ring, 5)
        a.disc('steel', cx, cz, ring-1, 3)
        a.disc(accent, cx, cz, ring-2, 1)
        for j in range(24):
            u, v = round((ring-2)*cos(pi*j/12)), round((ring-2)*sin(pi*j/12))
            a.disc('sea', cx+u, cz+v, int(j % 3 == 0))
    for width, m in ((5, 'steel'), (4, accent), (3, 'ivory'), (1, 'plank' if station else 'paver')):
        a.rect(m, x-2, cz-width, r+2, cz+width)
        a.rect(m, cx-width, z-2, cx+width, b+2)
    for u in range(x+5, r-4, 9):
        for sign in (-1, 1):
            a.rect('warm', u, cz+4*sign)
    for v in range(z+5, b-4, 9):
        for sign in (-1, 1):
            a.rect('warm', cx+4*sign, v)
    for ratio, m in ((.44, 'steel'), (.4, accent), (.36, 'tile'), (.30, 'paver'), (.26, 'steel')):
        a.disc(m, cx, cz, round(radius*ratio))
    for j in range(12):
        u, v = round(radius*.33*cos(pi*j/6)), round(radius*.33*sin(pi*j/6))
        a.disc('sea', cx+u, cz+v, 1)
        if radius >= 48:
            x0, z0 = round(radius*.215*cos(pi*j/6)), round(radius*.215*sin(pi*j/6))
            a.disc('ivory', cx+x0, cz+z0, radius//26)
    a.disc(accent, cx, cz, radius//6)
    a.disc('white', cx, cz, radius//8)
    a.disc('slate', cx, cz, radius//10)
    a.disc('sea', cx, cz, 2)


def forecourt(a, box, court, accent, level, variant, floating):
    z = box[1]
    l, t, u, _ = court
    # Approach from z=t to the reserved edge, with a clear 3 x 3 landing
    # centred at the origin. Even-width installations keep the true entry.
    width = (3, 5, 8)[level]
    for i, m in ((1, 'ivory'), (0, 'steel'), (-1, 'tile')):
        a.rect(m, -width-i, t, width+i, z-3)
    a.rect(accent, 0, t, 0, z-3)
    radius = (2, 5, 9)[level]
    a.disc('ivory', 0, 0, radius)
    a.disc(accent, 0, 0, radius-1)
    a.disc('paver', 0, 0, radius-2)
    a.rect('sea', 0, 0)
    for sign in (-1, 1):
        # Step away from the reception strip before planting. Deep forecourts
        # have a waiting gallery and short promenades, narrow ones a seat.
        edge = -l if sign < 0 else u
        sx = sign*(width+2)
        a.put('beacon' if level == 2 else 'blade' if level else 'bollard', sx, 0)
        if level == 0:
            if edge >= 13:
                a.put(('bed', 'bench')[variant % 2], sign*(edge-4), 0)
            continue
        a.rect('paver', sx, -3, sign*(edge-2), 3)
        if edge >= width+19:
            centre = sign*(width+11)
            a.rect('plank' if floating else 'ivory', centre-7, -4, centre+7, 4, 2)
            a.put('shelter' if floating or variant % 2 else 'arcade', centre, 0, 2)
        elif edge >= width+10:
            a.put('bed', sign*(width+7), 1)
        start = width+23
        for j in range(start, edge-4, 14):
            a.disc('moss', sign*j, 0, 4)
            a.put(('linden', 'azalea')[(j+variant) % 2], sign*j, 0)
            a.put('bench', sign*j, -5)
            if level == 2:
                a.put('verge', sign*j, 6)
                a.put('avenue', sign*(j+3), -10)
        if level == 2:
            a.rect('ivory', sx, -16, sign*(edge-3), -8, 3)
            a.rect(accent, sx+sign, -15, sign*(edge-4), -14)
            for j in range(width+7, edge-4, 16):
                a.put('bed', sign*j, -15)


def flanks(a, box, court, level, variant, theme, floating):
    x, z, r, b = box
    l, _, u, v = court
    industrial = theme in ('chemistry', 'metallurgy', 'steam', 'ore')
    if not level:
        if b-z >= 8:
            a.put('verge', x-4, z+4, 1)
            a.put('verge', r+4, b-4, 1)
        if variant % 3 == 0 and r-x >= 8:
            a.put('bed' if variant % 2 else 'bench', (x+r)//2, b+4)
        else:
            name = 'manifold' if industrial else 'nursery' if theme == 'biology' else 'awning'
            a.put(name, (x+r)//2, b+4)
        return
    for sign in (-1, 1):
        edge = x if sign < 0 else r
        outer = l if sign < 0 else u
        rotation = 1 if sign < 0 else 3
        centre = edge + (8 if level == 1 else 15)*sign
        # Leave a working path of full blocks between the frame and gallery.
        a.rect('moss', edge+sign*(5 if level == 1 else 9), z-3, outer-sign, b+3, 3)
        a.rect('steel', edge+sign*3, z-2, edge+sign*3, b+2)
        if level == 2:
            a.rect('alloy', centre-5, z-3, centre+5, b+3, 3)
            a.rect('ivory', centre-3, z-3, centre+3, b+3, 3)
            a.put('beacon' if floating else 'blade', centre, b+9, rotation)
        for i, start in enumerate(range(z+5, b-1, 20)):
            if start+7 <= b+3 and (i+variant+sign) % 3 == 0:
                name = 'pipes' if industrial else 'arcade'
                a.rect('steel' if industrial else 'plank', centre-3, start-7, centre+3, start+7)
                a.put(name, centre, start, rotation)
            else:
                a.disc('moss', centre, start, 3)
                a.put(('azalea', 'birch', 'linden')[(i+variant) % 3], centre, start, i)
                if start+9 <= b+3:
                    a.put('bed', centre, start+7, rotation)
            if level == 2:
                a.put('avenue', edge+7*sign, start, rotation)
                a.put('verge', outer-2*sign, start, 1)
    if r-x >= 10:
        depth = 8 if level == 1 else 14
        a.rect('grass', x, b+4, r, v-1, 3)
        for i, j in enumerate(range(x+5, r-3, 16)):
            a.put('linden' if i % 3 else 'azalea', j, b+depth, i)
            if j+11 <= r:
                a.put('verge', j+8, b+depth)
            if level == 2:
                a.put('bench', j, b+depth-5)


def court(scene, p):
    front = p['frontFacing']
    n = FACES.index(front if front in FACES else p['upwardsFacing'])
    a = Frame(scene, *p['forecourt'], n, p['courtBounds'])
    x, z = p['x'], p['z']
    box = sorted_rect(a.local(x, z), a.local(x+p['size'][0]-1, z+p['size'][2]-1))
    limits = sorted_rect(a.local(*a.bounds[:2]), a.local(*a.bounds[2:]))
    x, z, r, b = box
    l, t, u, v = limits
    level = 2 if z >= 20 and min(x-l, u-r) >= 22 else int(z >= 10 and min(x-l, u-r) >= 12)
    row = scene.land.rows[p['id']]
    theme = row.get('theme', p['district'])
    accent = ACCENT.get(theme, 'jade')
    floating = p.get('elevation', 0) > 0
    variant = sum(map(ord, p['id'])) + p['slotIndex']
    a.rect('grass', l, t, u, v)
    a.rect('alloy', l+1, t+1, u-1, v-1, (3, 5, 9)[level])
    a.rect('tile', l+2, t+2, u-2, v-2, (3, 5, 9)[level])
    if floating and min(r-x, b-z) >= 36:
        dock(a, box, accent, 'station' in p['id'])
    else:
        pad(a, box, accent, theme in ('energy', 'cosmic', 'biology'))
    forecourt(a, box, limits, accent, level, variant, floating)
    flanks(a, box, limits, level, variant, theme, floating)
    # Use the actual controller projection, not the visual centre. For a
    # suspended installation this terminates in an illuminated landing disc.
    x0, _, z0 = p['controller']
    cx, cz = a.local(x0, z0)
    a.rect(accent, 0, z-2, cx, z-2)
    if not floating:
        a.rect(accent, cx, z-2, cx, cz)
    else:
        a.disc('ivory', cx, cz, 3)
        a.disc(accent, cx, cz, 2)
    a.rect('sea', cx, cz)


def quays(scene):
    for i, (x, z, n) in enumerate(scene.land.quays):
        w, d = (3, 6) if n % 2 else (6, 3)
        a = Frame(scene, x, z, n, (x-w, z-d, x+w, z+d))
        a.rect('steel', -6, -3, 6, 3)
        a.rect('plank', -6, -2, 6, 2)
        a.rect('oak', -5, -1, 5, 1)
        if i % 3 == 2:
            a.put('bed', -5, 0, 1)
            a.put('bench', 0, 0)
            a.put('blade', 5, 0)
        else:
            a.put('shelter' if i % 3 == 0 else 'balcony', 0, 0)


def streets(scene, bounds):
    """Sample straight road edges at a world-aligned cadence on both sides.

    Even the overhangs stay on the garden strip. At a short setback, slim
    lamps and low hedges replace the full bracket and canopy. No road paint
    or water is replaced, including on the approach to a machine.
    """
    garden = scene.land.garden
    roads = scene.land.roads
    frame = Frame(scene, 0, 0, 0, bounds)
    h = scene.half
    for n in range(4):
        dx, dz = turn(0, 1, n)
        # Views one cell apart: sample only the transition road -> garden.
        a = garden[1+dz:2*h-1+dz, 1+dx:2*h-1+dx]
        rows, cols = np.nonzero(a & roads[1:-1, 1:-1])
        for i, j in zip(rows, cols):
            x, z = int(j)+1-h, int(i)+1-h
            along = x if n % 2 == 0 else z
            if along % 8:
                continue
            step = along % 32
            if step == 0:
                if not frame.put('avenue', x+4*dx, z+4*dz, n, garden=True):
                    frame.put('blade', x+dx, z+dz, n, garden=True)
            elif step == 16:
                species = 'birch' if (along//128) % 3 == 0 else 'linden'
                if not frame.put(species, x+4*dx, z+4*dz, n, garden=True):
                    frame.put('bench', x+dx, z+dz, n, garden=True)
            elif step == 8 or along % 64 == 56:
                frame.put('verge', x+2*dx, z+2*dz, n, garden=True)

    # Small aligned bosquets in the broad planting beds, opening gaps
    # between clusters for sight lines across the site.
    for z in range(-h+24, h-19, 48):
        for x in range(-h+24, h-19, 48):
            area = (x-12, z-12, x+12, z+12)
            if not scene.view(garden, area).all() or scene.view(scene.used, area).any():
                continue
            variant = (x//48 + 3*(z//48)) % 4
            f = Frame(scene, x, z, variant, area)
            f.rect('moss', -9, -9, 9, 4, 4)
            for u in (-5, 5):
                f.put('birch' if variant % 2 else 'linden', u, -5, variant)
                f.put('azalea' if variant % 2 else 'birch', u, 3)
            f.put('bed' if variant % 2 else 'verge', 0, 8, 2)


def decorate(land, plan):
    """Author the ground in-place and return the scene for architecture.json."""
    scene = Scene(land)
    hub(scene)
    for plot in plan['plots']:
        court(scene, plot)
    quays(scene)
    streets(scene, plan['bounds'])
    # Reject even a projected overlap, including the optional external frame.
    if scene.view(scene.used, plan['aeBounds']).any():
        raise ValueError('Above-grade architecture in the AE construction square')
    for p in plan['plots']:
        x, z = p['x'], p['z']
        fx, fz = p['forecourt']
        for rect in ((x-1, z-1, x+p['size'][0], z+p['size'][2]), (fx-1, fz-1, fx+1, fz+1)):
            if scene.view(scene.used, rect).any():
                raise ValueError(f"Occupied installation or arrival at {p['id']} {rect}")
    return scene.encode()
