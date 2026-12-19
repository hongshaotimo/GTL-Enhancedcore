"""Align every woodland entrance, fitted court and pedestrian approach without moving machines."""
import argparse
import copy
import math
from collections import deque
from pathlib import Path

from detail_natural_woodland import BIO, FORGE, HEART, ORE, Details
from refine_natural_woodland import BOUNDS, Grounds, expand, original_plan, turn_bounds
from revise_natural_woodland import WORLDGEN, encode, footprint, read

PRESET = 'natural_woodland_v8'


def corridor(width, large=False):
    """Match the facade's block/half-block centre with a symmetric odd/even lane."""
    span = (7 if large else 5) if width % 2 else (6 if large else 4)
    low = (width - span) // 2
    return low, low + span - 1


def bounds_of(walk):
    low = walk['axis'] - walk['halfWidth'] + int(walk.get('centered', False))
    high = walk['axis'] + walk['halfWidth'] - 1
    return (low, walk['start'], high, walk['end']) if walk['vertical'] else (
        walk['start'], low, walk['end'], high)


class AlignedDetails(Details):
    def __init__(self, scene):
        super().__init__(scene)
        self.templates, self.instances, self.shapes = {}, [], []
        self.target = self.shapes
        self.fixture = None
        self.serial = 0
        self.removed_fixtures = 0
        self.portals = 0

    def shape(self, *args, **kwargs):
        super().shape(*args, **kwargs)
        if self.fixture is not None:
            self.target[-1]['_fixture'] = self.fixture

    def grouped(self, kind, function, *args, **kwargs):
        self.serial += 1
        prior, self.fixture = self.fixture, f'{kind}_{self.serial}'
        function(self, *args, **kwargs)
        self.fixture = prior

    def planter(self, *args, **kwargs):
        self.grouped('planter', Grounds.planter, *args, **kwargs)

    def seat(self, *args, **kwargs):
        self.grouped('seat', Grounds.seat, *args, **kwargs)

    def tree(self, *args, **kwargs):
        self.grouped('tree', Grounds.tree, *args, **kwargs)

    def bollard(self, *args, **kwargs):
        self.grouped('light', Grounds.bollard, *args, **kwargs)

    def rail(self, *args, **kwargs):
        self.grouped('rail', Grounds.rail, *args, **kwargs)

    def align(self, plot, instance, machine):
        self.begin(plot, instance)
        w, d, margin = self.width, self.depth, self.margin
        lo, hi = corridor(w, max(w, d) >= 70)
        ax, _, _ = self.controller
        # Retire the old controller-offset apron and its fixed-width porch as whole objects.
        old_posts = ([0, 1, -4, 0, 5, -4], [w-1, 1, -4, w-1, 5, -4])
        old_roof = [0, 6, -4, w-1, 6, -3]
        had_portal = any(s['bounds'] == old_roof and s['material'] in ('slab', 'wood_slab')
                         for s in self.target)
        self.target = [s for s in self.target if not (
            s['bounds'] in old_posts and s['material'] in ('wall', 'trunk')
            or s['bounds'] == old_roof and s['material'] in ('slab', 'wood_slab')
            or s['bounds'] == [ax-2, 0, -margin, ax+2, 0, -1] and s['material'] == 'pale')]
        # Keep v7's removal of isolated parking stripes, including when regenerating the old yard.
        self.target = [s for s in self.target if not (
            s['type'] == 'box' and s['material'] == 'pale'
            and s['bounds'][1] == s['bounds'][4] == 0
            and 0 <= s['bounds'][0] <= s['bounds'][3] < w
            and 0 <= s['bounds'][2] <= s['bounds'][5] < d
            and s['bounds'][5]-s['bounds'][2] == 2
            and s['bounds'][3]-s['bounds'][0] <= 18)]
        for shape in self.target:
            b = shape['bounds']
            if shape['type'] != 'box' or b[1] != 0 or b[4] != 0:
                continue
            # Ellipse, cross and approach all share the actual facade centre, including even widths.
            if b[2] == -3 and b[5] == d+2 and b[3]-b[0] == 4:
                b[0], b[3] = lo, hi
            if b[0] == -3 and b[3] == w+2 and b[5]-b[2] == 4:
                b[2], b[5] = corridor(d, max(w, d) >= 70)
            if plot['id'] in (ORE, BIO, FORGE) and b[2] <= -margin and b[5] >= 1 and b[3]-b[0] <= 8:
                border = int(shape['material'] == 'gravel')
                b[0], b[3] = lo-border, hi+border
        # Mirror paired service aisles instead of independently rounding both sides.
        aisles = [s for s in self.target if s['type'] == 'box' and s['bounds'][1] == s['bounds'][4] == 0
                  and s['bounds'][2] == 2 and s['bounds'][5] == d-3
                  and s['bounds'][3]-s['bounds'][0] == 1 and 0 <= s['bounds'][0] < w]
        if len(aisles) == 2:
            left, right = sorted(aisles, key=lambda s: s['bounds'][0])
            right['bounds'][0], right['bounds'][3] = w-1-left['bounds'][3], w-1-left['bounds'][0]
        # A planter, tree or bench moves out as a whole; never erase only its trunk or one half.
        obstructing = {s['_fixture'] for s in self.target if '_fixture' in s
                       and s['bounds'][0] <= hi and s['bounds'][3] >= lo
                       and s['bounds'][2] <= -1 and s['bounds'][5] >= -margin
                       and s['bounds'][1] <= 5 and s['bounds'][4] >= 1}
        self.removed_fixtures += len(obstructing)
        self.target = [s for s in self.target if s.get('_fixture') not in obstructing]
        base = 'wood' if machine['theme'] == 'biology' else 'stone'
        self.box(lo-1, 0, -margin, hi+1, 0, -1, 'gravel')
        self.box(lo, 0, -margin, hi, 0, -1, base)
        # Low planted detail is cleared through head height, not just at the feet.
        self.box(lo, 1, -margin, hi, 5, -1, 'air')
        if not lo <= ax <= hi:
            self.box(min(lo, ax-1), 0, -2, max(hi, ax+1), 0, -1, base)
        if had_portal:
            self.portals += 1
            left, right = lo-2, hi+2
            biology = machine['theme'] == 'biology'
            for x in (left, right):
                self.box(x-1, 0, -5, x+1, 0, -3, 'shadow')
                self.box(x, 1, -4, x, 5, -4, 'trunk' if biology else 'wall')
            self.box(left-1, 6, -5, right+1, 6, -3, 'wood_slab' if biology else 'dark_slab')
            self.box(left, 6, -4, right, 6, -4, 'wood' if biology else 'copper')
            for x in (left+1, right-1):
                self.box(x, 5, -4, x, 5, -4, 'lantern[hanging=true]')
        self.finish(instance)


