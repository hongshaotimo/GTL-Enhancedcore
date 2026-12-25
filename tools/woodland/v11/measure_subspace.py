"""Rebuild SubSpace geometry and socket evidence using the pinned GTLAdditions archive."""
import argparse
import hashlib
from itertools import combinations, permutations
import json
import math
from pathlib import Path
import re
import struct
import subprocess
import sys
from zipfile import ZipFile

import numpy as np

HERE = Path(__file__).resolve().parent
if __package__:
    from ..plan import FACES, box_turn, rotate, translate
else:
    sys.path.insert(0, str(HERE.parent))
    from plan import FACES, box_turn, rotate, translate

ROOT = HERE.parents[2]
JAR = 'gtladditions-3.6.12Custom_SubSpace.jar'
NEXUS = 'gtladditions:subspace_corridor_nexus_industrial_array'
HUB = 'gtladditions:subspace_corridor_hub_industrial_array'
SATELLITES = tuple(f'gtladditions:nexus_satellite_factory_mk{i}' for i in range(1, 5))
LEDGER = HERE / 'survey_subspace.json'


def encode(rows):
    # Keep every socket on its own line so geometry changes are easy to review.
    def dump(obj):
        return json.dumps(obj, sort_keys=True, ensure_ascii=False)
    lines = ['{']
    for key, value in sorted(rows.items()):
        if key == 'machines':
            lines.append('  "machines": {')
            for mid, row in sorted(value.items()):
                prefix = '    ' + dump(mid) + ': '
                if 'modules' in row:
                    body = dump({k: v for k, v in row.items() if k != 'modules'})[:-1]
                    lines.append(prefix + body + ', "modules": [')
                    lines.extend('      ' + dump(q) + ',' for q in row['modules'])
                    lines[-1] = lines[-1][:-1]
                    lines.append('    ]},')
                else:
                    lines.append(prefix + dump(row) + ',')
            lines[-1] = lines[-1][:-1]
            lines.append('  },')
        else:
            lines.append('  ' + dump(key) + ': ' + dump(value) + ',')
    lines[-1] = lines[-1][:-1]
    return '\n'.join([*lines, '}', ''])


def load():
    evidence = json.loads(LEDGER.read_text('utf-8'))
    lock = json.loads((ROOT / 'gradle/gtladditions-lock.json').read_text('utf-8'))
    if evidence['jar'] != JAR or evidence['sha256'] != lock[JAR]:
        raise ValueError('SubSpace measurement archive does not match the GTLAdditions lock')
    machines = evidence['machines']
    validate(machines)
    return machines


def owner_code(jar):
    """Inspect the pinned registration, hidden legacy IDs and module layout without class loading."""
    prefix = 'com.gtladd.gtladditions.'
    machine = prefix + 'common.machine.multiblock.'
    owners = [machine + 'MultiBlockMachine', machine + 'structure.MultiBlockStructure',
              machine + 'controller.SubspaceCorridorHubIndustrialArray',
              machine + 'controller.SubspaceCorridorNexusIndustrialArray',
              prefix + 'events.LegacyMachineCreativeTabEvents',
              prefix + 'data.recipes.NewMultiBlockMachineController']
    result = subprocess.run(['javap', '-J-Duser.language=en', '-p', '-c', '-classpath', str(jar), *owners],
                            stdout=subprocess.PIPE, check=True)
    parts = result.stdout.decode('utf8', 'replace').replace('\r', '').split('Compiled from ')[1:]
    registration, patterns, hub, nexus, retired, recipes = parts
    for mid in (HUB, NEXUS, *SATELLITES):
        token = '// String ' + mid.split(':')[1] + '\n'
        if token not in registration or (token in recipes) != (mid != HUB):
            raise ValueError(f'SubSpace registration or controller recipe changed for {mid}')
    if 'getSUBSPACE_CORRIDOR_HUB_INDUSTRIAL_ARRAY:' not in retired or 'light_hunter_space_station' in registration:
        raise ValueError('Review GTLAdditions branch and legacy definitions')
    for mid in (HUB, NEXUS, HUB + '_module'):
        token = '// String multiblock/' + mid.split(':')[1] + '.bin\n'
        block = patterns.split(token, 1)[1].split('StructureResourceLoader.loadFactoryPattern:', 1)[0]
        if re.findall(r'RelativeDirection\.(\w+):', block) != ['LEFT', 'UP', 'BACK']:
            raise ValueError(f'Unexpected factory axes for {mid}')
    rendering = nexus.split('getModulesForRendering();', 1)[1].split('areturn', 1)[0]
    if (re.findall(r'getNEXUS_SATELLITE_FACTORY_MK(IV|I+):', rendering) != ['I', 'II', 'III', 'IV']
            or 'SubspaceNexusLayout.modulePositions:' not in rendering
            or 'SubspaceNexusLayout.moduleFacing:' not in rendering):
        raise ValueError('Review Nexus module order and transforms')
    return hub.split('getModulesForRendering();', 1)[1].split('areturn', 1)[0]


