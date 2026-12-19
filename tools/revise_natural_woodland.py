"""Adjust machine reservations in the original 2000-block woodland layout."""
import argparse
from collections import Counter
import gzip
import json

from generate_natural_woodland import FIXTURE, read, reservations, size, translate, union
from generate_woodland_lakes_v2 import WORLDGEN, contains, encode, footprint, overlaps

PRESET = 'natural_woodland_v4'

# Unlisted instances stay at their original controller and keep their original courtyard.
# Extra instances occupy retired pads; the smaller supra line shares its existing pad with two receivers.
SITES = {
    ('gtl_enhancedcore:neutron_control_factory', 1): (-98, -237),
    ('gtl_enhancedcore:neutron_control_factory', 2): (250, -203),
    ('gtl_enhancedcore:neutron_control_factory', 3): (59, -131),
    ('gtceu:neutron_activator', 1): (-178, -233),
    ('gtceu:space_probe_surface_reception', 1): (-453, -51),
    ('gtceu:space_probe_surface_reception', 2): (-453, 75),
    ('gtceu:space_cosmic_probe_receivers', 1): (180, -594),
    ('gtceu:space_cosmic_probe_receivers', 2): (180, -531),
    ('gtceu:suprachronal_assembly_line', 0): (141, -596),
    ('gtladditions:heart_of_the_cosmos', 0): (-276, -906),
    ('gtladditions:apocalyptic_quantum_warp_matrix', 0): (-886, 56),
    ('gtladditions:exotic_chemical_complex', 0): (204, 580),
    ('gtladditions:light_hunter_space_station', 0): (454, 596),
    ('gtladditions:light_hunter_space_station', 1): (754, 699),
}
# Match the edges of the old yards where their interior is split or reused.
COURTS = {
    ('gtl_enhancedcore:neutron_control_factory', 1): (-102, -245, -80, -221),
    ('gtl_enhancedcore:neutron_control_factory', 2): (245, -215, 269, -183),
    ('gtl_enhancedcore:neutron_control_factory', 3): (55, -140, 77, -115),
    ('gtceu:space_probe_surface_reception', 1): (-459, -63, -433, -33),
    ('gtceu:space_probe_surface_reception', 2): (-459, 63, -433, 93),
    ('gtceu:space_cosmic_probe_receivers', 1): (179, -605, 217, -549),
    ('gtceu:space_cosmic_probe_receivers', 2): (179, -548, 217, -484),
    ('gtceu:suprachronal_assembly_line', 0): (139, -605, 178, -437),
    ('gtladditions:heart_of_the_cosmos', 0): (-289, -908, -33, -672),
    ('gtladditions:light_hunter_space_station', 0): (436, 584, 654, 681),
    ('gtladditions:light_hunter_space_station', 1): (739, 689, 954, 782),
}
REPLACES = {
    'gtladditions:heart_of_the_cosmos': 'gtladditions:heart_of_the_universe',
    'gtladditions:apocalyptic_quantum_warp_matrix': 'gtladditions:apocalyptic_torsion_quantum_matrix',
    'gtladditions:exotic_chemical_complex': 'gtladditions:dimensionally_transcendent_chemical_plant',
}
STATION = 'gtladditions:light_hunter_space_station'
WEST = dict(north='west', west='south', south='east', east='north', up='up', down='down')


def walk(vertical, axis, start, end):
    return dict(vertical=vertical, axis=axis, start=start, end=end, halfWidth=2)


# Shift the north walk of the heart court four blocks; keep its east/west ends connected.
# Join the two retired southern chemical courts without an internal walk across the station.
REMOVE_WALKS = [walk(False, -906, -289, -33), walk(True, 557, 572, 702), walk(True, 561, 572, 702)]
ADD_WALKS = [walk(False, -910, -289, -33), walk(True, -287, -912, -909), walk(True, -34, -912, -909),
             walk(False, 632, 434, 453), walk(True, 178, -607, -437), walk(False, -540, 179, 200),
             # From the first station's promenade via the existing walk below the ore yard.
             walk(False, 692, 434, 684), walk(False, 687, 682, 747),
             walk(True, 747, 687, 736), walk(False, 735, 745, 753)]


