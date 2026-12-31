"""Danfeng machine schedule. The user order is keyed by the workbook's immutable row IDs.

Re-use measured *geometry* from the frozen catalogue, never its slots or district
assignments. The additional independent controllers were previously workshop-only.
"""
from collections import Counter
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE.parent))
from woodland.plan import dimensions, translate, box_turn, union

DATA = ROOT / 'src/main/resources/data/gtl_enhancedcore/worldgen'
PRESET = 'danfeng_terraces_v1'
ORDER = json.loads((HERE / 'order.json').read_bytes())
ADDED = json.loads((HERE / 'additional.json').read_bytes())
# The data from the live probe matches all north-facing patterns, tier tables
# and module anchor vectors. For six dedicated renderers the generic preview
# cannot be created on an empty controller. Keep the measured rigid/field
# envelopes from LGC-1, MABS-02, ASL-1 (16 inputs), UJF-2, SPC-2.1 and QS-1.
SHELLS = (26, 45, 124, 137, 188, 248)
FIXED = {23, 26, 215, 234, 236, 246, 248, 251, 252, 253}
# These have hanging cones, orbital rings, a levitating core or suspended
# machinery. A raised stone plinth on a hill is accounted for separately.
HANGING = {5: 24, 53: 22, 55: 10, 74: 10, 129: 12, 131: 14, 226: 34, 229: 16,
           237: 20, 245: 19, 250: 15, 251: 22}
# F007, F012 and F013 are explicitly zero in the order. Keep the alternative
# machine model names and tier labels, but never advertise an unassigned module.
UNASSIGNED = {'gtladditions:suprachronal_assembly_resonatic_circuit_assembly_module',
              'gtladditions:astral_convergence_nexus','gtladditions:nebula_reaper'}
EXTRA = {15: ('ore', 4), 78: ('metallurgy', 3), 79: ('assembly', 4), 80: ('assembly', 4),
         103: ('chemistry', 3), 104: ('chemistry', 4), 118: ('chemistry', 4),
         159: ('energy', 5), 218: ('computation', 6), 220: ('computation', 6),
         252: ('cosmic', 6), 253: ('cosmic', 8), 254: ('cosmic', 6), 257: ('cosmic', 6)}


def inventory():
    previous = json.loads((DATA / 'natural_woodland_v13_machines.json').read_bytes())
    by_id = {r['id']: r for r in previous['reservations']}
    rows = {}
    for code, (mid, count) in ORDER.items():
        if code[0] != 'M':
            continue
        number = int(code[1:])
        if code in ADDED:
            src = ADDED[code]
            assert src['key'] == 'block.' + mid.replace(':', '.')
            box = src['bounds']
            theme, tier = EXTRA[number]
            row = dict(id=mid, stage='early' if tier <= 4 else 'mid', theme=theme,
                       size=dimensions(box), groundOffset=[-i for i in box[:3]], structure=box,
                       displayNameKey=src['key'], patternResource='survey:' + mid, planningTier=tier)
        else:
            row = by_id[mid]
            if 'memberIds' in row:
                row['memberIds'] = [m for m in row['memberIds'] if m not in UNASSIGNED]
        row['copies'] = count
        rows[number] = row
    assert len(rows) == 150 and sum(r['copies'] for r in rows.values()) == 196
    assert all(rows[k].get('model') for k in SHELLS)
    assert {n: len(r['tiers'])-1 for n,r in rows.items() if 'tiers' in r} == {
        1: 5, 55: 4, 98: 3, 195: 5, 196: 5, 240: 3}
    modules = Counter(m['id'] for row in rows.values() for m in row.get('modules', []))
    assert modules == {mid: n for key, (mid,n) in ORDER.items() if key[0] == 'F'}
    assert UNASSIGNED.isdisjoint(m for r in rows.values() for m in r.get('memberIds', ()))
    return rows


def verify_survey(rows, directory):
    """Optional comparison with the independent, loaded-level Forge instrument."""
    facts = json.loads((directory / 'survey-structures.json').read_bytes())
    preview = json.loads((directory / 'survey.json').read_bytes())
    assert facts.keys() == {mid for mid, n in ORDER.values()}
    assert facts.keys() - preview.keys() <= {rows[i]['id'] for i in SHELLS}
    for n, r in rows.items():
        key = r['id']
        live = facts[key]
        assert live['key'] == r['displayNameKey'], key
        assert union([live['bounds'], r['structure']]) == r['structure'], key
        assert live.get('tiers') == r.get('tiers'), key
        assert n in FIXED or set(live['facings']) >= {'east', 'west', 'north', 'south'}, key
        for m, f in zip(r.get('modules', ()), live.get('modules', ()), strict=True):
            assert all(m[k] == f[k] for k in ('id', 'front', 'up', 'controller')), key
            assert union([m['bounds'], f['bounds']]) == m['bounds'], key
        if 'model' in preview.get(key, {}):
            # Ignore bounding-box skirts below measured static feet and
            # render-only orbital tether extension. Don't trim X or Z.
            mesh = preview[key]['model'][:]
            mesh[1] = max(mesh[1], -r['groundOffset'][1])
            if n in (222, 223):
                mesh[4] = r['structure'][4]
            base = [-v for v in r['groundOffset']]
            outer = base + [a+b-1 for a,b in zip(base, r['size'])]
            assert union([mesh, outer]) == outer, (key, mesh, outer)
    print('Live survey matched', len(facts), 'controllers and modules')
