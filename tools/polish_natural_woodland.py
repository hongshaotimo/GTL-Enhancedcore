"""Fit shared gardens and connected paths around the existing woodland machine positions."""
import argparse
import copy
import math
from collections import deque
from pathlib import Path

from align_natural_woodland import AlignedDetails, bounds_of, corridor
from detail_natural_woodland import Details
from refine_natural_woodland import expand, machine_at, original_plan, turn_bounds
from revise_natural_woodland import WORLDGEN, encode, footprint, overlaps, read

PRESET = 'natural_woodland_v9'
DIRT_FORGE = 'gtceu:dimensionally_transcendent_dirt_forge'
GARDENS = [(x-56, z-28, x+55, z+27) for x in (-164, 164) for z in (-48, 48)]


def area_dict(bounds):
    return dict(zip(('minX', 'minZ', 'maxX', 'maxZ'), bounds))


def scene_extent(scene, instance):
    boxes = []
    for shape in scene.templates[instance['template']]:
        b = turn_bounds(shape['bounds'], instance['rotation']//90)
        boxes.append([n+(instance['x'], instance['y'], instance['z'])[j % 3] for j, n in enumerate(b)])
    return [min(b[0] for b in boxes), min(b[2] for b in boxes),
            max(b[3] for b in boxes), max(b[5] for b in boxes)]


class PolishedDetails(AlignedDetails):
    def __init__(self, scene):
        Details.__init__(self, scene)
        self.fixture, self.serial = None, 0
        self.removed_fixtures, self.portals = 0, 0

    def compact(self, plot, instance, machine):
        self.begin(plot, instance)
        w, d = self.width, self.depth
        lo, hi = corridor(w, max(w, d) >= 70)
        left, right = lo-2, hi+2
        roof = [left-1, 6, -5, right+1, 6, -3]
        has_portal = any(s['bounds'] == roof and s['material'] in ('dark_slab', 'wood_slab')
                         for s in self.target)
        if has_portal:
            old = ([left-1, 0, -5, left+1, 0, -3], [left, 1, -4, left, 5, -4],
                   [right-1, 0, -5, right+1, 0, -3], [right, 1, -4, right, 5, -4],
                   roof, [left, 6, -4, right, 6, -4],
                   [left+1, 5, -4, left+1, 5, -4], [right-1, 5, -4, right-1, 5, -4])
            self.target = [s for s in self.target if s['bounds'] not in old]
            biology = machine['theme'] == 'biology'
            for x in (left, right):
                self.box(x-1, 0, -5, x+1, 0, -3, 'gravel')
                self.box(x, 1, -4, x, 1, -4, 'wood' if biology else 'shadow')
                self.box(x, 2, -4, x, 5, -4, 'trunk' if biology else 'wall')
            # A single supported beam replaces the three-block-deep, heavy roof.
            self.box(left, 6, -4, right, 6, -4, 'wood' if biology else 'copper')
            self.box(left, 7, -4, right, 7, -4, 'wood_slab' if biology else 'dark_slab')
            for x in (left+1, right-1):
                self.box(x, 5, -4, x, 5, -4, 'lantern[hanging=true]')
        if max(w, d) < 20:
            # Tiny machines do not need two overlapping service stripes in their centre.
            self.target = [s for s in self.target if not (
                s['type'] == 'box' and s['bounds'][1] == s['bounds'][4] == 0
                and s['bounds'][2] == 2 and s['bounds'][5] == d-3
                and s['bounds'][3]-s['bounds'][0] == 1 and 0 <= s['bounds'][0] < w)]
            for s in self.target:
                if s['bounds'] in ([x, 4, 1, x, 4, 1] for x in (-4, w+3)):
                    s['material'] = self.material('lantern')
        if plot['id'] == DIRT_FORGE:
            # Echo the native brick kiln instead of giving this early machine a metal parking pad.
            self.target = [s for s in self.target if not (
                s['bounds'][1] == s['bounds'][4] == 0 and s['bounds'][2] == 2
                and s['bounds'][5] == d-3 and s['bounds'][3]-s['bounds'][0] == 1)]
            for shape in self.target:
                if shape['bounds'] == [-3, 0, -3, w+2, 0, d+2]:
                    shape['material'] = self.material('shadow')
                elif shape['bounds'] == [-1, 0, -1, w, 0, d]:
                    shape['material'] = self.material('minecraft:bricks')
            for x in (-6, w+5):
                for z in (8, d-9):
                    self.planter(x, z, 5, 'z')
                self.bollard(x, d//2, 'lantern')
        self.finish(instance)


def pond_site(garden, occupied):
    """Choose a complete pond and shore walk; never subtract little notches from an old lake."""
    x0, z0, x1, z1 = garden
    width, depth = x1-x0+1, z1-z0+1
    prefix = [[0]*(width+1) for _ in range(depth+1)]
    nearby = [expand(b, 2) for b in occupied if overlaps(expand(garden, 2), b)]
    for z in range(depth):
        run = 0
        for x in range(width):
            px, pz = x0+x, z0+z
            run += any(a <= px <= c and b <= pz <= d for a, b, c, d in nearby)
            prefix[z+1][x+1] = prefix[z][x+1]+run
    best = None
    for h in range(18, 45, 2):
        for w in range(18, 79, 2):
            for z in range(1, depth-h):
                for x in range(1, width-w):
                    if prefix[z+h][x+w]-prefix[z][x+w]-prefix[z+h][x]+prefix[z][x]:
                        continue
                    score = (w-8)*(h-8)*100-abs(2*x+w-width)-abs(2*z+h-depth)
                    if best is None or score > best[0]:
                        best = (score, (x0+x, z0+z, x0+x+w-1, z0+z+h-1))
    if best is None:
        raise ValueError(f'No intact shared garden pond fits {garden}')
    return best[1]


def merge_walks(walks):
    result = []
    for road in sorted(walks, key=lambda s: (s['vertical'], s['axis'], s['halfWidth'],
                                           s.get('centered', False), s['start'], s['end'])):
        if result and all(result[-1].get(k, False) == road.get(k, False)
                          for k in ('vertical', 'axis', 'halfWidth', 'centered')) \
                and road['start'] <= result[-1]['end']+1:
            result[-1]['end'] = max(result[-1]['end'], road['end'])
        else:
            result.append(dict(road))
    return result


def park_obstacles(architecture, original):
    parks = {tuple(l['bounds'][k] for k in ('minX', 'minZ', 'maxX', 'maxZ')): l['variant']
             for local in original['index'].values() for l in local['landscapes']
             if min(l['bounds']['maxX']-l['bounds']['minX'],
                    l['bounds']['maxZ']-l['bounds']['minZ']) >= 64}
    parks.update({tuple(l['bounds'][k] for k in ('minX', 'minZ', 'maxX', 'maxZ')): l['variant']
                  for l in architecture['addParks']})
    result = []
    for bounds, variant in parks.items():
        if variant % 3 == 0:
            result.append(bounds)
            continue
        x0, z0, x1, z1 = bounds
        cx, cz = (x0+x1)//2, (z0+z1)//2
        # Woods may contain paths, but their complete pavilion and tall lamps stay intact.
        result.append((cx-11, cz-11, cx+11, cz+11))
        vertical = z1-z0 >= x1-x0
        half_width, half_length = sorted(((x1-x0)//2, (z1-z0)//2))
        for along in range(15, half_length-8, 40):
            for a in (-1, 1):
                for b in (-1, 1):
                    across = a*(half_width-8)
                    x, z = (cx+across, cz+b*along) if vertical else (cx+b*along, cz+across)
                    result.append((x-1, z-1, x+1, z+1))
    return result


def route_entrances(layout, architecture, original, occupied, ponds=(), route_plots=True):
    roads = [s for s in architecture['addWalks'] if s['halfWidth'] > 4]
    # The hub promenade is a real destination, connected to both main avenues.
    hub = [dict(vertical=v, axis=a, start=-84, end=84, halfWidth=3, centered=True)
           for v in (True, False) for a in (-84, 84)]
    parks = park_obstacles(architecture, original)
    obstacles = [*occupied, *ponds, *parks, tuple(layout['aeBounds'])]
    obstacles += [footprint(w['x'], w['z'], w['width'], w['depth']) for w in original['workshops']]
    step, low, high = 4, layout['bounds'][0]+8, layout['bounds'][2]-11
    blocked = set()
    for box in obstacles:
        b = expand(box, 4)
        for x in range(max(low, math.ceil(b[0]/step)*step), min(high, math.floor(b[2]/step)*step)+1, step):
            for z in range(max(low, math.ceil(b[1]/step)*step), min(high, math.floor(b[3]/step)*step)+1, step):
                blocked.add((x, z))
    destinations = [*roads, *hub] if route_plots else architecture['addWalks']
    parent = {}
    for road in destinations:
        b = bounds_of(road)
        if road['halfWidth'] > 4:
            b = (b[0]+3, b[1]+3, b[2]-3, b[3]-3)
        for x in range(math.ceil(b[0]/step)*step, b[2]+1, step):
            for z in range(math.ceil(b[1]/step)*step, b[3]+1, step):
                if (x, z) not in blocked:
                    parent[x, z] = None
    queue = deque(parent)
    while queue:
        x, z = queue.popleft()
        for point in ((x-step, z), (x+step, z), (x, z-step), (x, z+step)):
            if point in parent or point in blocked or not (low <= point[0] <= high and low <= point[1] <= high):
                continue
            parent[point] = (x, z)
            queue.append(point)

    def route(start, gate, span, owner):
        snapped = tuple(round(n/step)*step for n in gate)
        if snapped not in parent:
            return None
        vertical = start[0] == gate[0]
        bend = (gate[0], snapped[1]) if vertical else (snapped[0], gate[1])
        path, at = [start, gate, bend, snapped], snapped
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
        result = []
        for a, b in zip(clean, clean[1:]):
            vertical = a[0] == b[0]
            along = 1 if vertical else 0
            result.append(dict(vertical=vertical, axis=a[1-along], start=min(a[along], b[along]),
                               end=max(a[along], b[along]), halfWidth=(span+1)//2, centered=bool(span % 2)))
        # Check the entire approach, including its off-grid lead-in, before clearing scenery.
        if any(overlaps(bounds_of(walk), box) for walk in result for box in obstacles if box is not owner):
            return None
        return result

    result, entries = list(destinations), []
    for plot, extent in zip(layout['plots'] if route_plots else (), occupied):
        face = plot['frontFacing'] if plot['frontFacing'] != 'down' else plot['upwardsFacing']
        vertical = face in ('north', 'south')
        dimension = plot['size'][0 if vertical else 2]
        centre2 = 2*plot['x' if vertical else 'z']+dimension-1
        axis = math.ceil(centre2/2)
        lo, hi = corridor(dimension, max(plot['size'][0], plot['size'][2]) >= 70)
        c = plot['courtBounds']
        start = {'north': (axis, c[1]+2), 'south': (axis, c[3]-2),
                 'west': (c[0]+2, axis), 'east': (c[2]-2, axis)}[face]
        plot['forecourt'] = list(start)
        for distance in (4, 6, 8, 12, 16, 20, 24, 28, 32, 40):
            gate = {'north': (axis, extent[1]-distance), 'south': (axis, extent[3]+distance),
                    'west': (extent[0]-distance, axis), 'east': (extent[2]+distance, axis)}[face]
            paths = route(start, gate, hi-lo+1, extent)
            if paths:
                break
        else:
            raise ValueError(f'No clear approach to {plot["id"]} #{plot["slotIndex"]+1}')
        result.extend(paths)
        entries.append(dict(id=plot['id'], slotIndex=plot['slotIndex'], centre2=centre2, route=paths))
    for pond in ponds:
        # Join an entire shore promenade to the public network through its nearest open side.
        x0, z0, x1, z1 = pond
        options = []
        for start, gate in (((x0, (z0+z1)//2), (x0-8, (z0+z1)//2)),
                            ((x1, (z0+z1)//2), (x1+8, (z0+z1)//2)),
                            (((x0+x1)//2, z0), ((x0+x1)//2, z0-8)),
                            (((x0+x1)//2, z1), ((x0+x1)//2, z1+8))):
            paths = route(start, gate, 3, pond)
            if paths:
                options.append(paths)
        if not options:
            raise ValueError(f'No shore promenade exit: {pond}')
        result.extend(min(options, key=lambda r: sum(s['end']-s['start']+1 for s in r)))
    return merge_walks(result), entries


def walk_cells(walks):
    cells = set()
    for road in walks:
        if road['halfWidth'] > 4:
            continue
        x0, z0, x1, z1 = bounds_of(road)
        cells.update((x, z) for z in range(z0, z1+1) for x in range(x0, x1+1))
    return cells


def paint_walks(scene, cells):
    # Outline the union, so a junction has no transverse border or little raised-looking dots.
    rows = {}
    for x, z in cells:
        edge = any(p not in cells for p in ((x-1, z), (x+1, z), (x, z-1), (x, z+1)))
        rows.setdefault(z, []).append((x, 'gravel' if edge else 'stone'))
    active = {}
    for z in range(min(rows), max(rows)+2):
        runs = []
        for x, material in sorted(rows.get(z, [])):
            if runs and x == runs[-1][1]+1 and material == runs[-1][2]:
                runs[-1] = (runs[-1][0], x, material)
            else:
                runs.append((x, x, material))
        following = {}
        for run in runs:
            following[run] = active.pop(run, z)
        for (x0, x1, material), start in active.items():
            scene.box(x0, 0, start, x1, 0, z-1, material)
            scene.box(x0, 1, start, x1, 4, z-1, 'air')
        active = following


def shared_gardens(scene, gardens, ponds, occupied, cells):
    scene.templates['shared_gardens'] = []
    scene.target = scene.templates['shared_gardens']
    for ordinal, (garden, pond) in enumerate(zip(gardens, ponds)):
        x0, z0, x1, z1 = garden
        scene.box(x0, 0, z0, x1, 0, z1, 'grass')
        x0, z0, x1, z1 = pond
        scene.bevel(pond, 0, 'gravel', 4)
        rim = (x0+3, z0+3, x1-3, z1-3)
        scene.bevel(rim, -3, 'minecraft:clay', 3)
        for y in range(-2, 1):
            scene.bevel(rim, y, 'minecraft:white_concrete', 3)
            scene.bevel((x0+4, z0+4, x1-4, z1-4), y, 'water', 2)
        for x, z in ((x0+6, z0+6), (x1-6, z1-6)):
            scene.box(x, -3, z, x, -3, z, 'sea' if ordinal % 2 else 'amber')
        # Select whole fixtures on free lawn, avoiding the actual routes and all machine courts.
        for x in range(garden[0]+6, garden[2]-4, 15):
            for z in range(garden[1]+6, garden[3]-4, 15):
                patch = (x-4, z-4, x+4, z+4)
                if overlaps(patch, expand(pond, 1)) or any(overlaps(patch, expand(b, 1)) for b in occupied):
                    continue
                if any((px, pz) in cells for px in range(x-4, x+5) for pz in range(z-4, z+5)):
                    continue
                if (x+z+ordinal) % 3 == 0:
                    scene.tree(x, z, ordinal+x)
                else:
                    scene.planter(x, z, 5, 'x' if ordinal % 2 else 'z')
        # The water stays open; the walk and planting are around its shore.
    scene.instances.insert(0, dict(template='shared_gardens', x=0, y=0, z=0, rotation=0))
    scene.target = scene.shapes


def build():
    layout = copy.deepcopy(read(WORLDGEN/'natural_woodland_v8_layout.json'))
    catalog = copy.deepcopy(read(WORLDGEN/'natural_woodland_v8_machines.json'))
    architecture = copy.deepcopy(read(WORLDGEN/'natural_woodland_v8_architecture.json'))
    machine = next(m for m in read(WORLDGEN/'planned_campus_machines.json')['machines'] if m['id'] == DIRT_FORGE)
    machine = {k: copy.deepcopy(machine[k]) for k in ('id', 'stage', 'size', 'groundOffset',
                                                    'frontFacing', 'planningTier', 'theme', 'patternResource')}
    machine.update(copies=1, displayNameKey='block.gtceu.dimensionally_transcendent_dirt_forge')
    catalog['reservations'].append(machine)
    catalog['effectiveSharedIds'] = [mid for mid in catalog['effectiveSharedIds'] if mid != DIRT_FORGE]
    plot = machine_at(dict(id=DIRT_FORGE, stage='early', slotIndex=0), machine, 332, 64)
    plot['courtBounds'] = expand(footprint(plot['x'], plot['z'], 33, 33), 10)
    layout['plots'].append(plot)
    scene = PolishedDetails(architecture['scene'])
    scene.yard(plot, machine, len(layout['plots'])-1)
    scene.align(plot, scene.instances[-1], machine)
    machines = {m['id']: m for m in catalog['reservations']}
    for plot, instance in zip(layout['plots'], scene.instances):
        scene.compact(plot, instance, machines[plot['id']])
    occupied = [scene_extent(scene, i) for i in scene.instances]
    original = original_plan()
    # Every legacy thin path belonged to an older machine layout, even when its endpoints survived.
    architecture['removeWalks'] = list({tuple(sorted(s.items())): s for s in
        [*architecture['removeWalks'], *[s for s in original['streets'] if s['halfWidth'] <= 4]]}.values())
    # Entrances take priority. Fit each whole pond around the actual routes instead of
    # blocking a machine's front and then cutting a notch out of its shore again.
    walks, entries = route_entrances(layout, architecture, original, occupied)
    ponds = [pond_site(garden, [*occupied, *[bounds_of(w) for w in walks]]) for garden in GARDENS]
    architecture['addWalks'] = walks
    walks, _ = route_entrances(layout, architecture, original, occupied, ponds, route_plots=False)
    cells = walk_cells(walks)
    shared_gardens(scene, GARDENS, ponds, occupied, cells)
    paint_walks(scene, cells)
    for template in scene.templates.values():
        for shape in template:
            shape.pop('_fixture', None)
    for instance in scene.instances:
        for shape in scene.templates[instance['template']]:
            if scene.palette[shape['material']] == 'minecraft:air' or shape['bounds'][4] <= 0:
                continue
            b = turn_bounds(shape['bounds'], instance['rotation']//90)
            b = [n+(instance['x'], instance['y'], instance['z'])[j % 3] for j, n in enumerate(b)]
            for p in layout['plots']:
                floor = 1+p['elevation']
                assert not (b[0] < p['x']+p['size'][0] and b[3] >= p['x']
                            and b[2] < p['z']+p['size'][2] and b[5] >= p['z']
                            and b[1] < floor+p['size'][1] and b[4] >= floor), (p['id'], shape)
    architecture.update(addWalks=walks, sceneryClearances=[area_dict(b) for b in [*occupied, *GARDENS]],
                        scene=scene.export())
    old = read(WORLDGEN/'natural_woodland_v8_layout.json')
    for before, after in zip(old['plots'], layout['plots']):
        assert {k: v for k, v in before.items() if k != 'forecourt'} == {
            k: v for k, v in after.items() if k != 'forecourt'}
    assert len(layout['plots']) == len(old['plots'])+1 == 217
    assert sum(len(p.get('controllerMarkers', [])) for p in layout['plots']) == 135
    assert not any('smooth_stone' in v for v in scene.palette.values())
    report = dict(preset=PRESET, retainedMachinePositions=True, newMachine=layout['plots'][-1],
                  sharedGardens=[dict(bounds=g, promenade=p, water=[p[0]+4,p[1]+4,p[2]-4,p[3]-4])
                                 for g, p in zip(GARDENS, ponds)], entrances=entries,
                  publicPathCells=len(cells))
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
    print(f'{PRESET}: {len(data["layout"]["plots"])} sites; shared gardens and paths fitted')


if __name__ == '__main__':
    main()