def grid(archive, mid):
    """Read the same palette, axis permutation and dictionary indices as StructureResourceLoader."""
    name = mid.split(':')[1]
    data = archive.read('assets/gtladditions/structures/multiblock/' + name + '.bin')
    size = int.from_bytes(data[8:10], 'big')
    if data[:8] != b'GTLASB3\x01' or data[10:10 + size].decode('utf8') != name:
        raise ValueError(f'Unknown structure format for {mid}')
    mode, d, h, w, count = struct.unpack_from('>BHHHH', data, 10 + size)
    start = 19 + size
    rows = np.frombuffer(data, 'u1', w * count, start).reshape((count, w))
    indices = np.frombuffer(data, 'u1' if count <= 256 else '>u2', offset=start + w * count).reshape((d, h))
    cells = rows[indices].transpose(np.argsort(list(permutations(range(3)))[mode]))
    (anchor,) = np.argwhere(cells == ord('~'))
    x, y, z = map(int, anchor[::-1])
    w, h, d = cells.shape[::-1]
    return [x - w + 1, -y, -z, x, h - y - 1, d - z - 1], cells, (x, y, z)


def slot(offset, direction, module, box):
    # SubspaceNexusLayout.modulePositions supplies east-facing offsets.
    # Convert to the canonical north orientation before any site rotation.
    x, y, z = offset
    facing = (FACES.index(direction.lower()) - 1) % 4
    return dict(id=module, controller=[z, y, -x], front=FACES[facing], up='up', bounds=box_turn(box, facing))


def hub_seats(code, box):
    slots = []
    for block in code.split('// class net/minecraft/core/BlockPos\n')[1:]:
        coords = block.split('net/minecraft/core/BlockPos."<init>"', 1)[0]
        values = re.findall(r'(?:bipush\s+|iconst_)(-?\d+|m1)', coords)
        offset = [int(n.replace('m1', '-1')) for n in values]
        faces = re.findall(r'// Field net/minecraft/core/Direction\.(\w+):', block)
        if faces[:2] != ['EAST', 'UP'] or faces[3] != 'UP':
            raise ValueError('Unexpected legacy HUB orientation')
        tier = re.search(r'getNEXUS_SATELLITE_FACTORY_MK(IV|I+):', block)[1]
        module = SATELLITES[['I', 'II', 'III', 'IV'].index(tier)]
        slots.append(slot(offset, faces[2], module, box))
    return slots


def nexus_seats(meta, host_grid, module_grid):
    _, host, (x, y, z) = host_grid
    box, cells, (mx, my, mz) = module_grid
    seats = []
    # Every controller and the entire interface must agree with both grids.
    expected = {'~': ' ', 'A': 'N', 'B': ' ', 'C': 'G'}
    for i, record in enumerate(meta['moduleOffsets']):
        seat = slot(record['offset'], record['module_facing'], SATELLITES[i % 4], box)
        turns = FACES.index(seat['front'])
        for dz, dy, dx in np.ndindex(cells.shape):
            p = translate(rotate([mx - dx, dy - my, dz - mz], turns), seat['controller'])
            actual = chr(host[z + p[2], y + p[1], x - p[0]])
            if actual != expected[chr(cells[dz, dy, dx])]:
                raise ValueError(f'Nexus module {i} at {p} misses its connector')
        seats.append(seat)
    return seats


