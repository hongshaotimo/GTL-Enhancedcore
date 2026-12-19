"""Render the new Natural Woodland layout from the current machine survey and requested copies."""
import argparse
from collections import Counter
from dataclasses import dataclass, field
import json
from pathlib import Path
from random import Random

from generate_woodland_lakes_v2 import (
    WORLDGEN, Scene, centered, contains, encode, expanded, footprint, overlaps,
)
from generate_woodland_lakes_v2_rebuilt import Exclusions, circle
from generate_woodland_lakes_v2_refined import shape_bounds

ROOT = Path(__file__).resolve().parents[1]
PRESET = 'natural_woodland_v1'
FIXTURE = ROOT / 'tools/fixtures/natural_woodland_machines.json'
ISLAND = (-1000, -1000, 999, 999)
HUB = (-80, -80, 79, 79)
RING = 953
INNER = 159
QUADRANTS = ((-1, 1), (1, 1), (-1, -1), (1, -1))
STAGES = ('early', 'mid', 'late')
AXES = {d: axis for axis, directions in enumerate(('east west', 'up down', 'north south')) for d in directions.split()}
LAKES = ((-467, -89, 133, 45, .7), (467, -90, 147, 44, 1.6),
         (-645, 87, 162, 51, 3.5), (631, 87, 150, 47, 5.2))
PALETTE = {
    'moss': ('moss_block', 0x788547), 'paving': ('andesite', 0x90928b),
    'asphalt': ('gray_concrete', 0x52565a), 'curb': ('smooth_stone', 0xb4b7b0),
    'stone': ('stone_bricks', 0x92918a), 'path': ('coarse_dirt', 0x9b805f),
    'pad': ('polished_andesite', 0xa1a49e), 'dark': ('deepslate_bricks', 0x4f5351),
    'light': ('ochre_froglight', 0xe2bd78), 'line': ('light_gray_concrete', 0xb1b5ad),
    'ochre': ('yellow_terracotta', 0xc09351), 'brick': ('mud_bricks', 0xa18a6d),
    'copper': ('waxed_weathered_cut_copper', 0x6b9c87), 'wood': ('stripped_dark_oak_log[axis=y]', 0x604a35),
    'beam': ('stripped_dark_oak_log[axis=x]', 0x665039), 'wood_floor': ('spruce_planks', 0x937550),
    'slab': ('spruce_slab[type=bottom]', 0x947550), 'lantern': ('lantern[hanging=true]', 0xe7ad57),
    'gravel': ('mossy_cobblestone', 0x879078), 'lakebed': ('tuff', 0x666d63),
    'water': ('water', 0x4c858c), 'root': ('rooted_dirt', 0x80674a), 'soil': ('podzol', 0x655138),
    'grass': ('grass_block', 0x7a8a54), 'spruce_wood': ('spruce_log[axis=y]', 0x705a3f),
    'birch_wood': ('birch_log[axis=y]', 0xc1b9a6),
    'oak_leaf': ('oak_leaves[persistent=true]', 0x587643),
    'spruce_leaf': ('spruce_leaves[persistent=true]', 0x456546),
    'dark_leaf': ('dark_oak_leaves[persistent=true]', 0x3e6040),
    'birch_leaf': ('birch_leaves[persistent=true]', 0x859751),
    'azalea': ('flowering_azalea_leaves[persistent=true]', 0x7c925c),
    'fern': ('fern', 0x819854), 'flower': ('azure_bluet', 0xb6bea9),
}
ACCENT = {'steam': 'ochre', 'logistics': 'ochre', 'ore': 'brick', 'metallurgy': 'brick',
          'chemistry': 'copper', 'biology': 'copper', 'energy': 'ochre', 'space': 'dark', 'cosmic': 'dark'}


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def union(bounds):
    return [min(b[i] for b in bounds) for i in range(3)] + [max(b[i] for b in bounds) for i in range(3, 6)]


def size(bounds):
    return [bounds[i + 3] - bounds[i] + 1 for i in range(3)]


def translate(bounds, offset):
    return [value + offset[i % 3] for i, value in enumerate(bounds)]


