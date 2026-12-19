"""Import the supplied mineral flotation blueprint without changing its source geometry."""
import argparse
from collections import Counter
import gzip
import hashlib
import json
from pathlib import Path
import re
import shutil

ROOT = Path(__file__).resolve().parents[1]
NAME = 'mineral_liberation_flotation_complex'
CASING = 'gtlcore:pikyonium_machine_casing'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    source = args.source.read_bytes()
    snapshot = json.loads((args.work / 'snapshot.json').read_text(encoding='utf-8'))
    source_digest = hashlib.sha256(source).hexdigest()
    if snapshot['sourceSha256'] != source_digest:
        raise ValueError('Snapshot does not describe the supplied blueprint')
    size = [snapshot[k] for k in ('width', 'height', 'length')]
    if size != [65, 37, 85]:
        raise ValueError('Blueprint dimensions require review')
    width, height, depth = size
    generated = args.work / 'generated/MineralLiberationFlotation'
    payload = gzip.decompress((generated / 'mineralliberationflotation.pattern.gz').read_bytes())
    rows = payload.decode('ascii').splitlines()
    if rows[0] != '65 37 85' or len(rows) != height * depth + 1:
        raise ValueError('Invalid generated resource dimensions')
    rows = rows[1:]
    if any(len(row) != width for row in rows):
        raise ValueError('Invalid generated row width')
    pairs = re.findall(r"\.where\('(.)', requiredBlock\(\"([^\"]+)\"\)\)",
                       (generated / 'WhereConditions.txt').read_text(encoding='utf-8'))
    block_symbols = {block: char for char, block in pairs}
    block_symbols.update({'minecraft:air': ' ', 'minecraft:diamond_block': 'C',
                          'minecraft:diamond_ore': 'X'})
    palette = {value: state for state, value in snapshot['palette'].items()}
    data = snapshot['blockData']
    if len(data) != width * height * depth:
        raise ValueError('Invalid source volume')
    controllers, ports, states = [], [], {}
    for i, value in enumerate(data):
        point = (i % width, i // (width * depth), i // width % depth)
        state = palette[value]
        block = state.split('[', 1)[0]
        x, y, z = point
        # Source MIN_Z faces outwards; default LEFT/UP/FRONT rotates it by 180 degrees.
        if rows[(depth - 1 - z) * height + y][width - 1 - x] != block_symbols[block]:
            raise ValueError(f'Generated geometry differs from source at {point}')
        states.setdefault(block, set()).add(state)
        if block == 'minecraft:diamond_block':
            controllers.append(point)
        elif block == 'minecraft:diamond_ore':
            ports.append(point)
    if controllers != [(32, 18, 7)] or len(ports) != 184:
        raise ValueError('Controller or hatch markers require review')
    for x, y, z in ports + controllers:
        if z != 7 or palette[data[y * width * depth + (z - 1) * width + x]] != 'minecraft:air':
            raise ValueError('Marked interface front must face MIN_Z air')
        if palette[data[y * width * depth + (z + 1) * width + x]] != CASING:
            raise ValueError('Marked interface backing casing changed')
    bindings = {' ': {'mode': 'any'}, 'C': {'mode': 'controller'},
                'X': {'mode': 'hatch', 'fallback': CASING}}
    for block, values in states.items():
        if block.startswith('minecraft:'):
            continue
        if len(values) != 1:
            raise ValueError(f'Multiple block states require review: {block}')
        state = next(iter(values))
        properties = dict(p.split('=', 1) for p in state.split('[', 1)[1][:-1].split(',')) if '[' in state else {}
        if not properties.keys() <= {'active', 'bloom', 'inverted', 'lit', 'powered'}:
            raise ValueError(f'Directional state requires review: {state}')
        bindings[block_symbols[block]] = {'mode': 'literal', 'block': block, 'properties': properties}
    counts = dict(sorted(Counter(''.join(rows)).items()))
    if set(counts) != set(bindings):
        raise ValueError('Palette does not cover every pattern symbol')
    spec = {'namespace': 'gtl_enhancedcore', 'sourceSize': size, 'size': size,
            'sourceController': [32, 18, 7], 'sourceNormal': [0, 0, -1],
            'controllerPosition': [32, 18, 77], 'controller': 'C', 'hatches': ['X'],
            'bindings': bindings, 'counts': counts, 'diamondOreMarkers': 184,
            'hatchFallback': CASING, 'sourceSchematic': f'SchemTool/input/{NAME}.schem',
            'sourceSha256': source_digest, 'sha256': hashlib.sha256(payload).hexdigest()}
    target = ROOT / 'src/main/resources/data/gtl_enhancedcore/structures'
    (target / (NAME + '.json')).write_text(json.dumps(spec, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    (target / (NAME + '.pattern.gz')).write_bytes(gzip.compress(payload, mtime=0))
    destination = ROOT / 'SchemTool/input' / (NAME + '.schem')
    if destination.exists() and destination.read_bytes() != source:
        raise ValueError('A different preserved source already exists')
    shutil.copyfile(args.source, destination)
    print(json.dumps({'size': size, 'controller': spec['controllerPosition'],
                      'sourceFront': 'MIN_Z', 'hatches': 184, 'hatchFallback': CASING,
                      'comparedCells': len(data), 'counts': counts}, ensure_ascii=False))


if __name__ == '__main__':
    main()
