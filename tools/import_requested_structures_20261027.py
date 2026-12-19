"""Import the three user-reviewed schematics through independently verified SchemTool output."""
import argparse
from collections import Counter
import copy
import gzip
import hashlib
import json
from pathlib import Path
import re
from import_megastructures import ROOT, pattern_position

TARGETS = {
    'mega_extractor': ('manifest.json', [97, 97, 61], [48, 25, 0], 174, '9fa0a7a01c28a83ef617ac7e3fecb7c4c967ff534914e97d0df7016b82e90268'),
    'advanced_vacuum_drying_furnace': ('manifest.json', [57, 49, 69], [28, 26, 1], 58, 'd64412d4fd6439d59d161b17ef6f7b7009f8a88b00df529db65fbcc22ceb812f'),
    'antientropy_condensation_center': ('upgrades.json', [93, 75, 84], [46, 15, 20], 196, '169836b04d07e4ce5b261f7c5b69e75cba3d89989613609605910f5cabb2fa75'),
}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    out = ROOT / 'src/main/resources/data/gtl_enhancedcore/structures/gtl'
    manifests = {f: json.loads((out / f).read_text(encoding='utf-8')) for f, *_ in TARGETS.values()}
    originals = json.loads((ROOT / 'src/test/resources/gtl-megastructures/original/bindings.json').read_text(encoding='utf-8'))
    pending = {}
    hollow_path = out.parent / 'hollow/manifest.json'
    hollow = json.loads(hollow_path.read_text(encoding='utf-8'))
    for name, (filename, size, core, ports, sha) in TARGETS.items():
        snapshot = json.loads((args.work / (name + '.snapshot.json')).read_text(encoding='utf-8'))
        source = ROOT / 'SchemTool/input' / (name + '.schem')
        if hashlib.sha256(source.read_bytes()).hexdigest() != sha or snapshot['sourceSha256'] != sha:
            raise ValueError(name + ': source differs from reviewed installed revision')
        if [snapshot[k] for k in ('width', 'height', 'length')] != size:
            raise ValueError(name + ': unexpected source dimensions')
        generated = args.work / 'generated' / name / 'Generated'
        raw = gzip.decompress((generated / 'generated.pattern.gz').read_bytes())
        lines = raw.decode('ascii').splitlines()
        w, h, d = size
        if lines[0] != f'{w} {h} {d}' or len(lines) != h*d+1 or any(len(row) != w for row in lines[1:]):
            raise ValueError(name + ': invalid generated resource')
        conditions = (generated / 'WhereConditions.txt').read_text(encoding='utf-8')
        pairs = re.findall(r"\.where\('(.)', requiredBlock\(\"([^\"]+)\"\)\)", conditions)
        symbols = {block: char for char, block in pairs if block != 'minecraft:diamond_ore'}
        symbols.update({'minecraft:air': ' ', 'minecraft:diamond_block': 'C', 'minecraft:diamond_ore': 'X'})
        palette = {value: state for state, value in snapshot['palette'].items()}
        states, controllers, hatch_points = {}, [], []
        if len(snapshot['blockData']) != w*h*d:
            raise ValueError(name + ': invalid voxel count')
        for index, value in enumerate(snapshot['blockData']):
            point = [index % w, index // (w*d), index // w % d]
            state = palette[value]; block = state.split('[', 1)[0]
            x, y, z = pattern_position(point, size, (0, 0, -1))
            if block not in symbols or lines[1+z*h+y][x] != symbols[block]:
                raise ValueError(f'{name}: source/resource mismatch at {point}')
            states.setdefault(block, set()).add(state)
            if block == 'minecraft:diamond_block': controllers.append(point)
            if block == 'minecraft:diamond_ore': hatch_points.append(point)
        if controllers != [core] or len(hatch_points) != ports:
            raise ValueError(name + ': interface differs from reviewed revision')
        for x,y,z in controllers + hatch_points:
            if z > 0 and palette[snapshot['blockData'][y*w*d+(z-1)*w+x]].split('[',1)[0] != 'minecraft:air':
                raise ValueError(name + ': obstructed front interface')
        spec = copy.deepcopy(manifests[filename][name])
        bindings = {key: copy.deepcopy(spec['bindings'][key]) for key in (' ', '@', '#')}
        by_block = {b['block']: b for key,b in spec['bindings'].items() if key not in (' ', '@', '#') and 'block' in b}
        if name in originals:
            for item in originals[name]['predicates'].values():
                block = item['block']
                if block not in by_block:
                    by_block[block] = {'mode': 'original', 'sample': item['sample'], 'block': block}
        for block, char in symbols.items():
            if block.startswith('minecraft:'): continue
            if block not in states: continue
            if len(states[block]) != 1: raise ValueError(name + ': multiple block states')
            state = next(iter(states[block])); properties = {}
            if '[' in state:
                properties = dict(p.split('=',1) for p in state.split('[',1)[1][:-1].split(','))
            if not properties.keys() <= {'active','bloom','inverted','lit','powered'}:
                raise ValueError(name + ': unsupported directional block state')
            if block == bindings['#']['block']:
                binding = {'mode':'casing','sample':bindings['#']['sample'],'block':block}
            elif block in by_block:
                binding = copy.deepcopy(by_block[block])
            else:
                binding = {'mode':'literal','block':block,'properties':properties}
            if block.endswith('_lamp'):
                binding = {'mode':'literal','block':block,'properties':properties}
            bindings[char] = binding
        payload = raw.decode('ascii').translate(str.maketrans({'C':'@','X':'#'})).encode('ascii')
        spec.update(sourceSize=size, size=size, sourceController=core, sourceNormal=[0,0,-1],
                    controllerPosition=list(pattern_position(core,size,(0,0,-1))), bindings=bindings,
                    counts=dict(Counter(payload.decode('ascii').split('\n',1)[1].replace('\n',''))),
                    diamondOreMarkers=ports, sourceSha256=sha, sha256=hashlib.sha256(payload).hexdigest(),
                    sourceRevision='user-request-20261027', sourceSchematic='SchemTool/input/' + name + '.schem')
        spec.pop('casingReplacements', None)
        manifests[filename][name] = spec
        pending[out / (name + '.pattern.gz')] = gzip.compress(payload, mtime=0)
        resource = '/data/gtl_enhancedcore/structures/gtl/' + name + '.pattern.gz'
        # A deletion mask belongs to exactly one geometry revision. Keep the new
        # source intact until its independent opacity review has been repeated.
        hollow['resources'][resource] = {'resource': resource, 'size': size,
            'sourceSha256': spec['sha256'], 'removed': 0, 'removedBySymbol': {},
            'opaqueSymbols': '', 'remaining': sum(v for k,v in spec['counts'].items() if k != ' '),
            'review': '2026-10-27 source replacement; no hidden deletion applied'}
        print(name, size, 'hatches', ports, 'sha', spec['sha256'])
    for filename, manifest in manifests.items():
        pending[out / filename] = (json.dumps(manifest, ensure_ascii=False, indent=2)+'\n').encode('utf-8')
    pending[hollow_path] = (json.dumps(hollow, ensure_ascii=False, indent=2)+'\n').encode('utf-8')
    for path, data in pending.items(): path.write_bytes(data)

if __name__ == '__main__': main()
