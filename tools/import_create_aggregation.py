"""Pack the supplied Astral Loom, not a model generator. Run with the handoff directory."""
import gzip
import hashlib
import io
import json
from pathlib import Path
import struct
import sys

import nbtlib
import numpy as np
from PIL import Image

RES = Path(__file__).resolve().parents[1] / 'src/main/resources'
ASSETS = RES / 'assets/gtl_enhancedcore'


def pattern(root):
    spec = json.loads((root / 'handoff.json').read_text(encoding='utf8'))
    file = root / 'create_aggregation.schem'
    assert hashlib.sha256(file.read_bytes()).hexdigest() == spec['schem_sha256']
    data = nbtlib.load(file)
    w, h, d = spec['size_xyz']
    assert [data[k] for k in ('Width', 'Height', 'Length')] == [w, h, d]
    chars = {v: k for k, v in spec['symbol_map'].items()}
    chars.update({'minecraft:air': ' ', 'minecraft:diamond_block': '@', 'minecraft:diamond_ore': '#'})
    palette = np.zeros(len(chars), dtype='S1')
    for block, index in data['Palette'].items():
        palette[int(index)] = chars[block]
    # Single-byte Sponge palette. GT LEFT / UP / FRONT, with the controller facing north.
    cells = palette[np.asarray(data['BlockData']).reshape(h, d, w)].transpose(1, 0, 2)[::-1, :, ::-1]
    rows = cells.copy().view(f'S{w}').reshape(d, h)
    assert rows.tolist() == [[s.encode() for s in layer] for layer in json.load(gzip.open(root / 'aisles.json.gz'))]
    assert np.count_nonzero(cells != b' ') == spec['non_air'] == 25768
    assert cells[94, 77, 88] == b' ' and cells[126, 131, 88] == b'@'
    for port in spec['ports']:
        if port['id'] == 'controller':
            continue
        x, y, z = port['xyz']
        assert cells[d-1-z, y, w-1-x] == b'#'
        cells[d-1-z, y, w-1-x] = dict(energy_in='E', item_in='I', computation_in='R', thread_modifier='H')[port['id']]
    out = RES / 'data/gtl_enhancedcore/structures/create_aggregation.pattern.gz'
    raw = f'{w} {h} {d}\n'.encode() + b'\n'.join(cells.copy().view(f'S{w}').ravel()) + b'\n'
    out.write_bytes(gzip.compress(raw, mtime=0))
    materials = sorted(k for k in spec['quantities'] if not k.startswith('minecraft:diamond'))
    (out.parent / 'create_aggregation.materials.json').write_text(json.dumps(materials, indent=2) + '\n', encoding='utf8')


