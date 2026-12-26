"""Build a north-up catalog from the running mod's survey and rotate each complete installation about its controller."""
from collections import Counter
import json
from math import hypot
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
WORLDGEN = ROOT / 'src/main/resources/data/gtl_enhancedcore/worldgen'
PRESET = 'natural_woodland_v10'
HALF = 2176
FACES = ('north', 'east', 'south', 'west')
SITES = json.loads((HERE / 'sites.json').read_text('utf-8'))
SHARED = json.loads((HERE / 'shared.json').read_text('utf-8'))
# Basins are deliberately kept at grade. Height is measured below the lowest part of the complete envelope.
OVER_WATER = {
    'stellar_vortex_space_station': 44, 'light_hunter_space_station': 28,
    'subspace_corridor_nexus_industrial_array': 28,
    'causality_terminal': 24, 'arcanic_astrograph': 22, 'create_aggregation': 36,
    'heart_of_the_cosmos': 20, 'quantum_syphon_matrix': 12, 'lucid_etchdreamer': 24,
    'draconic_collapse_core': 22, 'space_infinity_integrated_ore_processor': 18,
    'forge_of_the_antichrist': 18, 'infinity_singularity_compressor': 16,
}
# Represent interchangeable modules once. Only modules with identical connector geometry share a seat.
SATELLITES = ['gtladditions:nexus_satellite_factory_mk' + str(i) for i in range(1, 5)]
ELEVATOR = ['gtceu:assembler_module', 'gtceu:resource_collection', 'gtladditions:astral_convergence_nexus',
            'gtladditions:nebula_reaper']
FORGE = ['gtladditions:helio' + name for name in ('flare_power_forge', 'fluix_melting_core', 'fusion_exoticizer',
                                                 'thermal_plasma_fabricator', 'phase_leyline_crystallizer')]
ALTERNATIVES = {
    'light_hunter_space_station': SATELLITES, 'space_elevator_mkii': ELEVATOR,
    'subspace_corridor_nexus_industrial_array': SATELLITES,
    'space_elevator': ELEVATOR[:2], 'forge_of_the_antichrist': FORGE,
    'suprachronal_assembly_line': ['gtceu:suprachronal_assembly_line_module',
                                 'gtladditions:suprachronal_assembly_resonatic_circuit_assembly_module'],
}


def turn(x, z, n):
    return ((x, z), (-z, x), (-x, -z), (z, -x))[n % 4]


def face(direction, n):
    return FACES[(FACES.index(direction) + n) % 4] if direction in FACES else direction


def rotate(xyz, n):
    x, z = turn(xyz[0], xyz[2], n)
    return [x, xyz[1], z]


def translate(box, p):
    return [v + p[i % 3] for i, v in enumerate(box)]


def box_turn(box, n):
    a, b = rotate(box[:3], n), rotate(box[3:], n)
    return [f(p, q) for f in (min, max) for p, q in zip(a, b)]


def union(boxes):
    return [min(v[i] for v in boxes) for i in range(3)] + [max(v[i] for v in boxes) for i in range(3, 6)]


def dimensions(box):
    return [box[i + 3] - box[i] + 1 for i in range(3)]


def envelope(record):
    return union([record['bounds'], record.get('model', record['bounds']), *record.get('tiers', {}).values()])


def catalog(survey, sites=SITES):
    rows = []
    for site in sites:
        mid = site['id']
        name = mid.split(':')[1]
        source = survey[mid]
        body = envelope(source)
        boxes, modules = [body], []
        for entry in source.get('modules', []):
            child, front = entry['id'], entry['front']
            raw = entry['bounds']
            extents = [raw]
            # A connector's bounds are in the host frame. Only rotate the *additional* local envelopes.
            variants = ALTERNATIVES.get(name, [child])
            assert child in variants, (name, child)
            if len(variants) > 1:
                turns = FACES.index(front)
                for variant in variants:
                    extents.append(box_turn(envelope(survey[variant]), turns))
            local = union(extents)
            boxes.append(translate(local, entry['controller']))
            modules.append(dict(id=child, controller=entry['controller'], front=front, up=entry['up'],
                                bounds=local, alternatives=[v for v in variants if v != child]))
        # The visible star is centred 106 blocks behind its controller.
        if name == 'star_ultimate_material_forge_factory':
            boxes.append([-47, -17, 59, 47, 77, 153])
        if name == 'large_furnace':
            boxes.append([-4, 2, -1, 4, 4, 1])  # LF-1 moving front lock
        combined = union(boxes)
        assert len(set(tuple(p['controller']) for p in modules)) == len(modules)
        assert source.get('modelFacing', ['north'])[0] == 'north'
        row = dict(site, size=dimensions(combined), groundOffset=[-v for v in combined[:3]],
                   patternResource='runtime:' + mid, displayNameKey=source['key'], structure=source['bounds'])
        for key in ('model', 'tiers', 'fallback'):
            if key in source:
                row[key] = source[key]
        if modules:
            row['modules'] = modules
        rows.append(row)
    return dict(schemaVersion=1, reservations=rows, effectiveSharedIds=SHARED)


