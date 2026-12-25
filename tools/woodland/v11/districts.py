"""Avenue and courtyard plan. All rectangles include both ends; north is -Z."""

from collections import Counter
from functools import lru_cache
from pathlib import Path
import json
import sys

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from plan import SITES, FACES as FACES, WORLDGEN as WORLDGEN, catalog, place, turn, dimensions, envelope

PRESET = 'natural_woodland_v11'
DISTRICTS = json.loads((HERE / 'districts.json').read_text('utf-8'))
# From the inner promenade clockwise in the XZ frame. Values denote street centre lines.
PROMENADE, COLLEGE, RING = 118, 344, 800
HALF = 1344
AE = [-80, -80, 79, 79]
RETIRED = {'gtceu:transfinite_computation_array', 'gtceu:me_crafting_cpu_interface'}
FAMILIES = {
    'subspace_corridor_nexus_industrial_array': [
        'gtladditions:subspace_corridor_hub_industrial_array', 'gtladditions:light_hunter_space_station'
    ],
    'fusion_reactor_series': [f'gtceu:{tier}_fusion_reactor' for tier in ('luv', 'zpm', 'uv', 'uhv', 'uev')],
    'compressed_fusion_reactor_series': [
        f'gtceu:{tier}_compressed_fusion_reactor' for tier in ('luv', 'zpm', 'uv', 'uhv', 'uev')
    ],
    'nano_forge_series': ['gtceu:nano_core', *(f'gtceu:nano_forge_{i}' for i in (1, 2, 3))],
    'heart_of_the_cosmos': ['gtladditions:heart_of_the_universe'],
    'apocalyptic_quantum_warp_matrix': ['gtladditions:apocalyptic_torsion_quantum_matrix'],
    'subatomic_transmutatioon_core': ['gtladditions:atomic_transmutation_core'],
    'exotic_chemical_complex': ['gtladditions:dimensionally_transcendent_chemical_plant'],
}


def program(survey):
    # Retain throughput (copy count), progression and themes only. No historical coordinates.
    sites = [{k: r[k] for k in ('id', 'stage', 'planningTier', 'theme', 'copies')} for r in SITES
             if r['id'] != 'gtladditions:light_hunter_space_station']
    sites += [
        # The SubSpace nexus hosts 144 satellites in one connected installation.
        dict(id='gtladditions:subspace_corridor_nexus_industrial_array', copies=1,
             stage='late', planningTier=14, theme='cosmic'),
        dict(
            id='gtl_enhancedcore:me_ore_processing_center', copies=1, stage='mid', planningTier=2, theme='ore'
        ),
        dict(
            id='gtceu:dimensionally_transcendent_steam_oven',
            copies=1,
            stage='mid',
            planningTier=4,
            theme='steam',
        ),
    ]
    data = catalog(survey, sites)
    known = set(RETIRED)
    for row in data['reservations']:
        mid = row['id']
        name = mid.split(':')[1]
        row['patternResource'] = 'survey:' + mid
        members = set(FAMILIES.get(name, []))
        for child in row.get('modules', []):
            members.add(child['id'])
            members.update(child['alternatives'])
        if members:
            row['memberIds'] = sorted(members)
        known.update(members)
        known.add(mid)
    shared = data['effectiveSharedIds'] = sorted(set(survey) - known)
    for mid in shared:
        if max(dimensions(envelope(survey[mid]))) > 25:
            raise ValueError(f'Allocate a dedicated court to {mid}')
    return data


def fit(entries, width, depth, road):
    """Pareto-optimal slicing plans preserve functional adjacencies in the design brief.
    A split is a continuous lane joining opposite sides, never a cul-de-sac.
    """

    @lru_cache(None)
    def candidates(start, end):
        if end == start + 1:
            row, count, fixed = entries[start]
            a, b, c, d = place(row, 0, 0, 0, 0, '')['courtBounds']
            w, h = (c - a + 1) * count + 4 * (count - 1), d - b + 1
            options = [(w, h, ('lot', start, 0))]
            if fixed == 1:
                return [(h, w, ('lot', start, 1))]
            if fixed is None:
                options.append((h, w, ('lot', start, 1)))
            return options
        choices = {}
        for k in range(start + 1, end):
            for w, h, a in candidates(start, k):
                for u, v, b in candidates(k, end):
                    for axis, x, z in ((0, w + u + road, max(h, v)), (1, max(w, u), h + v + road)):
                        if x <= width * 2 and z <= depth * 2:
                            choices.setdefault((x, z), (axis, (w, h, a), (u, v, b)))
        front, best = [], float('inf')
        for x, z in sorted(choices):
            if z < best:
                front.append((x, z, choices[x, z]))
                best = z
        return front

    options = candidates(0, len(entries))
    if not options:
        raise ValueError('No subdivision fits ' + str([r[0]['id'] for r in entries]))
    return min(options, key=lambda t: max(t[0] / width, t[1] / depth))