def walk_bounds(s):
    a, b = s['axis'] - s['halfWidth'], s['axis'] + s['halfWidth'] - 1
    return (a, s['start'], b, s['end']) if s['vertical'] else (s['start'], a, s['end'], b)


def west_bounds(b):
    return [b[2], b[1], -b[3], b[5], b[4], -b[0]]


def current_machines(spec, old):
    machines = {m['id']: m for m in reservations(spec)}
    for mid, m in machines.items():
        original = old.get((REPLACES.get(mid, mid), 0))
        if original:
            m['theme'] = original['theme']
            if mid not in REPLACES and (mid, 0) not in SITES:
                m['patternResource'] = original['patternResource']
            if original.get('displayNameKey') and mid not in REPLACES:
                m['displayNameKey'] = original['displayNameKey']
        # Tier layout cells may omit the bottom of the physical controller pattern.
        observed = spec['survey'][mid]
        if observed.get('tiers'):
            w, h, d = m['size']
            gx, gy, gz = m['groundOffset']
            bbox = union([[-gx, -gy, -gz, w-1-gx, h-1-gy, d-1-gz], observed['bounds']])
            m.update(size=size(bbox), groundOffset=[-v for v in bbox[:3]])
    m = machines[STATION]
    w, h, d = m['size']
    gx, gy, gz = m['groundOffset']
    m.update(size=[d, h, w], groundOffset=[gz, gy, w-1-gx], frontFacing='west')
    for mount in m['modules']:
        x, y, z = mount['controller']
        mount['controller'] = [z, y, -x]
        for part in [mount, *mount['alternatives']]:
            part.update(bounds=west_bounds(part['bounds']), front=WEST[part['front']], up=WEST[part['up']])
    return machines


def machine_plot(m, k, original):
    mid, slot = k
    if k not in SITES:
        w, h, d = m['size']
        gx, gy, gz = m['groundOffset']
        x, z = original['x'], original['z']
        controller = [original[key] for key in ('controllerX', 'controllerY', 'controllerZ')]
        if (w, h, d) != tuple(original[key] for key in ('width', 'height', 'depth')) or controller != [x + gx, 1 + gy, z + gz]:
            raise ValueError(f'Current structure needs an explicit adjustment: {mid}')
        return dict(id=mid, stage=m['stage'], x=x, z=z, slotIndex=slot, controller=controller)
    x, z = SITES[k]
    gx, gy, gz = m['groundOffset']
    controller = [x + gx, 1 + gy, z + gz]
    plot = dict(id=mid, stage=m['stage'], x=x, z=z, slotIndex=slot, controller=controller)
    if k in COURTS:
        plot['courtBounds'] = COURTS[k]
    if mid == STATION:
        plot.update(frontFacing='west', forecourt=[x - 6, controller[2]])
    if m.get('modules'):
        plot['controllerMarkers'] = [dict(id=part['id'], host=f'{mid}#{slot+1}', slot=i + 1,
                                          controller=[n + c for n, c in zip(part['controller'], controller)],
                                          size=size(part['bounds']),
                                          bounds=translate(translate(part['bounds'], part['controller']), controller),
                                          frontFacing=part['front'], upwardsFacing=part['up'])
                                     for i, part in enumerate(m['modules'])]
    return plot


