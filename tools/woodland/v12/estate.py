"""Lay out complete installations and their viewing gardens on a larger campus.

The previous ring plan supplies road topology and neighbourhoods. Only the
street and parcel coordinates are transformed. The controller and all sockets
are rebuilt at original block scale, with the new north-facing envelopes.
"""

import hashlib
import json
from pathlib import Path

from districts import FACES, WORLDGEN
from plan import boundary, dimensions, distance, place, turn, union

HALF = 2560
COLLEGE = 550
RING = 1456
HERE = Path(__file__).resolve().parent
BASE = 'natural_woodland_v11'
SHOW_LAKES = (1, 8, 23, 32)
# These are whole-installation offsets from grade, independent of the
# controller height. A standing press or a machine with a foot stays seated.
LIFT = {
    'stellar_vortex_space_station': 40,
    'causality_terminal': 24,
    'create_aggregation': 26,
    'heart_of_the_cosmos': 28,
    'lucid_etchdreamer': 28,
    'draconic_collapse_core': 20,
    'space_infinity_integrated_ore_processor': 24,
    'fuxi_bagua_heaven_forging_furnace': 21,
    'antientropy_condensation_center': 16,
    'element_copying': 10,
    'huge_incubator': 14,
    'macro_atomic_resonant_fragment_stripper': 22,
    'star_ultimate_material_forge_factory': 32,
    'holy_separator': 14,
    'dimensional_focus_engraving_array': 17,
    'suprachronal_assembly_line': 16,
    'a_mass_fabricator': 27,
    'nano_forge_series': 18,
    'skeleton_shift_rift_engine': 12,
}


def read(name):
    return json.loads((WORLDGEN / f'{BASE}_{name}.json').read_bytes())


def catalogue():
    """Reconcile the live pattern, every upgrade and the authored geometry.

    Visual culling estimates may extend below a real foundation. When the
    sampled moving mesh and field are above it, keep the full lateral and top
    clearance. The bearing surface can be a block, an attached module or
    a rigid model foot below the first row of the construction pattern.
    """
    data = read('machines')
    measured = json.loads((HERE / 'calibration.json').read_bytes())
    tracks = json.loads((HERE.parent / 'v11/survey_mesh.json').read_bytes())
    measured_mesh = measured['sampledRigids']
    feet = measured['modelFeet']
    assert not feet.keys() & LIFT.keys()
    live = measured['machines']
    assert set(live) == {r['id'] for r in data['reservations']}
    survey = {}
    for row in data['reservations']:
        mid = row['id']
        name = mid.split(':')[1]
        record = live[mid]
        pattern = record['bounds']
        sockets = row.get('modules', [])
        assert len(sockets) == record.get('sockets', 0), mid
        if sockets:
            anchors = [[m[k] for k in ('id', 'controller', 'front', 'up')] for m in sockets]
            check = hashlib.sha256(json.dumps(anchors, separators=(',', ':')).encode()).hexdigest()
            assert check == record['socketSHA256'], mid
        assert row.get('tiers') == record.get('tiers'), mid
        offset = [-v for v in row['groundOffset']]
        legacy = offset + [x + v - 1 for x, v in zip(offset, row['size'])]
        if name == 'taixu_turbid_array':
            # The older probe forced DOWN for this controller, although the
            # registered TTA-2 only has horizontal facings. Re-express its
            # LEFT/UP/FRONT frame and the model in the physical north pose.
            def horizontal(box):
                x, y, z, X, Y, Z = box
                return [x, -Z, y, X, -z, Y]

            assert 'down' not in record['facings']
            assert pattern == [-12, -2, 0, 12, 16, 16]
            row['structure'] = pattern
            legacy = pattern.copy()
            row['model'] = horizontal(row['model'])
        elif name in ('lucid_etchdreamer', 'mage_assembler'):
            # Newly surveyed anchor and orientation. MGA-1 has its origin
            # baked in the mesh, LED-1 uses (-X, Y+79, 59-Z) about the anchor.
            row['structure'] = pattern
            legacy = pattern.copy()
            row['model'] = measured_mesh[name]['machine']
        else:
            assert union([pattern, row['structure']]) == row['structure'], mid
        if 'preview' in record:
            projection = record['preview'].copy()
            if name in ('space_elevator_mkii', 'space_elevator'):
                # The orbital tether continues above the height limit. Keep its
                # full horizontal shadow clear through the entire sky column.
                projection[4] = pattern[4]
            row['model'] = union([projection, row.get('model', pattern)])
        if name in measured_mesh:
            row['model'] = union([row['model'], measured_mesh[name]['machine']])
        if name not in LIFT and name in tracks and 'model' in row:
            body = measured_mesh.get(name, {}).get('machine', tracks[name]['rigid'])
            low = min(pattern[1], body[1], tracks[name]['field'][1])
            row['model'][1] = max(row['model'][1], low)
            legacy[1] = max(legacy[1], low)
        if name in measured['sampledMinimumY']:
            # Culling margins and effects can extend below a solid foundation.
            # Trim only the empty skirt below the lowest construction block.
            assert measured['sampledMinimumY'][name] >= pattern[1] - 0.5
            row['model'][1] = max(row['model'][1], pattern[1])
            legacy[1] = max(legacy[1], pattern[1])
        bearing = min([row['structure'][1]] + [m['bounds'][1] + m['controller'][1] for m in sockets])
        if name in feet:
            # SHM vertices are relative to the controller centre. Seat the
            # fixed shoes on the nearest paving plane, never a moving part.
            foot = feet[name]
            plane = round(foot['staticY'] + 0.5)
            assert plane < bearing and abs(foot['staticY'] + 0.5 - plane) <= 0.2, mid
            assert min(foot['movingY'], tracks[name]['field'][1]) > plane, mid
            assert row['model'][1] <= plane, mid
            bearing = row['model'][1] = plane
            legacy[1] = max(legacy[1], plane)
        boxes = [legacy, row['structure'], *row.get('tiers', {}).values()]
        if 'model' in row:
            boxes.append(row['model'])
        for m in sockets:
            boxes.append([v + m['controller'][i % 3] for i, v in enumerate(m['bounds'])])
        combined = union(boxes)
        if name not in LIFT:
            assert combined[1] == bearing, ('suspended foundation', mid)
        row['size'] = dimensions(combined)
        row['groundOffset'] = [-v for v in combined[:3]]
        survey[mid] = dict(row, bounds=pattern, facings=record['facings'])
    assert LIFT.keys() | feet.keys() <= {k.split(':')[1] for k in live}
    data['surveyStatus'] = 'runtime-bodies-with-offline-models'
    return data, survey