def bounds(a, b):
    return [f(i, j) for f in (min, max) for i, j in zip(a, b)]


def layout(data, survey, half, diagnose=False):
    edge = half - 24
    rows = {r['id'].split(':')[1]: r for r in data['reservations']}
    slots = Counter()
    streets, plots, workshops, basins, districts = [], [], [], [], []

    def street(a, b, r):
        streets.append([*a, *b, r])

    def parcel(n, area, names, district, margin, radius):
        def point(x, z):
            return turn(x, z, n)

        x, z, X, Z = area
        batches = []
        for name in names:
            row = rows[name]
            left = row['copies']
            while left:
                group = min(left, 5 if name == 'basic_ore_processing_plant' else 4 if left >= 8 else 3)
                if name == 'industrial_steam_platform' or name == 'electric_blast_furnace':
                    group = min(4, left)
                axis = n % 2 if not survey[row['id']].get('facings') else None
                batches.append((row, group, 0 if district.endswith('.landmark') else axis))
                left -= group
        lane = 2 * radius + 5
        w, d = X - x + 1 - 2 * margin, Z - z + 1 - 2 * margin
        size = fit(batches, w, d, lane)
        if diagnose:
            print(district, (w, d), size[:2], round(max(size[0] / w, size[1] / d), 3))
        if size[0] > w or size[1] > d:
            if diagnose:
                return
            raise ValueError(f'{district} requires {size[:2]}, only {(w, d)} available')
        districts.append(dict(id=district, bounds=bounds(point(x, z), point(X, Z))))

        def divide(rect, node):
            x, z, X, Z = rect
            axis, i, j = node[2]
            if axis != 'lot':
                # Divide surplus in proportion to the clear width of each block.
                lo, hi = list(rect), list(rect)
                length = rect[axis + 2] - rect[axis] + 1 - lane
                split = rect[axis] + round(length * i[axis] / (i[axis] + j[axis]))
                lo[axis + 2], hi[axis] = split - 1, split + lane
                c = split + lane // 2
                # Extend to the centre lines of the surrounding roads.
                if axis == 0:
                    street(
                        point(c, z - (margin if z == area[1] + margin else lane // 2 + 1)),
                        point(c, Z + (margin if Z == area[3] - margin else lane // 2 + 1)),
                        radius,
                    )
                else:
                    street(
                        point(x - (margin if x == area[0] + margin else lane // 2 + 1), c),
                        point(X + (margin if X == area[2] - margin else lane // 2 + 1), c),
                        radius,
                    )
                divide(lo, i)
                divide(hi, j)
                return
            row, count, _ = batches[i]
            # Keep fixed-axis models north. Otherwise face the inner avenue.
            facings = [0] if not survey[row['id']].get('facings') else [(n + j) % 4, (n + j + 2) % 4]

            def local(side):
                return bounds(turn(*point(x, z), -side), turn(*point(X, Z), -side))

            side = max(facings, key=lambda f: sum(local(f)[1::2]))
            a, b, c, d = local(side)
            x0, z0, x1, z1 = place(row, 0, 0, 0, 0, '')['courtBounds']
            w, h = x1 - x0 + 1, z1 - z0 + 1
            space = c - a + 1 - count * w - 4 * (count - 1)
            for k in range(count):
                u = a + (w + 4) * k + round((k + 0.5) * space / count)
                spare = d - b + 1 - h
                v = b + min(spare // 2, 9 if w < 90 else 26)
                cx, cz = turn(u - x0, v - z0, side)
                p = place(row, slots[row['id']], cx, cz, side, district)
                slots[row['id']] += 1
                plots.append(p)
                for mark in p.get('controllerMarkers', []):
                    mark['displayNameKey'] = survey[mark['id']]['key']
            # Long elevations have a formal reflecting basin in their lee.
            if d - (v + h) > 40 and c - a > 68:
                basins.append(bounds(turn(a + 8, v + h + 6, side), turn(c - 8, d - 7, side)))
            if space > 94 and count == 1 and d - b > 90 and d - (v + h) <= 40:
                for u0, u1 in [(a, u - 1), (u + w, c)]:
                    basins.append(bounds(turn(u0 + 6, b + 8, side), turn(u1 - 6, d - 8, side)))

        divide([x + margin, z + margin, X - margin, Z - margin], size)

    for n, (wing, g) in enumerate(DISTRICTS.items()):

        def pt(x, z, n=n):
            return turn(x, z, n)

        def line(x, z, X, Z, r):
            street(pt(x, z), pt(X, Z), r)

        A, C, B, H = PROMENADE, COLLEGE, RING, edge
        for axis, r in [(A, 10), (C, 10), (B, 11), (H, 7)]:
            line(-axis, axis, axis, axis, r)
        line(0, 0, 0, B, 12)
        line(-C, C, -C, B, 8)
        line(-C, A, 0, A, 6)
        parcel(n, (-C, A, 0, C), g['academy'], wing + '.academy', 15, 3)
        parcel(n, (-C, C, 0, B), g['works'], wing + '.works', 15, 5)
        parcel(n, (-B, 0, -C, B), g['industry'], wing + '.industry', 16, 6)
        # Four waterside workshops with pools on the inner axes.
        workshop = bounds(pt(-A - 20, 20), pt(-A - 114, A - 20))
        x, z, X, Z = workshop
        workshops.append(
            dict(
                stage=('early', 'early', 'mid', 'late')[n],
                x=x,
                z=z,
                width=X - x + 1,
                depth=Z - z + 1,
                forecourt=list(pt(-A - 15, A // 2)),
                machineIds=[],
            )
        )
        basins.append(bounds(pt(-C + 21, 22), pt(-A - 130, A - 22)))
        # Terminate each of the four vistas in a single installation, flanked by an exhibition walk.
        span = (291, 213, 304, 212)[n]
        for sign in (-1, 1):
            line(sign * span, B, sign * span, H, 8)
        line(B, B, B, H, 8)
        parcel(n, (-H, B, -span, H), g['west'], wing + '.west', 15, 6)
        parcel(n, (span, B, B, H), g['east'], wing + '.east', 15, 6)
        parcel(n, (-span, B, span, H), g['landmark'], wing + '.landmark', 16, 6)
    if diagnose:
        return
    for row in rows.values():
        if slots[row['id']] != row['copies']:
            raise ValueError('Incorrect copies: ' + row['id'])
    for mid in data['effectiveSharedIds']:
        zones = (
            (
                'bath',
                'brewer',
                'tank',
                'chemical',
                'extract',
                'greenhouse',
                'distill',
                'mix',
                'crack',
                'electroly',
            ),
            (
                'miner',
                'centrifug',
                'ore',
                'rock',
                'furnace',
                'smelt',
                'drill',
                'oven',
                'sift',
                'macerat',
                'pyroly',
            ),
            ('steam', 'boiler', 'generator', 'turbine', 'power', 'reactor', 'engine', 'pump', 'transformer'),
        )
        n = next((i for i, words in enumerate(zones) if any(w in mid for w in words)), 3)
        workshops[n]['machineIds'].append(mid)
    plots.sort(
        key=lambda p: (
            ('early', 'mid', 'late').index(p['stage']),
            sum(abs(i) for i in p['forecourt']),
            p['id'],
            p['slotIndex'],
        )
    )
    return dict(
        schemaVersion=1,
        bounds=[-half, -half, half - 1, half - 1],
        aeBounds=AE,
        aeForecourt=[0, 3],
        halls=[],
        workshops=workshops,
        plots=plots,
        districts=districts,
        streets=streets,
        basins=basins,
        maxStructureHeight=max(p['elevation'] + p['size'][1] + 1 for p in plots),
    )
