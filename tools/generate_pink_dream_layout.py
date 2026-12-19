"""Refresh the published Pink Dream Home catalog metadata at its frozen sites.

Its catalog and program are independent resources. Every surviving plot, hall,
landscape, region, road and design field keeps its published coordinates.
"""
import argparse
import collections
import copy
import hashlib
import json
from pathlib import Path

from generate_factory_campus_layout import encoded, frozen_layout, write_or_check

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / 'src/main/resources/data/gtl_enhancedcore/worldgen'
IDENTITY = 'pink_dream_home_v1'


def resources():
    raw = (DATA/'pink_dream_machines.json').read_bytes()
    catalog = json.loads(raw)
    layout = frozen_layout(raw, json.loads((DATA/'pink_dream_layout.json').read_text(encoding='utf-8')))
    program = copy.deepcopy(json.loads((DATA/'pink_dream_program.json').read_text(encoding='utf-8')))
    if program['presetIdentity'] != IDENTITY:
        raise ValueError('Pink Dream program identity differs from its published resource')
    ids = set(m['id'] for m in catalog['reservations']) | set(catalog['effectiveSharedIds'])
    program['entries'] = [entry for entry in program['entries'] if entry['id'] in ids]
    if {entry['id'] for entry in program['entries']} != ids:
        raise ValueError('Current program does not cover the frozen catalog')
    program['catalogSha256'] = hashlib.sha256(raw).hexdigest()
    counts = collections.Counter(entry['allocation'] for entry in program['entries'])
    program['counts'].update(machineKinds=len(program['entries']), dedicatedKinds=counts['dedicated'],
                             dedicatedSlots=len(layout['plots']), sharedKinds=counts['shared'])
    program['layoutAudit'] = copy.deepcopy(layout['audit'])
    return raw, layout, program


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='Verify frozen geometry and current catalog metadata')
    args = parser.parse_args()
    raw, layout, program = resources()
    outputs = {'pink_dream_machines.json': raw, 'pink_dream_layout.json': encoded(layout),
               'pink_dream_program.json': encoded(program)}
    for name, contents in outputs.items():
        write_or_check(DATA/name, contents, args.check)
    print(json.dumps(layout['audit'], ensure_ascii=False))


if __name__ == '__main__':
    main()