def build():
    with gzip.open(WORLDGEN / 'campus_woodland_layout.json.gz', 'rt', encoding='utf-8') as f:
        original = json.load(f)['plan']
    old = {(p['id'], p['slotIndex']): p for p in original['plots']}
    machines = current_machines(read(FIXTURE), old)
    # Preserve old plot ordering as well as coordinates; append only the extra machines.
    replacement = {previous: mid for mid, previous in REPLACES.items()}
    keys = []
    for mid, slot in old:
        if mid in replacement:
            if slot == 0:
                keys.append((replacement[mid], slot))
        elif mid in machines and slot < machines[mid]['copies']:
            keys.append((mid, slot))
    keys += [k for mid, m in machines.items() for i in range(m['copies']) if (k := (mid, i)) not in keys]
    machines[STATION]['copies'] = 2
    keys.append((STATION, 1))
    plots = [machine_plot(machines[k[0]], k, old.get(k)) for k in keys]
    previous = read(WORLDGEN / 'natural_woodland_v2_layout.json')['plots']
    if json.loads(json.dumps(plots[:-1])) != previous:
        raise ValueError('Existing machine sites must stay unchanged')
    if any(s not in original['streets'] or s['halfWidth'] != 2 for s in REMOVE_WALKS):
        raise ValueError('An edited local walk no longer belongs to the original layout')
    roads = [walk_bounds(s) for s in original['streets'] if s not in REMOVE_WALKS] + [walk_bounds(s) for s in ADD_WALKS]
    bounds = tuple(original['bounds'][k] for k in ('minX', 'minZ', 'maxX', 'maxZ'))
    ae_bounds = (-80, -80, 79, 79)
    shared = [footprint(w['x'], w['z'], w['width'], w['depth']) for w in original['workshops']]
    landscapes = {tuple(l['bounds'][k] for k in ('minX', 'minZ', 'maxX', 'maxZ'))
                  for v in original['index'].values() for l in v['landscapes']
                  if l['variant'] % 3 == 0 and min(l['bounds']['maxX']-l['bounds']['minX'],
                                                  l['bounds']['maxZ']-l['bounds']['minZ']) >= 64}
    protected = [ae_bounds, *shared, *landscapes]
    lots, courts = [], []
    for p in plots:
        m = machines[p['id']]
        w, h, d = m['size']
        rect = footprint(p['x'], p['z'], w, d)
        if not contains(bounds, rect) or any(overlaps(rect, other) for other in [*lots, *roads, *protected]):
            raise ValueError(f'Occupied machine envelope: {p["id"]} #{p["slotIndex"]+1} {rect}')
        court = p.get('courtBounds', (rect[0]-8, rect[1]-12, rect[2]+8, rect[3]+8))
        if not contains(court, rect) or any(overlaps(court, other) for other in courts):
            raise ValueError(f'Court overlap: {p["id"]}')
        lots.append(rect)
        courts.append(court)
    count = Counter((p['stage'], p['id']) for p in plots)
    if count != {(m['stage'], m['id']): m['copies'] for m in machines.values()}:
        raise ValueError('Layout counts differ from the machine schedule')
    anchors = [tuple(p['controller']) for q in plots for p in [q, *q.get('controllerMarkers', [])]]
    if len(anchors) != len(set(anchors)):
        raise ValueError('Controller positions overlap')
    return dict(machines=dict(schemaVersion=3, reservations=list(machines.values()),
                              effectiveSharedIds=read(WORLDGEN / 'planned_campus_machines.json')['effectiveSharedIds']),
                layout=dict(schemaVersion=1, bounds=bounds, aeBounds=ae_bounds, halls=[], plots=plots,
                            maxStructureHeight=original['height']),
                architecture=dict(schemaVersion=1, physicalSigns=True, detailedLandscape=True, polishedLandscape=True,
                                  removeWalks=REMOVE_WALKS, addWalks=ADD_WALKS))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    for role, data in build().items():
        path = WORLDGEN / f'{PRESET}_{role}.json'
        text = encode(data) + '\n'
        if args.check:
            if path.read_text(encoding='utf-8') != text:
                raise SystemExit(f'Resource differs: {path.name}')
        else:
            path.write_text(text, encoding='utf-8', newline='\n')


if __name__ == '__main__':
    main()
