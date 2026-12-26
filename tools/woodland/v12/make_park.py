"""Build the V13 park with the V12 gardens and surveyed machine foundations.

Run: python -B tools/woodland/v12/make_park.py [--check] [--output PATH]
Requires NumPy and SciPy. All placement and habitat choices are made offline.
"""

import argparse
import json
from collections import Counter
from pathlib import Path
import sys
import numpy as np
from scipy import ndimage as ndi

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'v11'))
from generate import encode, validate
from districts import WORLDGEN
from estate import HALF, planning, clearances
from grounds import Ground, view, state, SWATCH, MATERIALS
from botany import COLORS, TREES, MATS
from courts import Park, court, hub, workshop
from greenbelts import squares, streets, woodlots, understorey
from waterfront import pool, wetland, links
from checks import landscape, references

PRESET = 'natural_woodland_v13'
SEED = 122612
SWATCH.update(COLORS)
MATERIALS.update(
    teak=('stripped_spruce_wood', 0x866348),
    parterre=('azalea_leaves[persistent=true]', 0x679341),
    azalea_tile=('flowering_azalea_leaves[persistent=true]', 0x8EAB56),
    tile=('smooth_stone', 0xB6BBB9),
)
SWATCH.update(smooth_stone=0xB6BBB9)
MATS.update(grass_plant='minecraft:grass', rail='dark_oak_slab[type=bottom]')


class Terrain(Ground):
    lake = pool

    def __init__(self, plan, data):
        self.crossings = []
        self.reefs = 0
        self.rests = []
        self.squares = []
        self.seating = []
        self.island_landings = []
        self.terraces = []
        super().__init__(plan, data)

    def stack(self, base, *layers):
        names = tuple(state(MATS.get(k, k)) for k in layers)
        color = SWATCH[names[-1].split(':')[1].split('[')[0]]
        return self.profile(base, above=names, color=color)

    def surfaces(self, material):
        return np.array([p['surface'] == state(material) for p in self.profiles])

    def entrances(self, plan):
        before = self.roads.copy()
        super().entrances(plan)
        self.access = self.roads & ~before
        for p in [*plan['plots'], *plan['workshops']]:
            x, z = p['forecourt']
            view(self.access, (x - 1, z - 1, x + 1, z + 1))[:] = True

    def architecture(self, plan):
        scene = Park(self, plan)
        scene.access = self.access
        hub(scene)
        for p in plan['plots']:
            court(scene, p)
        for side, p in enumerate(plan['workshops']):
            workshop(scene, p, side)
        for obj in self.quays:
            scene.full.put(*obj)

        def mark(event):
            print(event, len(scene.instances), 'instances', len(self.profiles), 'profiles', flush=True)

        mark('Courts and lakes')
        rng = np.random.default_rng(SEED)

        def field(scale):
            size = 2 * HALF
            n = int(np.ceil(size / scale)) + 1
            values = rng.random((n, n), dtype='f')
            return np.clip(ndi.zoom(values, size / n, order=3, mode='reflect'), 0, 1)

        self.lake_paths = links(self, scene, plan)
        stats = dict(lakeApproaches=len(self.lake_paths), pocketGardens=squares(scene))
        streets(scene)
        mark('Streets')
        woodlots(scene, field)
        mark('Woodlots')
        stats['tileReferences'] = references(scene)
        assert stats['tileReferences'] <= 985000, stats
        print('Scene tile references', stats['tileReferences'], flush=True)
        stats.update(wetland(self, scene, plan, field))
        stats.update(understorey(scene, field))
        mark('Planting')
        counts = Counter(obj['template'] for obj in scene.instances)
        stats.update(
            trees=sum(counts[key] for key in TREES),
            treeSpecies={k: counts[k] for k in TREES},
            basins=len(plan['basins']),
        )
        return dict(
            schemaVersion=1,
            physicalSigns=False,
            authoritativeSurface=True,
            groundMap=dict(
                resource='/data/gtl_enhancedcore/worldgen/' + PRESET + '.ground.gz',
                seed=SEED,
                profiles=self.profiles,
            ),
            scene=scene.encode(),
        ), stats


def generate():
    if not __debug__:
        raise RuntimeError('Do not disable Python assertions')
    plan, data, survey = planning()
    land = Terrain(plan, data)
    arch, stats = land.architecture(plan)
    result = validate(plan, survey, land, arch['scene'])
    result.update(landscape(plan, land, arch['scene']))
    result.update(clearances(plan['plots']))
    result.update(
        stats,
        profiles=len(land.profiles),
        shared=len(data['effectiveSharedIds']),
        types=len(data['reservations']),
    )
    print(json.dumps(result, ensure_ascii=False, indent=2), flush=True)
    return {
        f'{PRESET}_layout.json': encode(plan),
        f'{PRESET}_machines.json': encode(data),
        f'{PRESET}_architecture.json': encode(arch),
        f'{PRESET}.ground.gz': land.encode(),
    }


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    parser.add_argument('--output', type=Path, default=WORLDGEN)
    args = parser.parse_args()
    for name, content in generate().items():
        path = args.output / name
        if args.check:
            if path.read_bytes() != content:
                raise SystemExit(f'Stale resource {path}')
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(content)
        print(name, len(content))
