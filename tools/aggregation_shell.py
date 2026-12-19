"""Bake half-block surface masks from the supplied GLB. No filled interiors in the shipping data."""
import gzip
import io
import struct
import numpy as np
from scipy import ndimage
from scipy.spatial.transform import Rotation


def samples(triangles):
    # Subdivide long edges only. The longest remaining edge spans less than half a subcell.
    ids = np.arange(len(triangles))
    while len(ids):
        edges = triangles - np.roll(triangles, -1, axis=1)
        lengths = np.einsum('ijk,ijk->ij', edges, edges)
        split = lengths.max(axis=1) > .22**2
        yield ids[~split], triangles[~split].mean(axis=1)
        ids = ids[split]
        longest = lengths[split].argmax(axis=1)
        a, b, c = triangles[split][np.arange(len(ids)), (longest + np.arange(3)[:, None]) % 3]
        mid = (a+b)*.5
        triangles = np.concatenate((np.stack((a, mid, c), 1), np.stack((mid, b, c), 1)))
        ids = np.tile(ids, 2)


def bake(gltf, array, destination):
    nodes = gltf['nodes']
    geometry = {}
    for i, mesh in enumerate(gltf['meshes']):
        if mesh['name'].startswith('FX'):
            continue
        geometry[i] = np.concatenate([array(p['attributes']['POSITION'])[array(p['indices']).reshape(-1, 3)]
                                      for p in mesh['primitives']])
    visible = {i: np.zeros(len(v), dtype=bool) for i, v in geometry.items()}
    groups = [[], [], []]

    def visit(i, parent):
        node = nodes[i]
        if node['name'].startswith('FX'):
            return
        matrix = np.eye(4)
        matrix[:3,:3] = Rotation.from_quat(node.get('rotation', [0,0,0,1])).as_matrix() * node.get('scale', [1,1,1])
        matrix[:3,3] = node.get('translation', [0,0,0])
        matrix = parent @ matrix
        if 'mesh' in node:
            group = {'G01': 1, 'G02': 2}.get(node['name'][:3], 0)
            groups[group].append((node['mesh'], matrix))
        for child in node.get('children', []):
            visit(child, matrix)

    for root in gltf['scenes'][gltf['scene']]['nodes']:
        visit(root, np.diag([1,1,-1,1]))
    buf = io.BytesIO()
    buf.write(b'ACV1')
    for group, instances in enumerate(groups):
        # One common origin for the fixed shell and the two independently rotating dials.
        radius = 112 if group == 0 else 64
        grid = np.zeros((radius*4,)*3, dtype=bool)
        def cells(xyz):
            return tuple(np.floor(xyz*2 + radius*2 + 1).astype(np.int32).T)
        # Reuse local samples across all six instances of each spindle.
        for mesh in sorted({i for i, _ in instances}):
            for _, points in samples(geometry[mesh]):
                for i, m in instances:
                    if i == mesh:
                        grid[cells(points @ m[:3,:3].T + m[:3,3])] = True
        inside = ndimage.binary_fill_holes(grid)
        shell = grid & ~ndimage.binary_erosion(inside)
        # Cull only buried faces, with a half-block safety margin. A shared face stays if any copy needs it.
        keep = ~ndimage.binary_erosion(inside, iterations=2)
        for i, m in instances:
            tri = geometry[i] @ m[:3,:3].T + m[:3,3]
            visible[i] |= keep[cells(tri.reshape(-1,3))].reshape(-1,3).any(axis=1)
            candidates = np.flatnonzero(~visible[i])
            for ids, points in samples(tri[candidates]):
                visible[i][candidates[ids[keep[cells(points)]]]] = True
        x,y,z = np.nonzero(shell)
        masks = np.zeros((radius*2,)*3, dtype=np.uint8)
        np.bitwise_or.at(masks, (x//2,y//2,z//2), 1 << ((x&1)+2*(y&1)+4*(z&1)))
        # Pages of 8^3 blocks; never allocate the empty space between the arms in game.
        n = radius//4
        pages = masks.reshape(n,8,n,8,n,8).transpose(0,2,4,1,3,5).reshape(n,n,n,512)
        used = np.argwhere(pages.any(axis=3))
        buf.write(struct.pack('>H',len(used)))
        for page in used:
            buf.write(struct.pack('bbb',*(page-radius//8)))
            buf.write(pages[tuple(page)].tobytes())
        print('shell',group, 'occupied half cells',len(x),'blocks',np.count_nonzero(masks),'pages',len(used),flush=True)
    destination.write_bytes(gzip.compress(buf.getvalue(),mtime=0))
    return visible