def remap(v):
    """Keep the hub pedestrian in scale. Give each successive ring more room."""
    knots = ((0, 0), (118, 118), (344, COLLEGE), (800, RING), (1320, HALF - 24), (1344, HALF))
    for (a, b), (c, d) in zip(knots, knots[1:]):
        if abs(v) <= c:
            result = b + round((abs(v) - a) * (d - b) / (c - a))
            return -result if v < 0 else result
    raise ValueError(v)


def rect_turn(box, n):
    a, b = turn(*box[:2], n), turn(*box[2:], n)
    return [f(x, y) for f in (min, max) for x, y in zip(a, b)]


def replot(old, row):
    # View the court as if the machine were facing north. Retain the whole
    # front yard, two flanks and a garden beyond the rear service path.
    front = old['frontFacing']
    n = FACES.index(front if front in FACES else old['upwardsFacing'])
    bounds = list(map(remap, old['courtBounds']))
    x, z, X, Z = rect_turn(bounds, -n)
    w, h, d = row['size']
    big = max(w, h, d) >= 95
    margin = 24 if big else 13 if max(w, d) >= 32 else 7
    length = Z - z + 1 - d
    assert X - x + 1 >= w + 2 * margin and length >= margin + (43 if big else 23 if margin == 13 else 13), (
        row['id']
    )
    rear = max(margin, round(length * 0.23))
    cx, cz = turn((x + X + 1) // 2, Z - rear - d + 1 + d // 2, n)
    # Shift four facades sideways within their own gardens so that each
    # silhouette has a clear break from its neighbour across the cross street.
    dx, dz = {
        'heart_of_the_cosmos': (0, 80),
        'mega_canner': (0, 44),
        'nano_forge_series': (40, 0),
        'mega_distillery': (0, 40),
    }.get(row['id'].split(':')[1], (0, 0))
    p = place(row, old['slotIndex'], cx + dx, cz + dz, n, old['district'])
    a, b, c, d = p['courtBounds']
    assert bounds[0] <= a <= c <= bounds[2] and bounds[1] <= b <= d <= bounds[3], row['id']
    p['courtBounds'] = bounds
    p['frontFacing'] = FACES[n]
    p['upwardsFacing'] = 'up'
    lift = LIFT.get(row['id'].split(':')[1], 0)
    delta = lift - p['elevation']
    p['elevation'] = lift
    p['controller'][1] += delta
    for m, b in zip(p.get('controllerMarkers', []), old.get('controllerMarkers', []), strict=True):
        m['displayNameKey'] = b['displayNameKey']
        m['controller'][1] += delta
        for k in (1, 4):
            m['bounds'][k] += delta
    return p


def planning():
    data, survey = catalogue()
    rows = {r['id']: r for r in data['reservations']}
    plan = read('layout')
    plan['bounds'] = [-HALF, -HALF, HALF - 1, HALF - 1]
    # Two unusually tall and thin activators deserve separate sight lines.
    # Exchange one parcel with the decay unit within the same steam precinct.
    tower = next(p for p in plan['plots'] if p['id'] == 'gtceu:neutron_activator' and p['slotIndex'] == 1)
    decay = next(p for p in plan['plots'] if p['id'].endswith(':decay_hastener'))
    tower['courtBounds'], decay['courtBounds'] = decay['courtBounds'], tower['courtBounds']
    plan['plots'] = [replot(p, rows[p['id']]) for p in plan['plots']]
    for district in plan['districts']:
        district['bounds'] = list(map(remap, district['bounds']))
    for road in plan['streets']:
        road[:4] = map(remap, road[:4])
    for i, box in enumerate(plan['basins']):
        if i in SHOW_LAKES:
            # Preserve the four intimate workshop gardens at the first ring.
            box[:] = rect_turn([-366, 22, -248, 96], SHOW_LAKES.index(i))
        else:
            box[:] = map(remap, box)
    plan['maxStructureHeight'] = max(p['elevation'] + p['size'][1] + 1 for p in plan['plots'])
    return plan, data, survey


def clearances(plots):
    result = {}
    for threshold in (95, 100, 200, 300):
        rects = [boundary(p) for p in plots if max(p['size']) >= threshold]
        gap = min(distance(r, t) for i, r in enumerate(rects) for t in rects[:i])
        required = 500 if threshold >= 300 else 320 if threshold >= 200 else 200
        assert gap >= required, (threshold, gap, required)
        result[f'gap{threshold}'] = round(gap, 2)
    return result
