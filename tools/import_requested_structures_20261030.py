"""Import the seven October 30 schematics, retaining functional machine predicates.

Run SchematicSnapshot and SchemTool resource for each source first. Every voxel
is checked against the independent resource output before any project writes.
"""
import argparse
from collections import Counter
import copy
import gzip
import hashlib
import json
from pathlib import Path
import re

from import_megastructures import ROOT, pattern_position

OUT = ROOT / 'src/main/resources/data/gtl_enhancedcore/structures'
TARGETS = {
    'antientropy_condensation_center': ('gtl/upgrades.json', [121, 87, 97], [60, 42, 26], 30,
        'gtlcore:antifreeze_heatproof_machine_casing', 'd695aa614b817c523353e1e33fdd03d8254a7a4df2b655321e16b87e21a15f42'),
    'stellar_confinement_fusion_reactor': (None, [167, 95, 167], [83, 47, 0], 40,
        'gtlcore:iridium_casing', '20f798d8148563560ac88f335ec0e9916606ee0078d271216f5fc9b6a7ebe2bc'),
    'dimensionally_transcendent_chemical_plant': ('gtl/upgrades.json', [111, 88, 111], [55, 15, 45], 58,
        'gtceu:inert_machine_casing', '3e780e60ddca883d5eaaf716cbf083fba3c38befbc29d10a3188786301b32022'),
    'lucid_etchdreamer': ('gtl/lucid_etchdreamer.json', [175, 175, 175], [87, 87, 0], 108,
        'gtlcore:iridium_casing', '17e5ce4748db5afe4c497b54fdd224f626ed6c033641f2073b101381b37ec936'),
    'advanced_sps_crafting': ('gtl/upgrades.json', [73, 77, 73], [36, 9, 0], 68,
        'gtceu:fusion_casing_mk2', '8d2ab6e790e507e34f869d6cae1e270a77329aaf65b7005eda92a267cf0d9703'),
    'super_particle_collider': ('gtl/super_particle_collider.json', [131, 55, 139], [62, 27, 138], 174,
        'gtlcore:lafium_mechanical_casing', 'fc23f172d6feb319fd2e972037326100ffbe58cd4621107600d5b310e31b1b88'),
}
SELF_RESOURCES = {
    'stellar_confinement_fusion_reactor': 'stellarconfinementfusionreactorstructure',
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--source', type=Path, required=True)
    parser.add_argument('--write', action='store_true')
    args = parser.parse_args()
    manifests = {f: json.loads((OUT / f).read_text(encoding='utf-8'))
                 for f, *_ in TARGETS.values() if f}
    hollow_path = OUT / 'hollow/manifest.json'
    hollow = json.loads(hollow_path.read_text(encoding='utf-8'))
    pending, reviews = {}, {}
    for name, (filename, size, core, ports, casing, sha) in TARGETS.items():
        source = args.source / (name + '.schem')
        snapshot = json.loads((args.work / (name + '.snapshot.json')).read_text(encoding='utf-8'))
        if hashlib.sha256(source.read_bytes()).hexdigest() != sha or snapshot['sourceSha256'] != sha:
            raise ValueError(name + ': stale source or snapshot')
        if [snapshot[k] for k in ('width', 'height', 'length')] != size:
            raise ValueError(name + ': unexpected dimensions')
        w, h, d = size
        normal = (0, 0, 1 if name == 'super_particle_collider' else -1)
        generated = args.work / 'generated' / name / 'Generated'
        raw = gzip.decompress((generated / 'generated.pattern.gz').read_bytes())
        rows = raw.decode('ascii').splitlines()
        if rows[0] != f'{w} {h} {d}' or len(rows) != h * d + 1 or any(len(r) != w for r in rows[1:]):
            raise ValueError(name + ': invalid generated dimensions')
        conditions = (generated / 'WhereConditions.txt').read_text(encoding='utf-8')
        pairs = re.findall(r"\.where\('(.)', requiredBlock\(\"([^\"]+)\"\)\)", conditions)
        generated_symbols = {block: char for char, block in pairs}
        generated_symbols.update({'minecraft:air': ' ', 'minecraft:diamond_block': 'C', 'minecraft:diamond_ore': 'X'})
        palette = {v: state for state, v in snapshot['palette'].items()}
        if len(snapshot['blockData']) != w * h * d:
            raise ValueError(name + ': invalid block count')
        states, controllers, hatch_points = {}, [], []
        for i, value in enumerate(snapshot['blockData']):
            point = (i % w, i // (w * d), i // w % d)
            state = palette[value]
            block = state.split('[', 1)[0]
            x, y, z = pattern_position(point, size, normal)
            if rows[1 + z * h + y][x] != generated_symbols[block]:
                raise ValueError(f'{name}: voxel mismatch at {point}')
            states.setdefault(block, set()).add(state)
            if block == 'minecraft:diamond_block':
                controllers.append(list(point))
            elif block == 'minecraft:diamond_ore':
                hatch_points.append(list(point))
        if controllers != [core] or len(hatch_points) != ports:
            raise ValueError(name + ': controller or hatch layout differs from reviewed source')
        for x, y, z in controllers + hatch_points:
            nz = z + normal[2]
            if 0 <= nz < d and palette[snapshot['blockData'][y*w*d+nz*w+x]].split('[', 1)[0] != 'minecraft:air':
                raise ValueError(name + ': obstructed interface')

        spec = copy.deepcopy(manifests[filename][name]) if filename else {}
        controller = spec.get('controller', 'C')
        hatch = spec.get('hatches', ['X'])[0]
        previous = spec.get('bindings', {})
        bindings = {' ': {'mode': 'any'}, controller: copy.deepcopy(previous.get(controller, {'mode': 'controller'})),
                    hatch: copy.deepcopy(previous.get(hatch, {'mode': 'hatch', 'fallback': casing}))}
        bindings[hatch]['fallback'] = casing
        bindings[hatch].pop('retainCasing', None)
        by_block = {b.get('block', b.get('preview')): (char, b) for char, b in previous.items()
                    if char not in (' ', controller, hatch) and ('block' in b or 'preview' in b)}
        symbols = {'minecraft:air': ' ', 'minecraft:diamond_block': controller, 'minecraft:diamond_ore': hatch}
        reserved = {' ', controller, hatch}
        pool = iter(c for c in 'ABDEFGIJKLNOPQRSTUVWYZabcdefgijklmnopqrstuvwxyz0123456789!$%&*+-=' if c not in reserved)
        # Reserve all old material symbols so unchanged functional bindings retain their identity.
        retained = {block: char for block, (char, _) in by_block.items() if block in states}
        used = reserved | set(retained.values())
        for block, values in states.items():
            if block in symbols:
                continue
            if len(values) != 1:
                raise ValueError(name + ': multiple states require explicit review: ' + block)
            state = next(iter(values))
            properties = dict(p.split('=', 1) for p in state.split('[', 1)[1][:-1].split(',')) if '[' in state else {}
            if not properties.keys() <= {'active', 'bloom', 'inverted', 'lit', 'powered'}:
                raise ValueError(name + ': unreviewed directional state ' + state)
            char = retained.get(block)
            if char is None:
                char = next(c for c in pool if c not in used)
            used.add(char)
            symbols[block] = char
            if block == casing and filename:
                binding = {'mode': 'casing', 'sample': bindings[hatch]['sample'], 'block': casing}
            elif block in by_block:
                binding = copy.deepcopy(by_block[block][1])
            else:
                binding = {'mode': 'literal', 'block': block, 'properties': properties}
            if block.endswith('_lamp'):
                binding = {'mode': 'literal', 'block': block, 'properties': properties}
            bindings[char] = binding
        translation = bytes.maketrans(bytes(ord(generated_symbols[b]) for b in symbols), bytes(ord(c) for c in symbols.values()))
        body = b''.join((r.encode('ascii').translate(translation) + b'\n') for r in rows[1:])
        payload = (rows[0] + '\n').encode('ascii') + body
        counts = Counter(body.decode('ascii').replace('\n', ''))
        if set(counts) != set(bindings):
            raise ValueError(name + ': unused or missing predicate')
        spec.update(sourceSize=size, size=size, sourceController=core, sourceNormal=list(normal),
                    controllerPosition=list(pattern_position(core, size, normal)), bindings=bindings,
                    counts=dict(counts), controller=controller, hatches=[hatch], diamondOreMarkers=ports,
                    hatchFallback=casing, sourceSha256=sha, sha256=hashlib.sha256(payload).hexdigest(),
                    sourceRevision='user-request-20261030', sourceSchematic='SchemTool/input/' + name + '.schem')
        spec.pop('casingReplacements', None)
        if name == 'advanced_sps_crafting':
            # Upstream asks for 400 casing blocks; this blueprint has only 162 solid
            # casing cells plus 68 ports. Count all fixed cells, leaving every port usable.
            spec['minimumCasing'] = sum(counts[c] for c, b in bindings.items() if b['mode'] == 'casing')
        if name == 'lucid_etchdreamer':
            points = [pattern_position(p, size, normal) for p in controllers + hatch_points]
            lo = [min(p[a] for p in points) for a in range(3)]
            hi = [max(p[a] for p in points) for a in range(3)]
            if lo[2] != hi[2]:
                raise ValueError('lucid: ability panel spans multiple aisles')
            spec['previewPanel'] = {'origin': lo, 'size': [hi[a] - lo[a] + 1 for a in range(3)]}
            # The probe uses actual 11x11 panel cells, including holes and decoration.
            panel_rows = []
            body_rows = body.splitlines()
            for z in range(lo[2] - 1, lo[2] + 2):
                for y in range(lo[1], hi[1] + 1):
                    panel_rows.append(body_rows[z*h+y][lo[0]:hi[0]+1] if z < d else b' '*(hi[0]-lo[0]+1))
            panel = f'{hi[0]-lo[0]+1} {hi[1]-lo[1]+1} 3\n'.encode('ascii') + b''.join(r+b'\n' for r in panel_rows)
            pending[OUT / 'gtl/lucid_etchdreamer_preview_panel.pattern.gz'] = gzip.compress(panel, mtime=0)
            spec['previewPanel']['sha256'] = hashlib.sha256(panel).hexdigest()
            panel_path = '/data/gtl_enhancedcore/structures/gtl/lucid_etchdreamer_preview_panel.pattern.gz'
            hollow['resources'][panel_path] = {'resource': panel_path,
                'size': [hi[0]-lo[0]+1, hi[1]-lo[1]+1, 3],
                'sourceSha256': hashlib.sha256(panel).hexdigest(), 'removed': 0, 'removedBySymbol': {},
                'opaqueSymbols': '', 'remaining': sum(c != 32 for row in panel_rows for c in row),
                'review': '2026-10-30 panel extracted from current schematic; no deletion'}
        resource = 'gtl/' + name if filename else SELF_RESOURCES[name]
        pending[OUT / (resource + '.pattern.gz')] = gzip.compress(payload, mtime=0)
        if filename:
            manifests[filename][name] = spec
        else:
            pending[OUT / (name + '.json')] = (json.dumps(spec, indent=2) + '\n').encode('utf-8')
        path = '/data/gtl_enhancedcore/structures/' + resource + '.pattern.gz'
        if path in hollow['resources']:
            hollow['resources'][path] = {'resource': path, 'size': size, 'sourceSha256': spec['sha256'],
                'removed': 0, 'removedBySymbol': {}, 'opaqueSymbols': '',
                'remaining': sum(v for k, v in counts.items() if k != ' '),
                'review': '2026-10-30 replacement; previous deletion mask does not apply'}
        pending[ROOT / 'SchemTool/input' / (name + '.schem')] = source.read_bytes()
        reviews[name] = spec
        print(name, size, 'hatches', ports, 'sha', spec['sha256'], flush=True)
    for filename, manifest in manifests.items():
        pending[OUT / filename] = (json.dumps(manifest, indent=2) + '\n').encode('utf-8')
    pending[hollow_path] = (json.dumps(hollow, indent=2) + '\n').encode('utf-8')
    (args.work / 'reviewed.json').write_text(json.dumps(reviews, indent=2) + '\n', encoding='utf-8')
    if args.write:
        for path, data in pending.items():
            path.write_bytes(data)


if __name__ == '__main__':
    main()