def boundary(site):
    x, z = site['x'], site['z']
    return x, z, x + site['size'][0] - 1, z + site['size'][2] - 1


def distance(a, b):
    return hypot(max(0, a[0] - b[2] - 1, b[0] - a[2] - 1), max(0, a[1] - b[3] - 1, b[1] - a[3] - 1))


def place(row, index, cx, cz, n, district):
    """Entry is centred on the complete face. Front-facing controller offsets can be asymmetric."""
    key = row['id'].split(':')[1]
    w, h, d = row['size']
    lift = OVER_WATER.get(key, 0)
    x0, z0 = -w // 2 + (w % 2), -d // 2 + (d % 2)
    x1, z1 = x0 + w - 1, z0 + d - 1
    big = max(w, h, d) >= 95
    side, apron = (24, 43) if big else (13, 23) if max(w, d) >= 32 else (7, 13)
    if district == 'village':
        side, apron = 6, 12
    def world(x, z):
        dx, dz = turn(x, z, n)
        return [cx + dx, cz + dz]
    def rect(x, z, xx, zz):
        a, b = world(x, z), world(xx, zz)
        return [f(s, t) for f in (min, max) for s, t in zip(a, b)]
    bounds = rect(x0, z0, x1, z1)
    off = row['groundOffset']
    tx, tz = world(x0 + off[0], z0 + off[2])
    ctrl = [tx, 1 + lift + off[1], tz]
    vertical = key == 'taixu_turbid_array'
    plot = dict(id=row['id'], stage=row['stage'], slotIndex=index, district=district,
                x=bounds[0], z=bounds[1], size=[bounds[2]-bounds[0]+1, h, bounds[3]-bounds[1]+1],
                groundOffset=[tx-bounds[0], off[1], tz-bounds[1]], controller=ctrl, elevation=lift,
                frontFacing='down' if vertical else FACES[n], upwardsFacing=FACES[n] if vertical else 'up',
                courtBounds=rect(x0-side, z0-apron, x1+side, z1+side),
                forecourt=world(0, z0 - (22 if big else 12 if apron == 23 else 6)))
    if 'modules' in row:
        markers = []
        for slot, module in enumerate(row['modules']):
            pos = translate(rotate(module['controller'], n), ctrl)
            box = translate(box_turn(module['bounds'], n), pos)
            assert all(bounds[0] <= a <= bounds[2] for a in box[::3])
            assert all(bounds[1] <= a <= bounds[3] for a in box[2::3])
            assert box[1] > lift and box[4] <= lift+h
            markers.append(dict(id=module['id'], slot=slot, host=f"{row['id']}#{index+1}", size=dimensions(box),
                                controller=pos, frontFacing=face(module['front'], n), upwardsFacing=face(module['up'], n),
                                bounds=box))
        plot['controllerMarkers'] = markers
    return plot

def layout(data):
    plots = []
    for row in data['reservations']:
        seats = row.pop('sites')
        assert len(seats) == row['copies']
        for index, (zone, cx, cz, heading) in enumerate(seats):
            plots.append(place(row, index, cx, cz, FACES.index(heading), zone))
    plots.sort(key=lambda plot: (('early','mid','late').index(plot['stage']),
                                 sum(abs(t) for t in plot['forecourt']), plot['id'], plot['slotIndex']))
    height = max(p['elevation'] + p['size'][1] + 1 for p in plots)
    return dict(schemaVersion=1, bounds=[-HALF, -HALF, HALF-1, HALF-1], aeBounds=[-80, -80, 79, 79],
                halls=[], plots=plots, maxStructureHeight=height)


def validate(plan):
    plots = plan['plots']
    markers = set()
    for i, plot in enumerate(plots):
        tag = plot['id']
        for entry in [plot, *plot.get('controllerMarkers', [])]:
            pos = tuple(entry['controller'])
            assert pos not in markers, (tag, pos)
            markers.add(pos)
        assert max(abs(v) for v in plot['courtBounds']) < HALF - 40
        assert plot['elevation'] + plot['size'][1] + 1 <= 372
        for other in plots[:i]:
            assert distance(plot['courtBounds'], other['courtBounds']) > 0, (tag, other['id'])
    def gap(threshold):
        large = [p for p in plots if max(p['size']) >= threshold]
        return min((round(distance(boundary(p), boundary(q)), 1), p['id'], q['id'])
                   for i, p in enumerate(large) for q in large[:i])
    assert gap(100)[0] >= 140 and gap(200)[0] >= 300
    return dict(machines=len(plots), markers=len(markers), modules=len(markers)-len(plots),
                stages=dict(Counter(p['stage'] for p in plots)), maxHeight=plan['maxStructureHeight'],
                overWater=sum(bool(p['elevation']) for p in plots), gap100=gap(100), gap200=gap(200))