def validate(machines):
    if set(machines) != {NEXUS, HUB, *SATELLITES}:
        raise ValueError('Incomplete SubSpace definitions')
    for mid, count in ((HUB, 12), (NEXUS, 144)):
        slots = machines[mid]['modules']
        if len(slots) != count or len({tuple(row['controller']) for row in slots}) != count:
            raise ValueError(f'Expected {count} unique seats for {mid}')
        host = machines[mid]['bounds']
        areas = []
        for row in slots:
            if row['id'] not in SATELLITES or row['front'] not in FACES or row['up'] != 'up':
                raise ValueError(f'Invalid satellite orientation or ID for {mid}')
            extents = [box_turn(machines[name]['bounds'], FACES.index(row['front'])) for name in SATELLITES]
            if any(box != row['bounds'] for box in extents):
                raise ValueError(f'Incompatible satellite shape for {mid}')
            area = translate(row['bounds'], row['controller'])
            if any(not host[i % 3] <= a <= host[i % 3 + 3] for i, a in enumerate(area)):
                raise ValueError(f'Satellite outside {mid}')
            areas.append(area)
        for a, b in combinations(areas, 2):
            if all(max(a[i], b[i]) <= min(a[i + 3], b[i + 3]) for i in range(3)):
                raise ValueError(f'Satellite seats overlap in {mid}')


def model_bounds(body):
    # SubspaceNexusLayout.point, north: (u, v, w) -> (22-u, w-31, 131+v).
    # NexusBounds uses six pads 134 apart from the centre, half-width 39.6.
    # Keep their whole horizontal projection. The upward beam extends outside
    # build height. The temporary star flash is not a permanent reservation.
    reach = 134 + 39.6
    across = 134 * math.sin(math.pi / 3) + 39.6
    return [min(body[0], math.floor(22 - reach)), body[1], min(body[2], math.floor(131 - across)),
            max(body[3], math.ceil(22 + reach) - 1), body[4], max(body[5], math.ceil(131 + across) - 1)]


def scan(jar):
    digest = hashlib.sha256(jar.read_bytes()).hexdigest()
    lock = json.loads((ROOT / 'gradle/gtladditions-lock.json').read_text('utf-8'))
    if digest != lock[JAR]:
        raise ValueError('Expected the locked SubSpace archive')
    hub_code = owner_code(jar)
    with ZipFile(jar) as archive:
        lang = json.loads(archive.read('assets/gtladditions/lang/zh_cn.json'))
        meta = json.loads(archive.read('assets/gtladditions/subspace_nexus/structure.json'))
        hub = grid(archive, HUB)[0]
        nexus = grid(archive, NEXUS)
        module = grid(archive, HUB + '_module')
    rows = {}
    for mid in (HUB, NEXUS, *SATELLITES):
        key = 'block.' + mid.replace(':', '.')
        box = hub if mid == HUB else nexus[0] if mid == NEXUS else module[0]
        rows[mid] = dict(key=key, name=lang[key], bounds=box, facings=sorted(FACES))
    rows[HUB]['modules'] = hub_seats(hub_code, module[0])
    rows[NEXUS]['modules'] = nexus_seats(meta, nexus, module)
    rows[NEXUS]['model'] = model_bounds(nexus[0])
    validate(rows)
    return dict(jar=JAR, sha256=digest, machines=rows)


def refresh(check, jar=ROOT / 'libs' / JAR):
    body = encode(scan(jar))
    if check:
        if LEDGER.read_text('utf-8') != body:
            raise ValueError('Stale SubSpace measurements')
    else:
        LEDGER.write_text(body, encoding='utf-8', newline='\n')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='Compare without updating the snapshot')
    parser.add_argument('--jar', type=Path, default=ROOT / 'libs' / JAR)
    args = parser.parse_args()
    refresh(args.check, args.jar)