def model(file):
    with file.open('rb') as f:
        magic, version, size, length, kind = struct.unpack('<4s4I', f.read(20))
        assert (magic, version, size, kind) == (b'glTF', 2, file.stat().st_size, 0x4e4f534a)
        gltf = json.loads(f.read(length))
        length, kind = struct.unpack('<II', f.read(8))
        blob = f.read(length)

    def view(index):
        v = gltf['bufferViews'][index]
        assert 'byteStride' not in v
        offset = v.get('byteOffset', 0)
        return memoryview(blob)[offset:offset + v['byteLength']]

    def array(index):
        a = gltf['accessors'][index]
        fmt = {5121: 'u1', 5123: '<u2', 5125: '<u4', 5126: '<f4'}[a['componentType']]
        return np.frombuffer(view(a['bufferView']), fmt, offset=a.get('byteOffset', 0)).reshape(a['count'], -1)

    # Preserve embedded images, including their original crop/tint. Material ID is a 4x4 atlas tile.
    atlas = Image.new('RGB', (256, 256), 'white')
    colors = []
    for mat in gltf['materials']:
        tex = mat['pbrMetallicRoughness'].get('baseColorTexture')
        tile = 15
        if tex:
            tile = tex['index']
            image = gltf['images'][gltf['textures'][tile]['source']]
            img = Image.open(io.BytesIO(view(image['bufferView'])))
            atlas.paste(img.resize((64, 64), Image.Resampling.NEAREST), (tile % 4 * 64, tile // 4 * 64))
        strength = mat.get('extensions', {}).get('KHR_materials_emissive_strength', {}).get('emissiveStrength', 1)
        emission = np.array(mat.get('emissiveFactor', [0, 0, 0])) * strength
        # Scale hue-preservingly for the game's LDR full-bright pass.
        rgb = np.power(emission / max(1, emission.max()), 1 / 2.2)
        colors.append([*np.rint(rgb * 255), tile])
    # Pre-filter each tile separately; the shader samples two adjacent levels without atlas bleed.
    filtered = Image.new('RGB', (384, 256))
    filtered.paste(atlas)
    for lod in range(1, 7):
        size = 256 >> lod
        filtered.paste(atlas.resize((size, size), Image.Resampling.BOX), (256, 256-2*size))
    filtered.save(ASSETS / 'textures/create_aggregation.png')
    from aggregation_shell import bake
    visible = bake(gltf, array, RES / 'data/gtl_enhancedcore/collision/create_aggregation.acv.gz')
    buf = io.BytesIO()
    meshes, nodes = gltf['meshes'], gltf['nodes']
    buf.write(struct.pack('>4sHH', b'CAL1', len(meshes), len(nodes)))
    triangles = 0
    kept = 0
    for index, mesh in enumerate(meshes):
        parts = []
        for primitive in mesh['primitives']:
            attr = primitive['attributes']
            # Reflect Z once at the root at runtime. Reverse the triangle winding here.
            idx = array(primitive['indices']).reshape(-1, 3)[:, ::-1].ravel()
            vertices = np.empty(len(idx), dtype=[('pos', '>3f'), ('uv', '>2f'), ('normal', '3i1'), ('color', '4u1')])
            vertices['pos'] = array(attr['POSITION'])[idx]
            vertices['uv'] = array(attr['TEXCOORD_0'])[idx] if 'TEXCOORD_0' in attr else 0
            vertices['normal'] = np.rint(array(attr['NORMAL'])[idx] * 127)
            vertices['color'] = colors[primitive['material']]
            parts.append(vertices)
        # NumPy concatenation otherwise converts CAL1 big-endian floats to native byte order.
        faces = np.concatenate(parts, dtype=parts[0].dtype).reshape(-1, 3)
        triangles += len(faces)
        if index in visible:
            faces = faces[visible[index]]
        # Identical FX triangles compete for depth, even with double-sided rendering.
        positions = np.ascontiguousarray(np.round(faces['pos'].astype('<f4'), 4))
        keys = np.sort(positions.view('V12').reshape(-1, 3), axis=1)
        _, unique = np.unique(keys, axis=0, return_index=True)
        faces = faces[np.sort(unique)]
        kept += len(faces)
        count = faces.size
        buf.write(struct.pack('>I', count))
        assert faces.dtype["pos"].base.str == ">f4"
        buf.write(faces.tobytes())
    print("triangles", triangles, "->", kept)
    assert triangles == 263796  # Unique near-field GLB triangles, before shell filtering.
    animation, = gltf['animations']
    tracks = {}
    for channel in animation['channels']:
        target = channel['target']
        sampler = animation['samplers'][channel['sampler']]
        assert sampler['interpolation'] == 'LINEAR' and np.allclose(array(sampler['input']).ravel(), np.arange(577)/24)
        tracks[target['node'], target['path']] = array(sampler['output'])
    assert len(tracks) == 49
    order = {}

    def emit(index, parent):
        node = nodes[index]
        assert index not in order and 'matrix' not in node
        order[index] = len(order)
        prefix = node['name'].split()[0]
        fx = int(prefix[2:4]) if prefix.startswith('FX') else 0
        buf.write(struct.pack('>hhB', parent, node.get('mesh', -1), fx))
        for path, default in [('translation', [0]*3), ('rotation', [0, 0, 0, 1]), ('scale', [1]*3)]:
            values = tracks.get((index, path), [node.get(path, default)])
            buf.write(struct.pack('>H', len(values)))
            buf.write(np.asarray(values, dtype='>f4').tobytes())
        for child in node.get('children', []):
            emit(child, order[index])

    for root in gltf['scenes'][gltf['scene']]['nodes']:
        emit(root, -1)
    assert len(order) == len(nodes) == 156
    (ASSETS / 'models/formed/create_aggregation.cal.gz').write_bytes(gzip.compress(buf.getvalue(), mtime=0))


if __name__ == '__main__':
    source = Path(sys.argv[1])
    pattern(source / 'blueprint')
    model(source / 'create_aggregation.glb')
