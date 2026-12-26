"""The public realm. A single WLG1 ground map drives chunks and the atlas."""

import gzip
import io
import struct

import numpy as np
from scipy import ndimage

from districts import FACES, PRESET, bounds, turn
from architecture import decorate

MATERIALS = {
    'grass': ('grass_block', 0x81A565),
    'moss': ('moss_block', 0x658953),
    'slate': ('deepslate_tiles', 0x343A42),
    'paver': ('polished_andesite', 0x959D9E),
    'tile': ('polished_diorite', 0xC4C9C5),
    'white': ('smooth_quartz', 0xEEEADD),
    'rim': ('quartz_bricks', 0xE6E4DD),
    'gold': ('yellow_terracotta', 0xC78834),
    'jade': ('waxed_oxidized_cut_copper', 0x498B80),
    'patina': ('waxed_weathered_cut_copper', 0x68A091),
    'copper': ('waxed_exposed_cut_copper', 0xBE7851),
    'plank': ('spruce_planks', 0x9F744C),
    'oak': ('oak_planks', 0xC79D65),
    'warm': ('ochre_froglight', 0xFFDF95),
    'sea': ('sea_lantern', 0xB9EDDB),
    'water': ('water', 0x429BAF),
    'asphalt': ('gray_concrete', 0x434C54),
    'kerb': ('light_gray_concrete', 0xA8AEAE),
    'chalk': ('white_concrete', 0xE0E5E4),
    'lane': ('yellow_concrete', 0xF1B635),
    'brick': ('stone_bricks', 0x808689),
}
SWATCH = {key: color for key, color in MATERIALS.values()}
SWATCH.update(
    {
        'light_blue_concrete': 0x3386B3,
        'green_terracotta': 0x5B633F,
        'purple_terracotta': 0x784C64,
        'cyan_concrete': 0x208391,
        'light_blue_stained_glass': 0x7EC9D5,
        'cyan_stained_glass': 0x458E9A,
        'gray_stained_glass': 0x556874,
        'stripped_spruce_wood': 0x866348,
        'spruce_slab': 0x977248,
        'smooth_quartz_slab': 0xEBEAE2,
        'deepslate_tile_slab': 0x383E42,
        'azalea_leaves': 0x647F42,
        'flowering_azalea_leaves': 0x95A062,
        'oak_leaves': 0x4A733C,
        'birch_leaves': 0x7B944A,
        'dark_oak_wood': 0x422F24,
        'birch_wood': 0xD3CEBC,
        'air': 0,
    }
)


def state(key):
    name = MATERIALS.get(key, (key,))[0]
    return name if ':' in name else 'minecraft:' + name


def view(layer, rect):
    x, z, xx, zz = rect
    half = len(layer) // 2
    assert -half <= x <= xx < half and -half <= z <= zz < half, rect
    return layer[z + half : zz + half + 1, x + half : xx + half + 1]


def expand(rect, size):
    a, b, c, d = rect
    return a - size, b - size, c + size, d + size


