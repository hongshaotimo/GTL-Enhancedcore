"""Sample SHM1 rigid tracks and morph fields in their authored frame. No game or GPU required."""
import gzip
import json
from pathlib import Path
import re
import struct
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / 'tools'))
from packed_shm import decode_shm

MODELS = ROOT / 'src/main/resources/assets/gtl_enhancedcore/models/formed'


def poses(data):
    magic, count, fixed, animated = struct.unpack_from('>4sHHH', data)
    if magic != b'SHM1' or fixed < 1 or count != fixed + animated:
        raise ValueError('Unexpected rigid format')
    at = 10
    bodies = []
    for i in range(count):
        nv, ni, *box = struct.unpack_from('>II6f', data, at)
        at += 32 + nv*28 + ni*4
        bodies.append(np.array(box).reshape((2, 3)))
    transforms = [None] * fixed
    for i in range(fixed, count):
        parent, child, _, _ = struct.unpack_from('>hhBB', data, at)
        if parent != -1 or child != i:
            raise ValueError(f'Unknown hierarchy {(i, parent, child)}')
        at += 6
        channels = []
        for size in (3, 4, 3):
            keys, = struct.unpack_from('>H', data, at)
            at += 2
            channels.append(np.frombuffer(data, '>f4', keys*size, at).reshape((-1, size)).astype(float))
            at += keys*size*4
        t, q, scale = channels
        q /= np.linalg.norm(q, axis=1, keepdims=True)
        x, y, z, w = q.T
        rotation = np.stack([1-2*y*y-2*z*z, 2*x*y-2*w*z, 2*x*z+2*w*y,
                             2*x*y+2*w*z, 1-2*x*x-2*z*z, 2*y*z-2*w*x,
                             2*x*z-2*w*y, 2*y*z+2*w*x, 1-2*x*x-2*y*y], -1).reshape((-1, 3, 3))
        transforms.append((rotation*scale[:, None, :], t))
    if len(data) != at:
        raise ValueError('Trailing pose data')
    return bodies, transforms


def swept(box, pose):
    if pose is None:
        return box
    rotation, translation = pose
    center = rotation @ box.mean(axis=0) + translation
    reach = abs(rotation) @ ((box[1] - box[0]) * .5)
    return np.array([(center - reach).min(axis=0), (center + reach).max(axis=0)])


def oriented(box, anchor, axes):
    result = (box + anchor)[:, np.abs(axes)-1] * np.sign(axes)
    return [*np.floor(result.min(axis=0)+.5).astype(int).tolist(),
            *(np.ceil(result.max(axis=0)+.5).astype(int)-1).tolist()]