def reservations(spec):
    survey = spec['survey']
    for row in spec['order']:
        machine = survey[row['id']]
        members = row.get('variants', [row['id']])
        bodies = []
        for member in members:
            geometry = survey[member]
            tiers = geometry.get('tiers')
            bodies.append(tiers[str(max(map(int, tiers)))] if tiers else geometry['bounds'])
        # The preview can show one of several compatible modules at the same connector.
        # Reserve their union, but use only that connector's default marker.
        modules = {}
        for entry in machine.get('modules', []):
            pos = tuple(entry['controller'])
            if AXES[entry['front']] == AXES[entry['up']]:
                raise ValueError(f"Invalid module orientation: {row['id']} at {pos}")
            bodies.append(translate(entry['bounds'], pos))
            bodies.extend(translate(alt['bounds'], pos) for alt in entry.get('alternatives', []))
            if pos in modules:
                modules[pos].setdefault('alternatives', []).append({k: v for k, v in entry.items() if k != 'controller'})
            else:
                modules[pos] = dict(entry, alternatives=list(entry.get('alternatives', [])))
        if 'slots' in machine and set(map(tuple, machine['slots'])) != modules.keys():
            raise ValueError(f"Module survey and host scan positions differ: {row['id']}")
        envelope = union(bodies)
        metadata = {k: v for k, v in row.items() if k != 'variants'}
        if len(members) > 1:
            metadata['memberIds'] = members
        yield dict(metadata, size=size(envelope), groundOffset=[-n for n in envelope[:3]],
                   patternResource='runtime:' + row['id'],
                   displayNameKey=row.get('displayNameKey', machine['key']),
                   **({'modules': list(modules.values())} if modules else {}))


@dataclass(frozen=True)
class Site:
    machine: dict
    slot: int

    @property
    def large(self):
        w, h, d = self.machine['size']
        return max(w, h, d) >= 100 or w * d >= 4400 or bool(self.machine.get('modules'))

    @property
    def side(self):
        return 15 if self.large else 9 if self.machine['stage'] == 'late' else 6

    @property
    def front(self):
        return 33 if self.large else 21 if self.machine['stage'] == 'late' else 15

    @property
    def width(self):
        return self.machine['size'][0] + 2 * self.side

    @property
    def depth(self):
        return self.machine['size'][2] + self.front + (10 if self.large else 5)


@dataclass
class Row:
    stage: str
    sites: list[Site] = field(default_factory=list)
    span: int = 0
    depth: int = 0

    @property
    def pitch(self):
        return self.depth + 24

    def add(self, site):
        self.sites.append(site)
        self.span += site.width + 4
        self.depth = max(self.depth, site.depth)


def arrange(catalog):
    rows = []
    width = RING - 60
    for phase in STAGES:
        sites = [Site(m, i) for m in catalog if m['stage'] == phase for i in range(m['copies'])]
        shelves = []
        for site in sorted(sites, key=lambda s: (-s.depth, -s.width, s.machine['theme'], s.machine['id'])):
            fits = [row for row in shelves if row.span + site.width + 4 <= width]
            if fits:
                row = min(fits, key=lambda r: (r.depth - site.depth, width - r.span - site.width))
            else:
                row = Row(phase)
                shelves.append(row)
            row.add(site)
        rows.extend(shelves)
    quadrants = {sign: [] for sign in QUADRANTS}
    for row in sorted(rows, key=lambda r: (-r.pitch, STAGES.index(r.stage))):
        sign = min(QUADRANTS, key=lambda q: sum(r.pitch for r in quadrants[q]))
        quadrants[sign].append(row)
    for (sx, sz), quadrant in quadrants.items():
        used = INNER
        for row in sorted(quadrant, key=lambda r: (STAGES.index(r.stage), r.depth)):
            street = used + 8 if sz > 0 else -(used + row.depth + 8)
            court_z = street + 10
            x = 28
            for site in sorted(row.sites, key=lambda s: (s.machine['theme'], s.machine['id'], s.slot)):
                court_x = x if sx > 0 else -x - site.width + 1
                yield sx, street, site, footprint(court_x, court_z, site.width, site.depth)
                x += site.width + 4
            used += row.pitch
        if used >= RING - 15:
            raise ValueError(f'Row depths cannot fit inside the perimeter in {(sx, sz)}: {used}')


