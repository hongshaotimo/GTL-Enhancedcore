"""Import the five reviewed October 13 schematics using SchemTool resources and NBT snapshots.

Run tools/SchematicSnapshot.java and SchemTool resource for each preserved input
first. The generated resources are independently compared at every source voxel.
"""
import argparse
from collections import Counter
import gzip
import hashlib
import json
from pathlib import Path
import re

from import_megastructures import ROOT, pattern_position

NAMES = ('wood_distillation', 'skeleton_shift_rift_engine', 'pcb_factory',
         'a_mass_fabricator', 'hydrothermal_leaching_complex')
REVIEWED = {
    'wood_distillation': ([47, 39, 43], [3, 11, 14], [-1, 0, 0]),
    'skeleton_shift_rift_engine': ([140, 160, 200], [0, 52, 82], [-1, 0, 0]),
    'pcb_factory': ([77, 34, 45], [7, 11, 4], [0, 0, -1]),
    'a_mass_fabricator': ([179, 131, 279], [89, 58, 278], [0, 0, 1]),
    'hydrothermal_leaching_complex': ([109, 73, 145], [12, 12, 9], [0, 0, -1]),
}


def load_geometry(name, work):
    source = ROOT / 'SchemTool/input' / (name + '.schem')
    sha = hashlib.sha256(source.read_bytes()).hexdigest()
    snapshot = json.loads((work / (name + '.snapshot.json')).read_text(encoding='utf-8'))
    size, core, normal = REVIEWED[name]
    if snapshot['sourceSha256'] != sha or [snapshot[k] for k in ('width', 'height', 'length')] != size:
        raise ValueError(f'{name}: stale snapshot or unreviewed size')
    generated = work / 'generated' / name
    raw = gzip.decompress((generated / (name.lower() + '.pattern.gz')).read_bytes())
    lines = raw.decode('ascii').splitlines()
    pw, ph, pd = (size[2], size[1], size[0]) if normal[0] else size
    if lines[0] != f'{pw} {ph} {pd}' or len(lines) != ph * pd + 1:
        raise ValueError(f'{name}: invalid SchemTool dimensions')
    rows = lines[1:]
    if any(len(row) != pw for row in rows):
        raise ValueError(f'{name}: invalid row width')
    conditions = (generated / 'WhereConditions.txt').read_text(encoding='utf-8')
    pairs = [(char, block) for char, block in re.findall(
        r"\.where\('(.)', requiredBlock\(\"([^\"]+)\"\)\)", conditions)
             if block not in {'minecraft:diamond_block', 'minecraft:diamond_ore'}]
    symbols = dict(pairs)
    block_symbols = {block: char for char, block in pairs} | {
        'minecraft:diamond_block': 'C', 'minecraft:diamond_ore': 'X', 'minecraft:air': ' '}
    palette = {value: state for state, value in snapshot['palette'].items()}
    states, ports, controllers = {}, [], []
    w, h, d = size
    if len(snapshot['blockData']) != w * h * d:
        raise ValueError(f'{name}: invalid block count')
    for i, value in enumerate(snapshot['blockData']):
        point = (i % w, i // (w*d), i // w % d)
        state = palette[value]
        block = state.split('[', 1)[0]
        x, y, z = pattern_position(point, size, tuple(normal))
        if block not in block_symbols or rows[z * ph + y][x] != block_symbols[block]:
            raise ValueError(f'{name}: source/resource mismatch at {point}: {state}')
        states.setdefault(block, set()).add(state)
        if block == 'minecraft:diamond_block':
            controllers.append(list(point))
        elif block == 'minecraft:diamond_ore':
            ports.append(point)
    if controllers != [core] or len(ports) != 24:
        raise ValueError(f'{name}: controller or hatch count changed')
    axis = 0 if normal[0] else 2
    plane_axes = [a for a in range(3) if a != axis]
    expected_ports = {tuple(core[a] + (dx if a == plane_axes[0] else dy if a == plane_axes[1] else 0)
                            for a in range(3)) for dx in range(-2, 3) for dy in range(-2, 3)} - {tuple(core)}
    if set(ports) != expected_ports:
        raise ValueError(f'{name}: hatch panel is not the reviewed 5x5 ring')
    for point in ports + [tuple(core)]:
        x, y, z = [a+b for a,b in zip(point, normal)]
        if 0 <= x < w and 0 <= y < h and 0 <= z < d:
            if palette[snapshot['blockData'][y*w*d + z*w + x]] != 'minecraft:air':
                raise ValueError(f'{name}: front face obstructed at {point}')
    return raw, symbols, states, sha


def properties(state):
    if '[' not in state:
        return {}
    values = dict(part.split('=', 1) for part in state.split('[', 1)[1][:-1].split(','))
    if not values.keys() <= {'active', 'bloom', 'inverted', 'lit', 'powered'}:
        raise ValueError('Directional state requires review: ' + state)
    return values


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    originals = json.loads((ROOT / 'src/test/resources/gtl-structure-upgrades-20261013-batch/original-bindings.json')
                           .read_text(encoding='utf-8'))
    manifest = {}
    outputs = {}
    total = 0
    for name in NAMES:
        raw, symbols, states, sha = load_geometry(name, args.work)
        size, core, normal = REVIEWED[name]
        is_new = name == 'hydrothermal_leaching_complex'
        if is_new:
            bindings = {' ': {'mode': 'any'}, 'C': {'mode': 'controller'}, 'X': {'mode': 'hatch'}}
            payload = raw
        else:
            original = originals[name]
            samples = {p['block']: p for p in original['predicates'] if p.get('block')}
            hatch = next(p for p in original['predicates'] if p.get('hatch'))
            bindings = {' ': {'mode': 'any'}, '@': {'mode': 'original', 'sample': original['controller']},
                        '#': {'mode': 'hatch', 'sample': hatch['sample'], 'block': hatch['block'],
                              'fallback': hatch['block']}}
            if name == 'wood_distillation':
                muffler = next(p for p in original['predicates'] if p.get('requiredPart'))
                bindings['#']['requiredParts'] = [{'sample': muffler['sample'], 'count': muffler['count']}]
            payload = raw.decode('ascii').translate(str.maketrans({'C': '@', 'X': '#'})).encode('ascii')
        for char, block in symbols.items():
            if len(states[block]) != 1:
                raise ValueError(f'{name}: multi-state material needs review: {block}')
            state = next(iter(states[block]))
            if not is_new and block in samples:
                old = samples[block]
                binding = {'mode': 'casing' if old.get('hatch') else 'original',
                           'sample': old['sample'], 'block': block}
            else:
                binding = {'mode': 'literal', 'block': block, 'properties': properties(state)}
            bindings[char] = binding
        pw, ph, pd = (size[2], size[1], size[0]) if normal[0] else size
        counts = dict(Counter(payload.decode('ascii').split('\n', 1)[1].replace('\n', '')))
        spec = {'namespace': 'gtl_enhancedcore' if is_new else originals[name]['id'].split(':')[0],
                'sourceSize': size, 'size': [pw, ph, pd], 'sourceController': core, 'sourceNormal': normal,
                'controllerPosition': list(pattern_position(core, size, tuple(normal))), 'bindings': bindings,
                'counts': counts, 'diamondOreMarkers': 24, 'sourceSha256': sha,
                'sha256': hashlib.sha256(payload).hexdigest()}
        if is_new:
            out = ROOT / 'src/main/resources/data/gtl_enhancedcore/structures'
        else:
            spec.update(originalSize=originals[name]['size'], controller='@', hatches=['#'],
                        hatchFallback=hatch['block'])
            manifest[name] = spec
            out = ROOT / 'src/main/resources/data/gtl_enhancedcore/structures/gtl'
        outputs[out / (name + '.pattern.gz')] = gzip.compress(payload, mtime=0)
        if is_new:
            outputs[out / (name + '.json')] = (json.dumps(spec, indent=2) + '\n').encode('utf-8')
        total += size[0] * size[1] * size[2]
        print(name, spec['size'], 'controller', spec['controllerPosition'], 'hatches=24')
    outputs[ROOT / 'src/main/resources/data/gtl_enhancedcore/structures/gtl/upgrades_20261013.json'] = (
        json.dumps(manifest, indent=2) + '\n').encode('utf-8')
    # Validate the entire set before changing any runtime resource.
    for path, content in outputs.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(content)
    print(f'Verified all {total:,} source positions against independent SchemTool geometry')


if __name__ == '__main__':
    main()