def fields(spec, transforms, name):
    """Evaluate authored morph keyframes, then take their union over parent poses."""
    field = spec['field']
    suffix = '.rift.gz' if name == 'skeleton_shift_rift_engine' else '.field.gz'
    data = gzip.decompress((MODELS / (name + suffix)).read_bytes())
    nodes = list(spec['shmRanges'])
    tracks = field.get('tracks', {})
    boxes = []
    for item in field['arrays']:
        group = item['group']
        if group in tracks:
            keys = np.array(tracks[group]['keys'])
        else:
            keys = np.array(field['weights'])
        parent = spec.get('effectParents', {}).get(group, nodes[0])
        body = transforms[nodes.index(parent)]
        def xyz(location):
            at, n = location
            if n != 12*item['vertices']:
                raise ValueError(f'{name} malformed optical data')
            return np.frombuffer(data, '<f4', n // 4, at).reshape((-1, 3))
        base = xyz(item['position3'])
        deltas = [xyz(m) for m in item['morphs']]
        # Keep channel correlations. Independent channel AABBs overestimate long
        # conveyor paths and can incorrectly double the apparent machine height.
        weights = np.unique(keys.astype(np.float32), axis=0)
        if not deltas:
            extent = np.array([base.min(axis=0), base.max(axis=0)])
        else:
            delta = np.array(deltas).reshape((len(deltas), -1))
            active = np.flatnonzero(delta.any(axis=1))
            if not len(active):
                extent = np.array([base.min(axis=0), base.max(axis=0)])
            else:
                delta = delta[active]
                weights = np.unique(weights[:, active], axis=0)
                lo, hi = np.full(3, np.inf), np.full(3, -np.inf)
                stride = max(1, (4 << 20) // base.size)
                for index in range(0, len(weights), stride):
                    xyz_values = weights[index:index+stride] @ delta
                    xyz_values += base.reshape(-1)
                    # Axis-sliced reduction is cheaper than width-three reduction for large arrays.
                    for j in range(3):
                        samples = xyz_values[:, j::3]
                        lo[j] = min(lo[j], samples.min())
                        hi[j] = max(hi[j], samples.max())
                extent = np.array([lo, hi])
        boxes.append(swept(extent, body))
    boxes = np.array(boxes)
    return np.array([boxes[:, 0].min(axis=0), boxes[:, 1].max(axis=0)])


def ctv1(name):
    path = ROOT / 'src/main/resources/data/gtl_enhancedcore/collision' / (name + '.bin.gz')
    data = gzip.decompress(path.read_bytes())
    magic, count = struct.unpack_from('>4sH', data)
    if magic != b'CTV1' or len(data) != 6 + 515*count:
        raise ValueError(f'{name} invalid contact grid')
    cells = []
    for i in range(count):
        at = 6 + 515*i
        page = np.array(struct.unpack_from('>bbb', data, at))
        indices = np.flatnonzero(np.frombuffer(data, 'u1', 512, at+3))
        cells.append(8*page + np.stack((indices >> 6, indices >> 3 & 7, indices & 7), axis=1))
    cells = np.concatenate(cells)
    return np.array([cells.min(axis=0)-.5, cells.max(axis=0)+.5])


def throne():
    result = {}
    # ThroneShell.bounds also covers ribbons to the next seat. Its generous
    # optical envelope must not be used as a hard module-to-module collider.
    for path in sorted(MODELS.glob('helio*.bin.gz')):
        name = path.name.removesuffix('.bin.gz')
        spec = json.loads((MODELS.parents[1] / 'formed_metadata' / (name+'.timeline.json')).read_text('utf8'))
        bodies, transforms = poses(decode_shm(path.read_bytes()))
        meshes, contacts = [], [ctv1(name)]
        mirror = np.diag([-1, 1, -1])
        for part, box, pose in zip(spec['nodes'], bodies, transforms, strict=True):
            if part['tag'] != 0:
                continue  # Shader-only Y04 impact plane.
            meshes.append(swept(box, pose))
            if pose is not None:
                surface = ctv1(name + '_' + part['name'].lower())
                rotation, offset = pose
                contacts.append(swept(surface, (mirror @ rotation @ mirror, offset @ mirror)))
        def envelope(boxes, axes):
            points = np.concatenate(boxes)
            hull = np.array([points.min(axis=0), points.max(axis=0)])
            return oriented(hull, [0, 7, 7*axes[2]//3], axes)
        # D M D contact transform. The authored mesh itself uses the D basis.
        geometry = envelope(meshes, (-1, 2, -3))
        mask = envelope(contacts, (1, 2, 3))
        result[name] = dict(rigid=geometry, contact=mask, frames=spec['samples'],
                            optical=[-14, -4, -7, 14, 26, 21])
    if len(result) != 5:
        raise ValueError('Expected 5 interchangeable thermal modules')
    return result


def scan():
    result = {}
    for path in sorted(MODELS.glob('*.timeline.json')):
        name = path.name.removesuffix('.timeline.json')
        if name.startswith('assembly_line_asl1'):
            continue
        spec = json.loads(path.read_text(encoding='utf8'))
        if name == 'skeleton_shift_rift_engine':
            anchor = [0, 26, 0]
        elif 'coordinates' in spec:
            anchor = list(map(int, re.search(r'Add \((.*?)\)', spec['coordinates'])[1].split(',')))
        else:
            continue  # Authored shells without rigid tracks are read by measure.py.
        axes = (-1, 2, -3)
        if name in ('a_mass_fabricator', 'macro_atomic_resonant_fragment_stripper', 'qft',
                    'space_scaling_instrument', 'star_ultimate_material_forge_factory',
                    'dimensionally_transcendent_plasma_forge', 'dimensionally_transcendent_mixer',
                    'element_copying', 'skeleton_shift_rift_engine'):
            axes = (1, 2, 3)
        if name == 'taixu_turbid_array':
            axes = (-1, -3, -2)
        if name == 'electric_implosion_compressor':
            # Eic2Contacts offsets the origin first and reverses X/Z locally.
            axes = (1, 2, 3)
            anchor = [-anchor[0], anchor[1], -anchor[2]]
        bodies, transforms = poses(decode_shm((MODELS / (name+'.bin.gz')).read_bytes()))
        boxes = np.array([swept(box, pose) for box, pose in zip(bodies, transforms)])
        hull = np.array([boxes[:, 0].min(axis=0), boxes[:, 1].max(axis=0)])
        optical = fields(spec, transforms, name)
        result[name] = dict(anchor=anchor, axes=axes, bodies=len(bodies), rigid=oriented(hull, anchor, axes),
                            field=oriented(optical, anchor, axes), frames=spec.get('frames'))
    result.update(throne())
    return result