class Ground:
    def __init__(self, plan, data):
        self.rows = {r['id']: r for r in data['reservations']}
        self.profiles, self.cache = [], {}
        self.half = -plan['bounds'][0]
        assert plan['bounds'] == [-self.half, -self.half, self.half - 1, self.half - 1]
        self.floor = np.full((2 * self.half, 2 * self.half), self.profile('grass'), np.uint8)
        self.roads = np.zeros_like(self.floor, bool)
        self.water = np.zeros_like(self.floor, bool)
        self.garden = np.ones_like(self.floor, bool)
        self.quays = []
        self.islands = []
        for plot in plan['plots']:
            area = view(self.garden, plot['courtBounds'])
            assert area.all(), plot['id']
            area[:] = False
        view(self.garden, (-103, -103, 103, 103))[:] = False
        for i, rect in enumerate(plan['basins']):
            self.lake(i, rect)
        self.avenues(plan)
        self.entrances(plan)
        self.garden &= ~self.roads

    def profile(self, base, *, below=(), above=(), habitat=-1, color=None):
        material = state(base)
        if color is None:
            color = SWATCH[material.split(':')[1].split('[')[0]]
        key = material, tuple(map(state, below)), tuple(map(state, above)), habitat, color
        if key not in self.cache:
            assert len(self.profiles) < 256 and len(below) <= 8 and len(above) <= 64
            self.cache[key] = len(self.profiles)
            self.profiles.append(
                dict(surface=material, below=key[1], above=key[2], habitat=habitat, color=color)
            )
        return self.cache[key]

    def rect(self, box, name):
        view(self.floor, box)[:] = self.profile(name)

    def lake(self, i, rect):
        x, z, X, Z = rect
        # Stepped stone revetment with clipped corners, a deeper cool channel,
        # and a transverse bridge on the show lakes.
        area = view(self.floor, rect)
        h, w = area.shape
        bank = view(self.garden, rect)
        assert bank.all(), rect
        v, u = np.ogrid[:h, :w]
        a, b = np.minimum(u, w - 1 - u), np.minimum(v, h - 1 - v)
        cut = min(28, min(w, h) // 4)
        edge = np.minimum(np.minimum(a, b), (a + b - cut) * 2 // 3)
        bank[edge >= 0] = False
        for k, name in enumerate(('paver', 'tile', 'tile', 'plank', 'plank', 'oak', 'slate', 'white')):
            area[edge == k] = self.profile(name)
        area[(edge == 6) & ((u + v) % 15 == 0)] = self.profile('sea')
        for k, bed, color in [
            (8, ('jade',), 0x6FC4BF),
            (11, ('water', 'jade'), 0x4BADAF),
            (16, ('water', 'water', 'slate'), 0x30879D),
            (23, ('water',) * 4 + ('slate',), 0x266C86),
        ]:
            area[edge >= k] = self.profile('water', below=bed, color=color)
        water = view(self.water, rect)
        water[:] = edge >= 8
        wide = w >= h
        along = u if wide else v
        length = max(w, h)
        across = b if wide else a
        if length >= 135:
            cross = np.broadcast_to(abs(along - length // (3 if i % 2 else 2)), area.shape)
            for width, name in [(5, 'white'), (4, 'slate'), (3, 'plank'), (1, 'oak')]:
                area[cross <= width] = self.profile(name)
            area[(cross == 4) & (across % 12 == 1)] = self.profile('warm')
            water[cross <= 5] = False
        if min(w, h) >= 96 or (abs(x) < 345 and abs(z) < 345):
            # Each large basin has an off-axis garden reached via one timber pier.
            # Vary both the aspect and handedness, without disturbing the crossing.
            deep = min(w, h)
            center = round(length * (0.72 if length >= 135 else 0.5))
            radius = min(27, deep // 6)
            side = deep // 2
            tx, tz = (center, side) if wide else (side, center)
            U, V = (u - tx, v - tz) if wide else (v - tz, u - tx)
            sign = 1 if i % 2 else -1
            outer = (U / (radius * 1.13)) ** 2 + (V / radius) ** 2
            for r, material in (
                (1, 'white'),
                (0.90, 'slate'),
                (0.85, 'plank'),
                (0.61, 'oak'),
                (0.50, 'grass'),
                (0.32, 'moss'),
            ):
                area[outer <= r] = self.profile(material)
            for half, key in ((3, 'white'), (2, 'plank'), (1, 'oak')):
                deck = (abs(U) <= half) & (V * sign >= 0)
                area[deck] = self.profile(key)
                water[deck] = False
            area[(abs(U) == 3) & (V * sign >= 0) & (V % 7 == 0)] = self.profile('sea')
            water[outer <= 1] = False
            self.islands.append((x + tx, z + tz, wide, sign, radius))
        for k in range(cut + 16, length - cut - 15, 52):
            if length >= 135 and abs(k - length // (3 if i % 2 else 2)) <= 13:
                continue
            if self.islands and (min(w, h) >= 96 or (abs(x) < 345 and abs(z) < 345)) and abs(k - center) < 11:
                continue
            if wide:
                self.quays.extend([(x + k, z + 4, 2), (x + k, Z - 4, 0)])
            else:
                self.quays.extend([(x + 4, z + k, 1), (X - 4, z + k, 3)])

    def avenues(self, plan):
        directions = [np.zeros_like(self.floor), np.zeros_like(self.floor)]
        for x, z, X, Z, r in plan['streets']:
            box = expand(bounds((x, z), (X, Z)), r)
            layer = view(directions[int(x == X)], box)
            np.maximum(layer, r, out=layer)
        cross = (directions[0] > 0) & (directions[1] > 0)
        main = (directions[0] >= 8) & (directions[1] >= 8)
        for x, z, X, Z, r in sorted(plan['streets'], key=lambda p: p[-1]):
            box = expand(bounds((x, z), (X, Z)), r)
            road = view(self.floor, box)
            junc = view(cross, box)
            if x == X:
                road, junc = road.T, junc.T
            _, w = road.shape
            u = np.arange(w)
            for k in range(-r, r + 1):
                t = abs(k)
                row = road[k + r]
                here = ~junc[k + r]
                if r < 5:
                    row[:] = self.profile('tile' if t < r else 'paver')
                    if t == r:
                        row[here & (u % 14 == 2)] = self.profile('sea')
                    continue
                curb = r - (4 if r >= 10 else 2 if r >= 7 else 1)
                if t > curb:
                    row[:] = self.profile('tile' if t < r else 'kerb')
                    if t == r:
                        row[here & (u % 12 == 0)] = self.profile('warm')
                elif t == curb:
                    row[:] = self.profile('white')
                else:
                    row[:] = self.profile('asphalt')
                    if t == 0:
                        row[here & (u % 8 < 4)] = self.profile('lane')
                    if r >= 10 and t == 4:
                        row[here & (u % 9 < 3)] = self.profile('chalk')
                    if r == 12 and t <= 1:
                        row[here] = self.profile('moss' if not t else 'jade')
                        if not t:
                            row[here & (u % 10 == 0)] = self.profile('sea')
        self.roads[:] = (directions[0] > 0) | (directions[1] > 0)
        self.floor[cross] = self.profile('asphalt')
        self.floor[main] = self.profile('slate')
        # Flush luminous traffic islands. Mark crosswalks outside the intersection itself.
        labels, _ = ndimage.label(main)
        for rs, cs in ndimage.find_objects(labels):
            x, z = (cs.start + cs.stop) // 2, (rs.start + rs.stop) // 2
            r = min(cs.stop - cs.start, rs.stop - rs.start) // 2
            zz, xx = np.ogrid[-r : r + 1, -r : r + 1]
            rr = xx * xx + zz * zz
            a = self.floor[z - r : z + r + 1, x - r : x + r + 1]
            a[rr <= (r - 2) ** 2] = self.profile('white')
            a[rr <= (r - 3) ** 2] = self.profile('jade')
            a[rr <= (r - 4) ** 2] = self.profile('paver')
            a[rr <= 4] = self.profile('sea')
            for n in range(4):
                for offset in range(-5, 6, 2):
                    for k in range(r + 2, r + 5):
                        du, dv = turn(offset, k, n)
                        if self.roads[z + dv, x + du]:
                            self.floor[z + dv, x + du] = self.profile('chalk')
        for plot in plan['plots']:
            assert not view(self.roads, plot['courtBounds']).any(), ('street', plot['id'])
        assert not (self.roads & self.water).any(), 'street over water'

    def entrances(self, plan):
        def connect(x, z, n, r, tag):
            dx, dz = turn(0, -1, n)
            px, pz = x, z
            while not self.roads[pz + self.half, px + self.half]:
                px += dx
                pz += dz
                assert max(abs(px), abs(pz)) < self.half, tag
            box = bounds((x + dz * r, z + dx * r), (px - dz * r, pz - dx * r))
            assert not view(self.water, box).any(), ('approach', tag)
            self.rect(box, 'kerb')
            self.rect(
                bounds((x + dz * (r - 1), z + dx * (r - 1)), (px - dz * (r - 1), pz - dx * (r - 1))), 'tile'
            )
            self.rect(bounds((x, z), (px, pz)), 'white')
            view(self.roads, box)[:] = True

        for p in plan['plots']:
            n = FACES.index(p['upwardsFacing'] if p['frontFacing'] == 'down' else p['frontFacing'])
            connect(*p['forecourt'], n, 6 if max(p['size']) >= 95 else 3, p['id'])
        for i, p in enumerate(plan['workshops']):
            x, z, w, d = [p[k] for k in ('x', 'z', 'width', 'depth')]
            pad = (x, z, x + w - 1, z + d - 1)
            edge = expand(pad, 6)
            assert view(self.garden, pad).all()
            view(self.garden, edge)[:] = False
            for inset, name in [(6, 'paver'), (5, 'tile'), (2, 'slate'), (1, 'jade'), (0, 'tile')]:
                self.rect(expand(pad, inset), name)
            for xx in range(x + 6, x + w, 12):
                self.rect((xx, z, xx, z + d - 1), 'kerb')
                for zz in range(z + 6, z + d, 12):
                    self.rect((xx, zz, xx, zz), 'sea')
            connect(*p['forecourt'], (i + 1) % 4, 4, 'workshop')
        for p in plan['plots']:
            x, z = p['x'], p['z']
            assert not view(self.roads, (x - 1, z - 1, x + p['size'][0], z + p['size'][2])).any(), p['id']

    def architecture(self, plan):
        scene = decorate(self, plan)
        for i, (x, z, wide, sign, radius) in enumerate(self.islands):
            # Keep every tree crown within the island and the pier free to walk.
            n = (0 if wide else 3) + (2 if sign < 0 else 0)

            def plant(kind, u, v, x=x, z=z, n=n):
                dx, dz = turn(u, v, n)
                scene['instances'].append(dict(template=kind, x=x + dx, z=z + dz, y=0, rotation=(n % 4) * 90))

            plant(('birch', 'linden', 'azalea')[i % 3], 0, -3)
            if radius >= 16:
                for s in (-1, 1):
                    plant('azalea', s * (radius // 2), -2)
                    plant('bench', s * 7, 5)
                    plant('blade', s * 5, 10)
        palette = scene['palette']
        palette.update(cable=state('slate'), tray=state('white'), air=state('air'), strip=state('sea'))

        # Continuous basement with a solid outer wall and six clear service levels.
        def box(name, *coords):
            scene['shapes'].append(dict(type='box', material=name, bounds=list(coords)))

        box('tray', -80, -8, -80, 79, -1, 79)
        box('air', -78, -7, -78, 77, -2, 77)
        for k in range(-72, 74, 12):
            box('cable', k, -8, -78, k, -8, 77)
            box('cable', -78, -8, k, 77, -8, k)
            box('strip', k, -1, -78, k, -1, 77)
            for i in (-1, 1):
                if abs(k) > 12:
                    box('tray', k, -7, 36 * i, k, -2, 36 * i)
        scene['previewColors'] = {k: SWATCH[v.split(':')[1].split('[')[0]] for k, v in palette.items()}
        return dict(
            schemaVersion=1,
            physicalSigns=False,
            authoritativeSurface=True,
            groundMap=dict(
                resource='/data/gtl_enhancedcore/worldgen/' + PRESET + '.ground.gz',
                seed=11027,
                profiles=self.profiles,
            ),
            scene=scene,
        )

    def encode(self):
        n = len(self.floor)
        stream = io.BytesIO()
        with gzip.GzipFile(fileobj=stream, mode='wb', compresslevel=7, mtime=0) as f:
            f.write(struct.pack('>4sIII', b'WLG1', n, n, len(self.profiles)))
            f.write(self.floor.tobytes())
            f.write(struct.pack('>I', 0))
        return stream.getvalue()
