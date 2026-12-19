"""Read-only inventory of FTB Chunks' saved claims; never changes or opens a world.

Accepts the current line-oriented FTB Chunks SNBT format and fails on unknown chunk
records rather than silently reporting a partial count. Marked force-load claims
are not a measurement of active runtime tickets or whether a factory needs them.
"""
import argparse
from collections import defaultdict
import hashlib
import json
from pathlib import Path
import re


DIMENSION = re.compile(r'^\s*"([a-z0-9_.-]+:[a-z0-9_./-]+)":\s*\[\s*$')
RECORD = re.compile(r'^\s*\{\s*x:\s*(-?\d+),\s*z:\s*(-?\d+),\s*time:\s*\d+L'
                    r'(?:,\s*force_loaded:\s*(\d+)L)?\s*\}\s*,?\s*$')


def islands(points):
    remaining = set(points)
    result = []
    while remaining:
        first = min(remaining)
        remaining.remove(first)
        pending = [first]
        min_x = max_x = first[0]
        min_z = max_z = first[1]
        count = 0
        while pending:
            x, z = pending.pop()
            count += 1
            min_x, max_x = min(min_x, x), max(max_x, x)
            min_z, max_z = min(min_z, z), max(max_z, z)
            for adjacent in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
                if adjacent in remaining:
                    remaining.remove(adjacent)
                    pending.append(adjacent)
        result.append({'chunks': count, 'chunkBounds': [min_x, min_z, max_x, max_z],
                       'blockBounds': [min_x * 16, min_z * 16, max_x * 16 + 15, max_z * 16 + 15]})
    return sorted(result, key=lambda item: (-item['chunks'], item['chunkBounds']))


def inventory(world):
    dimensions = defaultdict(lambda: {'claimed': set(), 'forced': set()})
    inputs = []
    for source in sorted((world / 'ftbchunks').glob('*.snbt')):
        data = source.read_bytes()
        digest = hashlib.sha256(data).hexdigest()
        dimension = None
        parsed = 0
        for number, line in enumerate(data.decode('utf-8-sig').splitlines(), 1):
            match = DIMENSION.fullmatch(line)
            if match:
                dimension = match[1]
                continue
            match = RECORD.fullmatch(line)
            if match:
                if dimension is None:
                    raise ValueError(f'Chunk without dimension: {source}:{number}')
                coordinate = (int(match[1]), int(match[2]))
                dimensions[dimension]['claimed'].add(coordinate)
                if match[3] is not None and int(match[3]) > 0:
                    dimensions[dimension]['forced'].add(coordinate)
                parsed += 1
            elif re.search(r'\b(?:force_loaded|x|z):', line):
                raise ValueError(f'Unsupported chunk record: {source}:{number}')
        if hashlib.sha256(source.read_bytes()).hexdigest() != digest:
            raise ValueError(f'Save metadata changed during read: {source}; retry after saving')
        inputs.append({'path': str(source), 'sha256': digest, 'records': parsed})
    if not inputs:
        raise ValueError(f'No saved FTB Chunks team files found: {world / "ftbchunks"}')
    totals = {}
    for name, points in sorted(dimensions.items()):
        totals[name] = {'claimedChunks': len(points['claimed']), 'markedForcedChunks': len(points['forced']),
                        'forcedRegions': islands(points['forced'])}
    return {'world': str(world), 'inputs': inputs, 'dimensions': totals,
            'markedForcedChunks': sum(d['markedForcedChunks'] for d in totals.values()),
            'scope': 'Saved FTB Chunks flags only; no active-ticket, block-entity or memory measurement',
            'worldOpened': False, 'worldModified': False}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--world', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    world = args.world.resolve(strict=True)
    output = args.output.resolve()
    if output.is_relative_to(world):
        parser.error('Output must be outside the source world')
    result = inventory(world)
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open('x', encoding='utf-8') as stream:
        json.dump(result, stream, ensure_ascii=False, indent=2)
    print(json.dumps({'output': str(output), 'markedForcedChunks': result['markedForcedChunks'],
                      'dimensions': result['dimensions']}, ensure_ascii=False))


if __name__ == '__main__':
    main()
