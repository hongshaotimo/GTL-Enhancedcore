"""Generate the V11 preset. No client, deployment or changes to V9/V10 inputs."""

import argparse
from collections import Counter
import json
from pathlib import Path

import numpy as np
from scipy import ndimage

from districts import HALF, PRESET, WORLDGEN, FACES, layout, program
from grounds import Ground, view
from measure import load_survey
from plan import boundary, box_turn, dimensions, translate, turn


def overlaps(a, b):
    return all(a[j] <= b[j + 3] and b[j] <= a[j + 3] for j in range(3))


def validate(plan, survey, land, scene):
    """Check the final generated surfaces with every installation and frame blocked."""
    if not __debug__:
        raise RuntimeError('Generation requires Python assertions')
    assert ndimage.label(land.roads)[1] == 1, 'Disconnected road network'
    occupied = np.zeros_like(land.floor, bool)
    props = np.zeros_like(occupied)
    walk = np.array(
        [
            not p['surface'].endswith(':water') and not p['above'] and p['habitat'] == -1
            for p in land.profiles
        ],
        bool,
    )[land.floor]
    for inst in scene['instances']:
        n = inst['rotation'] // 90
        for piece in scene['templates'][inst['template']]:
            a, b, c, d, e, f = piece['bounds']
            assert 0 < b <= e <= 372
            x, z = turn(a, c, n)
            X, Z = turn(d, f, n)
            rect = (
                inst['x'] + min(x, X),
                inst['z'] + min(z, Z),
                inst['x'] + max(x, X),
                inst['z'] + max(z, Z),
            )
            view(props, rect)[:] = True
    assert not view(props, plan['aeBounds']).any()
    walk[props] = False
    half = len(land.floor) // 2
    walk[half, half] = False
    arrivals = [plan['aeForecourt']]
    positions = {(0, 1, 0)}
    for pad in plan['workshops']:
        arrivals.append(pad['forecourt'])
        x, z = pad['x'], pad['z']
        assert view(walk, (x, z, x + pad['width'] - 1, z + pad['depth'] - 1)).all()
    for plot in plan['plots']:
        tag = plot['id']
        x, z, X, Z = boundary(plot)
        front = plot['frontFacing']
        assert front in survey[tag].get('facings', ['north']), tag
        n = FACES.index(front if front in FACES else plot['upwardsFacing'])
        c = plot['controller']
        y = plot['elevation'] + 1
        top = y + plot['size'][1] - 1
        assert 1 <= y <= top <= 371 and top < plan['maxStructureHeight'], tag
        assert x <= c[0] <= X and y <= c[1] <= top and z <= c[2] <= Z, tag
        for b in [
            survey[tag]['bounds'],
            *survey[tag].get('tiers', {}).values(),
            *([survey[tag]['model']] if 'model' in survey[tag] else []),
        ]:
            a, b, c0, d, e, f = translate(box_turn(b, n), c)
            assert x <= a <= d <= X and y <= b <= e <= top and z <= c0 <= f <= Z, tag
        assert not view(occupied, plot['courtBounds']).any(), tag
        view(occupied, plot['courtBounds'])[:] = True
        frame = (x - 1, z - 1, X + 1, Z + 1)
        assert not view(props, frame).any() and not view(land.roads, frame).any(), tag
        if y == 1:
            assert view(walk, frame).all(), tag
        view(walk, frame)[:] = False
        arrivals.append(plot['forecourt'])
        modules = []
        for entry in [plot, *plot.get('controllerMarkers', [])]:
            coord = tuple(entry['controller'])
            assert (
                coord not in positions and x <= coord[0] <= X and y <= coord[1] <= top and z <= coord[2] <= Z
            ), tag
            positions.add(coord)
            if entry is plot:
                continue
            box = entry['bounds']
            assert dimensions(box) == entry['size']
            assert not any(overlaps(box, other) for other in modules), (
                'module collision',
                tag,
                entry['slot'],
            )
            modules.append(box)
    labels, _ = ndimage.label(walk)
    target = labels[half + 3, half]
    assert target
    for x, z in arrivals:
        assert (view(labels, (x - 1, z - 1, x + 1, z + 1)) == target).all(), (x, z)
    return dict(
        width=half * 2,
        sites=len(plan['plots']),
        devices=len(positions),
        arrivals=len(arrivals),
        frameHeight=plan['maxStructureHeight'],
        districts=len(plan['districts']),
        plotStages=dict(Counter(p['stage'] for p in plan['plots'])),
        raised=sum(p['elevation'] > 0 for p in plan['plots']),
        islands=len(land.islands),
        approaches=len(plan['streets']),
        templates=len(scene['templates']),
        instances=len(scene['instances']),
    )


def encode(data):
    return (json.dumps(data, ensure_ascii=False, separators=(',', ':')) + '\n').encode('utf8')


def generate(runtime=None):
    survey = load_survey(runtime) if runtime else load_survey()
    data = program(survey)
    data['surveyStatus'] = 'runtime-with-offline-models' if runtime else 'offline-candidates'
    plan = layout(data, survey, HALF)
    land = Ground(plan, data)
    architecture = land.architecture(plan)
    metrics = validate(plan, survey, land, architecture['scene'])
    metrics.update(shared=len(data['effectiveSharedIds']), types=len(data['reservations']))
    print(json.dumps(metrics, indent=2))
    return {
        f'{PRESET}_layout.json': encode(plan),
        f'{PRESET}_machines.json': encode(data),
        f'{PRESET}_architecture.json': encode(architecture),
        f'{PRESET}.ground.gz': land.encode(),
    }


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--runtime', type=Path, help='Successful full NaturalWoodlandSurvey export')
    parser.add_argument('--check', action='store_true', help='Compare without overwriting')
    parser.add_argument('--output', type=Path, default=WORLDGEN)
    args = parser.parse_args()
    files = generate(args.runtime)
    for name, content in files.items():
        path = args.output / name
        if args.check:
            if path.read_bytes() != content:
                raise SystemExit(f'Stale preset file: {name}')
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(content)
        print(name, len(content))
