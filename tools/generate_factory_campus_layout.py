"""Refresh the published Quartz Works layout without moving any surviving site.

The existing layout is the coordinate contract. Removed reservations are filtered;
new slots or changed machine geometry require a separately authored preset identity.
"""
import argparse
import collections
import copy
import hashlib
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / 'src/main/resources/data/gtl_enhancedcore/worldgen'


def overlap(a, b):
    return (a[0] < b[0]+b[2] and b[0] < a[0]+a[2]
            and a[1] < b[1]+b[3] and b[1] < a[1]+a[3])


def geometry_contract(machine):
    # Copies may decrease without changing the geometry of surviving slot identities.
    fields = ('size', 'groundOffset', 'frontFacing', 'memberIds', 'fullModuleEvidence',
              'patternResource', 'patternSha256')
    geometry = {key: machine[key] for key in fields if key in machine}
    return hashlib.sha256(json.dumps(geometry, sort_keys=True, separators=(',', ':')).encode()).hexdigest()


def frozen_layout(raw, previous):
    """Keep authored geometry verbatim, validating surviving (machine ID, slot) pairs."""
    catalog = json.loads(raw)
    machines = {m['id']: m for m in catalog['reservations']}
    if len(machines) != len(catalog['reservations']):
        raise ValueError('Duplicate reservation ID')
    expected = {(m['id'], slot) for m in machines.values() for slot in range(m['copies'])}
    original = {(p['id'], p['slotIndex']): p for p in previous['plots']}
    if len(original) != len(previous['plots']):
        raise ValueError('Duplicate frozen plot identity')
    added = expected - original.keys()
    if added:
        raise ValueError(f'New slots require a new preset identity: {sorted(added)}')
    contracts = {ident: geometry_contract(machine) for ident, machine in machines.items()}
    old_contracts = previous.get('frozenReservationContracts')
    if old_contracts is not None:
        changed = [ident for ident, contract in contracts.items() if old_contracts.get(ident) != contract]
        if changed:
            raise ValueError(f'Changed machine geometry requires a new preset identity: {changed}')
    result = copy.deepcopy(previous)
    result['plots'] = [p for p in result['plots'] if (p['id'], p['slotIndex']) in expected]
    result['catalogSha256'] = hashlib.sha256(raw).hexdigest()
    # The first refresh records the current audited geometry for future changes.
    result['frozenReservationContracts'] = contracts
    halls = {hall['id']: hall for hall in result['halls']}
    if len(halls) != len(result['halls']):
        raise ValueError('Duplicate frozen hall identity')
    design = result['design']
    side = design['sideClearance']
    front = design['frontClearance']
    rear = design['backClearance']
    rects = []
    for plot in result['plots']:
        machine = machines[plot['id']]
        hall = halls[plot['hall']]
        w, height, depth = machine['size']
        rect = (plot['x'], plot['z'], w, depth)
        if not (hall['x']+side <= rect[0] and hall['z']+front <= rect[1]
                and rect[0]+w <= hall['x']+hall['width']-side
                and rect[1]+depth <= hall['z']+hall['depth']-rear
                and height <= hall['clearHeight']):
            raise ValueError(f'Machine no longer fits its frozen hall: {plot}')
        if any(overlap(rect, other) for other in rects):
            raise ValueError(f'Overlapping frozen machine site: {plot}')
        rects.append(rect)
    if collections.Counter((p['id'], p['slotIndex']) for p in result['plots']) != collections.Counter(expected):
        raise ValueError('Frozen plot coverage differs from current reservations')
    if 'audit' in result:
        audit = result['audit']
        early = [p for p in result['plots'] if machines[p['id']]['placementTier'] <= 3]
        audit.update(halls=len(halls), dedicatedSlots=len(result['plots']),
                     sharedIds=len(catalog['effectiveSharedIds']), earlyDedicatedSlots=len(early),
                     machineArea=sum(rect[2]*rect[3] for rect in rects),
                     earlyMaximumCenterRadius=round(max((math.hypot(
                         p['x']+machines[p['id']]['size'][0]/2,
                         p['z']+machines[p['id']]['size'][2]/2) for p in early), default=0), 2))
    return result


def encoded(value):
    return (json.dumps(value, ensure_ascii=False, indent=2)+'\n').encode('utf-8')


def write_or_check(path, contents, check):
    if check:
        if path.read_bytes() != contents:
            raise AssertionError(f'Frozen resource metadata needs refresh: {path.name}')
    else:
        path.write_bytes(contents)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='Verify frozen geometry and current catalog metadata')
    args = parser.parse_args()
    raw = (DATA/'factory_campus_machines.json').read_bytes()
    out = DATA/'factory_campus_layout.json'
    if not out.exists():
        raise FileNotFoundError('Published layout is required; author new identities separately')
    layout = frozen_layout(raw, json.loads(out.read_text(encoding='utf-8')))
    write_or_check(out, encoded(layout), args.check)
    halls = layout['halls']
    print(json.dumps(dict(halls=len(halls), slots=len(layout['plots']),
                          floorArea=sum(h['width']*h['depth'] for h in halls),
                          coveredHalls=sum(not h['outdoor'] for h in halls),
                          outdoorSites=sum(h['outdoor'] for h in halls),
                          maxClearHeight=max(h['clearHeight'] for h in halls), output=str(out))))


if __name__ == '__main__':
    main()