class Park(Scene):
    def __init__(self):
        super().__init__()
        self.rng = Random(127819)
        self.templates = {}
        self.setbacks = Exclusions()
        self.reservations = Exclusions()
        self.approaches = Exclusions()
        self.paths = Exclusions()
        self.add_templates()

    def add_templates(self):
        for height in (11, 16, 22):
            for species in ('birch', 'fir', 'oak'):
                tree = Scene()
                tree.tree(0, 0, height, species)
                self.templates[f'{species}-{height}'] = tree.shapes
        lamp = Scene()
        lamp.box(centered(0, 0, 0), 1, 1, 'dark')
        lamp.box(centered(0, 0, 0), 2, 5, 'wood')
        lamp.box(centered(0, 0, 1, 0), 6, 6, 'beam')
        for dx in (-1, 1):
            lamp.box(centered(dx, 0, 0), 5, 5, 'lantern')
        self.templates['streetlamp'] = lamp.shapes

    def grove_tree(self, x, z, height, species):
        key = f'{species}-{height}'
        bounds = centered(x, z, height)
        if not contains(ISLAND, bounds) or self.setbacks.hits(bounds):
            return
        self.instances.append(dict(template=key, x=x, y=0, z=z, rotation=0))
        self.setbacks.add(centered(x, z, max(3, height // 3)))

    def court(self, site, court, street):
        machine = site.machine
        left, near, right, far = court
        x, z = left + site.side, near + site.front
        w, _, d = machine['size']
        work = footprint(x, z, w, d)
        cx = x + w // 2
        tint = ACCENT.get(machine['theme'], 'stone')
        if self.reservations.hits(work) or self.paths.hits(work):
            raise ValueError(f"Site overlaps a production yard or road: {machine['id']}")
        self.reservations.add(work)
        self.setbacks.add(expanded(court, 3))
        self.approaches.add((cx - 2, street, cx + 2, z - 1))
        self.box(court, 0, 0, 'moss')
        self.box(expanded(work, 3), 0, 0, tint)
        self.box(expanded(work, 2), 0, 0, 'pad')
        self.box((left + 3, near, right - 3, z - 4), 0, 0, 'paving')
        self.box((cx - 3, street + 8, cx + 3, z - 1), 0, 0, 'pad')
        for edge in (left + 2, right - 2):
            self.box((edge, near + 2, edge, far - 1), 0, 0, tint)
            if site.large:
                self.box(centered(edge, near + 6, 1), 1, 2, 'dark')
                self.box(centered(edge, near + 6, 0), 3, 6, 'wood')
                self.box(centered(edge, near + 6, 0), 7, 7, 'light')
                self.box(centered(edge, near + 6, 1), 8, 8, tint)
                for pz in range(z + 9, far - 3, 20):
                    self.box(centered(edge, pz, 1, 5), 0, 0, 'root')
                    self.box(centered(edge, pz, 1, 4), 1, 1, 'azalea')
            else:
                self.box(centered(edge, near + 4, 0), 1, 1, 'stone')
                self.box(centered(edge, near + 4, 0), 2, 2, 'light')
        dx, dy, dz = machine['groundOffset']
        controller = [x + dx, 1 + dy, z + dz]
        q = dict(id=machine['id'], stage=machine['stage'], x=x, z=z, slotIndex=site.slot,
                 controller=controller, forecourt=[cx, z - 3], courtBounds=court)
        if machine.get('modules'):
            host = f"{machine['id']}#{site.slot + 1}"
            q['controllerMarkers'] = [dict(id=m['id'], host=host, slot=i + 1,
                                          controller=[c + n for c, n in zip(controller, m['controller'])],
                                          size=size(m['bounds']), bounds=translate(translate(m['bounds'], m['controller']), controller),
                                          frontFacing=m['front'], upwardsFacing=m['up'])
                                      for i, m in enumerate(machine['modules'])]
        return q

    def hub(self):
        self.setbacks.add(expanded(HUB, 6))
        self.box(HUB, 0, 0, 'paving')
        self.disk(0, 0, 32, 0, 0, 'stone')
        self.disk(0, 0, 23, 0, 0, 'copper')
        self.disk(0, 0, 21, 0, 0, 'pad')
        for sign in (-1, 1):
            self.box((-7, min(sign * 16, sign * 80), 7, max(sign * 16, sign * 80)), 0, 0, 'pad')
            self.box((min(sign * 16, sign * 80), -7, max(sign * 16, sign * 80), 7), 0, 0, 'pad')
            for zsign in (-1, 1):
                x, z = sign * 52, zsign * 52
                self.box(centered(x, z, 22), 0, 0, 'curb')
                self.box(centered(x, z, 20), 0, 0, 'root')
                self.tree(x - 6, z - 3, 18, 'oak')
                self.tree(x + 9, z + 7, 13, 'birch')
                self.seat(x, z - 17)
                self.lamp(x + 10, z - 16)
        for x, z in ((-12, -12), (12, -12), (-12, 12), (12, 12)):
            self.box(centered(x, z, 1), 0, 0, 'light')

    def seat(self, x, z):
        for dx in (-2, 2):
            self.box(centered(x + dx, z, 0), 1, 1, 'dark')
        self.box(centered(x, z, 2, 0), 2, 2, 'slab')

    def yards(self):
        halls = []
        for i, (sx, sz) in enumerate(QUADRANTS, 1):
            x, z = sx * 203, sz * 80
            rect = centered(x, z, 68, 66)
            pad = footprint(x - 64, z - 64, 128, 128)
            self.reservations.add(pad)
            self.setbacks.add(expanded(rect, 6))
            self.box(rect, 0, 0, 'stone')
            self.box(pad, 0, 0, 'pad')
            self.box((x - 5, min(z, 0), x + 5, max(z, 0)), 0, 0, 'paving')
            for px in (rect[0] + 2, rect[2] - 2):
                self.box(centered(px, z - 49, 0), 1, 4, 'wood')
                self.box(centered(px, z - 49, 0), 5, 5, 'light')
            halls.append(dict(id=f'shared-{i}', department='precision', stage=STAGES[min(i - 1, 2)],
                              x=rect[0], z=rect[1], width=137, depth=133, clearHeight=20,
                              variant=0, outdoor=True, shared=True, entranceFacing='north' if sz > 0 else 'south',
                              productionBounds=pad))
        return halls

    def lakeside(self, x, z, rx, rz, phase):
        def shore(dx, dz):
            return list(circle(x, z, rx + dx, rz + dz, phase=phase, irregular=True))
        self.setbacks.add(centered(x, z, rx + 24, rz + 13))
        self.polygon(shore(8, 5), -2, 0, 'gravel')
        self.polygon(shore(0, 0), -4, -1, 'lakebed')
        self.polygon(shore(-13, -7), -5, -4, 'lakebed')
        self.polygon(shore(0, 0), -2, 0, 'water')
        self.polygon(shore(-13, -7), -4, -3, 'water')
        sign = 1 if z > 0 else -1
        approach = x - rx // 3
        planks = (approach - 3, z - rz - 7, approach + 3, z + rz + 7)
        self.path([(approach - 22, sign * 11), (approach - 22, z - sign * (rz + 11)),
                   (approach, z - sign * (rz + 7))], 3, 'path')
        self.box(planks, 0, 0, 'wood_floor')
        # Set the low bridge rails outside the seven-block travel lane.
        for side in (-4, 4):
            self.box((approach + side, planks[1] + 7, approach + side, planks[3] - 7), 1, 1, 'slab')
        landing = z + sign * (rz + 2)
        self.box(centered(approach, landing, 11, 7), 0, 0, 'wood_floor')
        self.seat(approach + 7, landing)
        self.lamp(approach - 8, landing)
        for k in range(planks[1] + 6, planks[3] - 5, 9):
            for side in (-4, 4):
                self.box(centered(approach + side, k, 0), -4, 1, 'wood')
        self.landmarks.append(dict(id=f'lake-{len(self.landmarks)+1}', center=[x, z], look=[approach, landing]))

    def plant(self):
        for z in range(-929, 930, 19):
            for x in range(-929, 930, 19):
                x1, z1 = x + self.rng.randint(-7, 7), z + self.rng.randint(-7, 7)
                if self.rng.random() < (.49 if abs(z1) < INNER else .16):
                    species = self.rng.choice(('fir', 'fir', 'oak', 'birch', 'oak'))
                    self.grove_tree(x1, z1, self.rng.choice((11, 11, 16, 22)), species)
        for z in (-138, 138):
            for x in range(-910, 911, 29):
                p = centered(x, z, 3, 2)
                if abs(x) < 30 or self.setbacks.hits(p):
                    continue
                self.box(p, 0, 0, 'root')
                self.box(centered(x, z, 2, 1), 1, 1, 'fern' if x % 2 else 'flower')

    def architecture(self):
        used = {s['material'] for s in self.shapes}
        used.update(s['material'] for t in self.templates.values() for s in t)
        return dict(schemaVersion=1, physicalSigns=False, authoritativeSurface=True,
                    scene=dict(palette={k: 'minecraft:' + PALETTE[k][0] for k in sorted(used)},
                               previewColors={k: PALETTE[k][1] for k in sorted(used)},
                               templates=self.templates, instances=self.instances, shapes=self.shapes))


def check_scene(park):
    shape_groups = [(None, park.shapes), *((i, park.templates[i['template']]) for i in park.instances)]
    for instance, shapes in shape_groups:
        for s in shapes:
            rect, low, high = shape_bounds(s, instance)
            if not contains(ISLAND, rect):
                raise ValueError(f'Decoration outside island: {rect}')
            if high > 0 and (park.reservations.hits(rect) or park.approaches.hits(rect)):
                raise ValueError(f'Decoration blocks a site or arrival: {rect}, {s["material"]}')
            if s['material'] == 'water' and (park.reservations.hits(rect) or park.paths.hits(rect)):
                raise ValueError(f'Lake intersects an industrial court or road: {rect}')


def build(spec):
    machines = list(reservations(spec))
    park = Park()
    layout = list(arrange(machines))
    park.road(0, -RING, 0, RING, 10, 'main')
    park.road(-RING, 0, RING, 0, 10, 'main')
    for sign in (-1, 1):
        park.road(sign * RING, -RING, sign * RING, RING, 7, 'ring')
        park.road(-RING, sign * RING, RING, sign * RING, 7, 'ring')
    for sx, street in sorted({(sx, street) for sx, street, _, _ in layout}):
        a, b = sorted((0, sx * RING))
        park.road(a, street, b, street, 5, 'local')
    for x, z, u, v, half, _ in park.roads:
        # Tree canopies stay out of both carriageways and their lit verges.
        park.setbacks.add(expanded((x, z, u, v), half + 7))
        park.paths.add(expanded((x, z, u, v), half))
    park.road_layers()
    park.hub()
    halls = park.yards()
    plots = [park.court(site, rect, street) for _, street, site, rect in layout]
    for lake in LAKES:
        park.lakeside(*lake)
    park.plant()
    check_scene(park)
    ordered = {m['id']: i for i, m in enumerate(machines)}
    plots.sort(key=lambda p: (ordered[p['id']], p['slotIndex']))
    if Counter(p['id'] for p in plots) != {m['id']: m['copies'] for m in machines}:
        raise ValueError('Site counts do not match the requested schedule')
    for i, p in enumerate(plots):
        if any(overlaps(p['courtBounds'], other['courtBounds']) for other in plots[:i]):
            raise ValueError(f'Overlapping courts: {p["id"]}')
    anchors = [tuple(m['controller']) for p in plots for m in [p, *p.get('controllerMarkers', [])]]
    if len(anchors) != len(set(anchors)):
        raise ValueError('Duplicate controller positions')
    height = max(m['size'][1] for m in machines)
    return {
        'machines': dict(schemaVersion=3, reservations=machines, effectiveSharedIds=[]),
        'layout': dict(schemaVersion=1, bounds=ISLAND, aeBounds=HUB, halls=halls, plots=plots,
                       maxStructureHeight=height, landmarks=park.landmarks),
        'architecture': park.architecture(),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    for role, data in build(read(FIXTURE)).items():
        path = WORLDGEN / f'{PRESET}_{role}.json'
        text = encode(data) + '\n'
        if args.check:
            if path.read_text(encoding='utf-8') != text:
                raise SystemExit(f'Generated resource differs: {path.name}')
        else:
            path.write_text(text, encoding='utf-8', newline='\n')


if __name__ == '__main__':
    main()