def approaches(layout, architecture, original):
    roads = [s for s in architecture['addWalks'] if s['halfWidth'] > 4]
    retained = [s for s in original['streets'] if s not in architecture['removeWalks']]
    lakes = {tuple(l['bounds'][k] for k in ('minX', 'minZ', 'maxX', 'maxZ'))
             for local in original['index'].values() for l in local['landscapes']
             if l['variant'] % 3 == 0 and min(l['bounds']['maxX']-l['bounds']['minX'],
                                             l['bounds']['maxZ']-l['bounds']['minZ']) >= 64}
    lakes.update(tuple(l['bounds'][k] for k in ('minX', 'minZ', 'maxX', 'maxZ'))
                 for l in architecture['addParks'] if l['variant'] % 3 == 0)
    obstacles = [p['courtBounds'] for p in layout['plots']] + list(lakes) + [tuple(layout['aeBounds'])]
    obstacles += [footprint(p['x'], p['z'], p['width'], p['depth']) for p in original['workshops']]
    step, low, high = 4, BOUNDS[0]+8, BOUNDS[2]-11
    blocked = set()
    for obstacle in obstacles:
        b = expand(obstacle, 3)
        for x in range(max(low, math.ceil(b[0]/step)*step), min(high, math.floor(b[2]/step)*step)+1, step):
            for z in range(max(low, math.ceil(b[1]/step)*step), min(high, math.floor(b[3]/step)*step)+1, step):
                blocked.add((x, z))
    parent = {}
    for road in [*roads, *retained]:
        b = bounds_of(road)
        for x in range(math.ceil(b[0]/step)*step, b[2]+1, step):
            for z in range(math.ceil(b[1]/step)*step, b[3]+1, step):
                if (x, z) not in blocked:
                    parent[x, z] = None
    queue = deque(parent)
    while queue:
        x, z = queue.popleft()
        for v in ((x-step, z), (x+step, z), (x, z-step), (x, z+step)):
            if v in parent or v in blocked or not (low <= v[0] <= high and low <= v[1] <= high):
                continue
            parent[v] = (x, z)
            queue.append(v)
    result, entries = roads.copy(), []
    for p in layout['plots']:
        front = p['frontFacing'] if p['frontFacing'] != 'down' else p['upwardsFacing']
        vertical = front in ('north', 'south')
        dimension = p['size'][0 if vertical else 2]
        start = p['x'] if vertical else p['z']
        centre2 = 2*start+dimension-1
        axis = math.ceil(centre2/2)
        lo, hi = corridor(dimension, max(p['size'][0], p['size'][2]) >= 70)
        span = hi-lo+1
        c = p['courtBounds']
        arrival = {'north': (axis, c[1]+2), 'south': (axis, c[3]-2),
                   'west': (c[0]+2, axis), 'east': (c[2]-2, axis)}[front]
        p['forecourt'] = list(arrival)
        for distance in (8, 12, 16, 6, 20, 24):
            gate = {'north': (axis, c[1]-distance), 'south': (axis, c[3]+distance),
                    'west': (c[0]-distance, axis), 'east': (c[2]+distance, axis)}[front]
            snapped = tuple(round(n/step)*step for n in gate)
            if snapped in parent:
                break
        else:
            raise ValueError(f'No public approach for {p["id"]}: {snapped}')
        bend = (gate[0], snapped[1]) if vertical else (snapped[0], gate[1])
        path = [arrival, gate, bend, snapped]
        at = snapped
        while parent[at] is not None:
            at = parent[at]
            path.append(at)
        clean = []
        for point in path:
            if clean and point == clean[-1]:
                continue
            if len(clean) > 1 and (clean[-2][0] == clean[-1][0] == point[0]
                                  or clean[-2][1] == clean[-1][1] == point[1]):
                clean[-1] = point
            else:
                clean.append(point)
        route = []
        for a, b in zip(clean, clean[1:]):
            vert = a[0] == b[0]
            assert vert or a[1] == b[1]
            along = 1 if vert else 0
            walk = dict(vertical=vert, axis=a[1-along], start=min(a[along], b[along]),
                        end=max(a[along], b[along]), halfWidth=(span+1)//2, centered=bool(span % 2))
            route.append(walk)
        result.extend(route)
        entries.append(dict(id=p['id'], slotIndex=p['slotIndex'], front=front, centre2=centre2,
                            width=span, route=route))
    return list({tuple(sorted(s.items())): s for s in result}.values()), entries


def build():
    layout = copy.deepcopy(read(WORLDGEN/'natural_woodland_v7_layout.json'))
    catalog = copy.deepcopy(read(WORLDGEN/'natural_woodland_v7_machines.json'))
    architecture = copy.deepcopy(read(WORLDGEN/'natural_woodland_v7_architecture.json'))
    machines = {m['id']: m for m in catalog['reservations']}
    scene = AlignedDetails(architecture['scene'])
    for i, plot in enumerate(layout['plots']):
        scene.yard(plot, machines[plot['id']], i)
        instance = scene.instances[-1]
        if plot['id'] in (ORE, BIO, FORGE):
            scene.begin(plot, instance, reset=True)
            {ORE: scene.ore, BIO: scene.biology, FORGE: scene.forge}[plot['id']]()
            scene.verge_cover()
            scene.finish(instance)
        elif plot['id'] == HEART:
            scene.begin(plot, instance)
            scene.heart_support(plot)
            scene.finish(instance)
        scene.align(plot, instance, machines[plot['id']])
        # The triangular grass corners also receive coherent groundcover, not bare cut-outs.
        scene.begin(plot, instance)
        scene.box(-scene.margin, 0, -scene.margin, scene.width-1+scene.margin, 0,
                  scene.depth-1+scene.margin, 'grass')
        scene.target.insert(0, scene.target.pop())
        scene.finish(instance)
    walks, entries = approaches(layout, architecture, original_plan())
    clearances = []
    for plot, instance, entry in zip(layout['plots'], scene.instances, entries):
        template = scene.templates[instance['template']]
        area = list(plot['courtBounds'])
        for shape in template:
            b = turn_bounds(shape['bounds'], instance['rotation']//90)
            b = [n+(instance['x'], instance['y'], instance['z'])[j % 3] for j, n in enumerate(b)]
            area = [min(area[0], b[0]), min(area[1], b[2]), max(area[2], b[3]), max(area[3], b[5])]
            # An entrance repair must not intrude into any native required-air or machine cell.
            if scene.palette[shape['material']] != 'minecraft:air':
                x, z = plot['x'], plot['z']
                w, h, d = plot['size']
                floor = 1+plot['elevation']
                assert not (b[0] < x+w and b[3] >= x and b[2] < z+d and b[5] >= z
                            and b[1] < floor+h and b[4] >= floor), (plot['id'], shape)
            shape.pop('_fixture', None)
        clearances.append(dict(zip(('minX', 'minZ', 'maxX', 'maxZ'), area)))
        first = entry['route'][0]
        assert 2*first['axis']-int(not first['centered']) == entry['centre2'], entry
    architecture.update(alignedGrounds=True, sceneryClearances=clearances, addWalks=walks, scene=scene.export())
    old = read(WORLDGEN/'natural_woodland_v7_layout.json')
    for before, after in zip(old['plots'], layout['plots']):
        assert {k:v for k,v in before.items() if k != 'forecourt'} == {k:v for k,v in after.items() if k != 'forecourt'}
    assert len(layout['plots']) == 216
    assert sum(len(p.get('controllerMarkers', [])) for p in layout['plots']) == 135
    assert not any('smooth_stone' in b for b in scene.palette.values())
    report = dict(preset=PRESET, retainedHorizontalPositions=True, sites=len(entries),
                  rebuiltPorches=scene.portals, removedObstructingFixtures=scene.removed_fixtures,
                  centeredEntrances=entries)
    return dict(machines=catalog, layout=layout, architecture=architecture), report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    parser.add_argument('--report', type=Path)
    args = parser.parse_args()
    data, report = build()
    for kind, value in data.items():
        path = WORLDGEN/f'{PRESET}_{kind}.json'
        content = encode(value)+'\n'
        if args.check:
            if path.read_text(encoding='utf-8') != content:
                raise SystemExit(f'Resource differs: {path.name}')
        else:
            path.write_text(content, encoding='utf-8', newline='\n')
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(encode(report)+'\n', encoding='utf-8')
    print(f'{PRESET}: {len(data["layout"]["plots"])} aligned entrances; machine positions retained')


if __name__ == '__main__':
    main()
