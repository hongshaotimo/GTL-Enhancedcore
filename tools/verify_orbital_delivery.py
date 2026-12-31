"""Verify the five orbital deliveries against a built/reobfuscated production JAR."""
import argparse
from collections import Counter
import gzip
import hashlib
import io
import json
import math
import re
from pathlib import Path
import struct
import zipfile

if __package__:
    from .packed_shm import decode_shm, matches_resource, packed_name
else:
    from packed_shm import decode_shm, matches_resource, packed_name

PROFILES = {
    'star_core_stripper': ('star_core_stripper', 486, 17059, 111, 34),
    'dragon_field_proliferation_core': ('dragonfieldproliferationcorestructure', 555, 20491, 5, 53),
    'stellar_confinement_fusion_reactor': ('stellarconfinementfusionreactorstructure', 484, 20900, 10, 62),
    'universal_joint_factory': ('integrated_universal_factory', 128, 3397, 15, 24),
    'astral_wings': None,
}
# Pin the reviewed SHM1 inventories independently of the production renderer.
INVENTORIES = {
    'star_core_stripper': ('SC-2', 53, 1, 125, 254646),
    'dragon_field_proliferation_core': ('DF-3.1', 23, 8, 15, 430092),
    'stellar_confinement_fusion_reactor': ('SF-5', 35, 10, 34, 447906),
    'universal_joint_factory': ('UJ-2', 21, 5, 16, 166176),
    'astral_wings': ('AW-4', 14, 1, 37, 94508),
}
ASSETS = 'assets/gtl_enhancedcore/'
DATA = 'data/gtl_enhancedcore/'


def sha(data):
    return hashlib.sha256(data).hexdigest()


def obj(path):
    return json.loads(path.read_text(encoding='utf-8'))


def need(condition, detail):
    if not condition:
        raise ValueError(detail)


def model(data, timeline, expected):
    f = io.BytesIO(decode_shm(data))
    need(f.read(4) == b'SHM1', 'SHM1 signature')
    meshes, fixed, instances = struct.unpack('>HHH', f.read(6))
    need([meshes, fixed, instances] == expected[:3], 'SHM1 inventory')
    nodes = timeline['nodes']
    need(len(nodes) == fixed + instances and timeline['ticks'] == 160 and timeline['samples'] == 193, 'timeline vs SHM1')
    indices = 0
    draws = Counter()
    for _ in range(meshes):
        verts, count = struct.unpack('>II', f.read(8))
        need(verts > 0 and count > 0 and count % 3 == 0, 'mesh counts')
        indices += count
        f.seek(24 + 28 * verts + 4 * count, 1)
    for node in nodes[fixed:]:
        parent, mesh, mode, tag = struct.unpack('>hhBB', f.read(6))
        need(parent == -1 and fixed <= mesh < meshes and (mesh, mode, tag) == (node['mesh'], node['mode'], node['tag']), 'SHM1 node mapping')
        draws[mesh, tag] += 1
        for width in (3, 4, 3):
            size, = struct.unpack('>H', f.read(2))
            need(size in (1, 193), 'animation track length')
            f.seek(size * width * 4, 1)
    need(indices == expected[3] * 3 and f.tell() == f.getbuffer().nbytes and max(draws.values()) <= 32, 'triangles, EOF or instance limit')
    return meshes


def approved_shaders(jar, baseline, path):
    """An intentional finish revision is not a waiver for an arbitrary resource change."""
    prefix = ASSETS + 'shaders/'
    def entries(archive):
        shaders = [n for n in archive.namelist() if n.startswith(prefix) and not n.endswith('/')]
        need(len(shaders) == len(set(shaders)), 'Duplicate shader entries')
        return {n: sha(archive.read(n)) for n in shaders}

    def unique(pairs):
        result = dict(pairs)
        need(len(result) == len(pairs), 'Duplicate material key')
        return result

    approved = json.loads(path.read_text(encoding='utf-8'), object_pairs_hook=unique)
    old = entries(baseline)
    new = entries(jar)
    need(old.keys() <= new.keys(), 'Deleted shader')
    delta = {n for n, digest in new.items() if old.get(n) != digest}
    need(delta and set(approved) == delta, 'Unlisted shader delta or outdated revision list')
    for n, row in approved.items():
        need(re.fullmatch(r'assets/gtl_enhancedcore/shaders/(?:core|include)/[\w./-]+\.(?:vsh|fsh|glsl)', n)
             and '..' not in n.split('/') and n.startswith(prefix), 'Not a shader: ' + n)
        need(row['before'] == old.get(n, 'new') and row['after'] == new[n]
             and row['purpose'].strip() and row['evidence'], 'Invalid material revision: ' + n)
    return approved


def check_six(jar):
    """AW-6 is authored in this project. Check the shipped files and the actual tip vertices."""
    source = Path(__file__).resolve().parents[1] / 'src/main/resources'
    paths = ('models/formed/astral_wings.bin.gz', 'formed_metadata/astral_wings.timeline.json',
             'formed_metadata/astral_wings.anchors.json', 'models/item/astral_wings.json',
             'textures/item/astral_wings.png', 'textures/astral_wings.png', 'textures/astral_wings_field.png',
             'textures/astral_wings_field.png.mcmeta', 'textures/astral_wings_trail.png',
             'shaders/core/astral_wings.vsh', 'shaders/core/astral_wings.fsh', 'shaders/core/astral_wings.json')
    entries = {ASSETS + path for path in paths}
    for path in entries:
        name = packed_name(jar, path)
        need(jar.namelist().count(name) == 1 and matches_resource(path, jar.read(name), (source / path).read_bytes()),
             'AW-6 resource mismatch: ' + path)
    timeline, anchors = (json.loads(jar.read(ASSETS + p)) for p in paths[1:3])
    need(timeline['revision'] == anchors['revision'] == 'AW-6' and timeline['id'] == 'gtl_enhancedcore:astral_wings',
         'AW-6 model identity')
    expected = [13, 1, 12, 83584]
    blob = jar.read(ASSETS + paths[0])
    model(blob, timeline, expected)
    nodes = {n['name']: n for n in timeline['nodes'][1:]}
    need({(n['name'], n['mode'], n['tag']) for n in nodes.values()} ==
         {(f'{side}_P{i}_1', 1, 0 if i < 3 else 2) for side in 'LR' for i in range(6)}
         and {n['mesh'] for n in nodes.values()} == set(range(1, 13)), 'AW-6 solid and luminous fans')
    tips = anchors['tips']
    need(len(tips) == 4 and {(a['side'], a['lane'], a['part'], a['quill']) for a in tips} ==
         {(s, i, i+1, 0) for s in (-1, 1) for i in range(2)}, 'AW-6 trail assignments')
    f = io.BytesIO(decode_shm(blob))
    f.seek(10)
    vertices = []
    for i in range(expected[0]):
        count, indices = struct.unpack('>II', f.read(8))
        f.seek(24, 1)
        vertices.append(f.read(28 * count))
        f.seek(4 * indices, 1)
    need(set(vertices[0][21::28]) == {0} and set(vertices[0][22::28]) == {0, 5}, 'AW-6 clasp and vanes')
    for n in nodes.values():
        fan = int(n['name'].split('_P')[1][0]) % 3
        data = vertices[n['mesh']]
        need(set(data[21::28]) == {fan+1}, 'AW-6 fan mismatch: ' + n['name'])
        need(set(data[22::28]) == ({0} if n['tag'] else set(range(5))), 'AW-6 quill IDs: ' + n['name'])
    for a in tips:
        hand = 'L' if a['side'] < 0 else 'R'
        mesh = nodes[f"{hand}_P{a['part']}_1"]['mesh']
        points = (v[:3] for v in struct.iter_unpack('<3f10xBB4x', vertices[mesh]) if v[3] == a['quill'] and v[4] == 1)
        need(min(math.dist(p, a['local']) for p in points) < .003, 'AW-6 disconnected tip')
    uniforms = json.loads(jar.read(ASSETS + paths[-1]))['uniforms']
    required = {'FlightL', 'FlightR', 'SparL', 'SparR', 'TailL', 'TailR', 'FlightState'}
    need(required <= {u['name'] for u in uniforms if u['count'] == 4 and u['type'] == 'float'}, 'AW-6 bend inputs')
    return entries, dict(revision='AW-6', runtime=len(entries), meshes=expected[0], triangles=expected[3])


def check(jar, root, approved=None):
    # Batch runtime.sha256 predates the individual remakes. The new ZIP deliveries
    # list JAR paths in resources, whereas runtime uses the offline file layout.
    used, result = set(), {}
    manifest = json.loads(jar.read(DATA + 'structures/hollow/manifest.json'))['resources']
    for name, profile in PROFILES.items():
        if name == 'astral_wings' and json.loads(jar.read(ASSETS + 'formed_metadata/astral_wings.timeline.json')).get('revision') == 'AW-6':
            entries, result[name] = check_six(jar)
            need(not used.intersection(entries), 'Duplicate AW-6 resources')
            used.update(entries)
            continue
        folder = root / name
        final = obj(folder / 'checks/final.json')
        revision, *expected = INVENTORIES[name]
        triangles = final['model']['unique_triangles'] if revision == 'SF-5' else final['unique_triangles']
        need(final['revision'] == revision and triangles == expected[3], name + ' revision or triangle count')
        if revision in ('AW-4', 'UJ-2'):
            index = final['resources']
            need(final['inventory'] == expected, name + ' delivery inventory')
        else:
            lines = (folder / 'runtime.sha256').read_text().splitlines()
            index = dict(line.split()[::-1] for line in lines if line.strip())
        entries = set()
        for path, digest in final['runtime'].items():
            entry = path.replace('/models/formed/', '/formed_metadata/') if path.endswith(('.timeline.json', '.anchors.json')) else path
            need(entry not in used and jar.namelist().count(packed_name(jar, entry)) == 1, entry + ' duplicate or missing')
            source = (folder / 'runtime' / path).read_bytes()
            need(index[entry] == digest == sha(source), 'Original delivery mismatch: ' + entry)
            packed = jar.read(packed_name(jar, entry))
            if approved is not None and entry in approved:
                revision_row = approved[entry]
                need(entry.startswith(ASSETS + 'shaders/') and revision_row['before'] == digest
                     and revision_row['after'] == sha(packed), 'Unverified finish change: ' + entry)
            else:
                need(matches_resource(entry, packed, source), entry)
            used.add(entry)
            entries.add(entry)
        need(entries == set(index), name + ' runtime manifest')
        for ext in ('timeline', 'anchors'):
            need(ASSETS + f'models/formed/{name}.{ext}.json' not in jar.namelist(), 'misplaced ' + ext)
        timeline = json.loads(jar.read(ASSETS + f'formed_metadata/{name}.timeline.json'))
        meshes = model(jar.read(ASSETS + f'models/formed/{name}.bin.gz'), timeline, expected)
        rec = result[name] = dict(revision=revision, runtime=len(entries), meshes=meshes, triangles=triangles)
        if profile is None:
            nodes = timeline['nodes'][1:]
            feathers = {f'{side}_P{part}_{mode}' for side in 'LR' for part in range(6) for mode in (1, 2, 4)}
            need({n['name'] for n in nodes if n['mode']} == feathers and all(n['tag'] == 0 for n in nodes)
                 and all(n['name'].endswith('_' + str(n['mode'])) for n in nodes if n['mode']), 'AW-4 feather rows')
            anchors = json.loads(jar.read(ASSETS + 'formed_metadata/astral_wings.anchors.json'))
            tips = anchors['tips']
            need(anchors['revision'] == 'AW-4' and len(tips) == 4 and
                 {(t['side'], t['lane'], t['part'], t['quill']) for t in tips} ==
                 {(side, lane, lane, quill) for side in (-1, 1) for lane, quill in enumerate((1, 5))}, 'AW-4 tip anchors')
            uniforms = json.loads(jar.read(ASSETS + 'shaders/core/astral_wings.json'))['uniforms']
            need({'FlightL', 'FlightR'} <= {u['name'] for u in uniforms if u['count'] == 4}, 'AW-4 bend inputs')
            stem = 'src/main/java/com/gtl/enhancedcore/client/item/AstralFlightRig.java'
            need(sha(Path(stem).read_bytes().replace(b'\r\n', b'\n')) == final['flight']['java_source'] == sha((folder / 'motion/AstralFlightRig.java').read_bytes().replace(b'\r\n', b'\n')), 'AW-4 flight rig source')
            continue
        stem, pages, cells, height, depth = profile
        normal = DATA + f'structures/{stem}.pattern.gz'
        hollow = DATA + f'structures/hollow/{stem}.pattern.gz'
        packed = jar.read(normal)
        raw = gzip.decompress(packed)
        w, h, d = map(int, raw.splitlines()[0].split())
        rows = raw.decode('ascii').splitlines()[1:]
        handoff = obj(folder / 'blueprint/handoff.json')
        need(jar.read(hollow) == packed and [w, h, d] == handoff['size_xyz'] and len(rows) == d * h and all(len(row) == w for row in rows), normal)
        chars = Counter(''.join(rows))
        need(chars == handoff['counts'] and chars.get(' ', 0) == (0 if revision == 'SF-5' else final['pass_through']), 'air, pass-through, solids and ports')
        mx, my, mz = handoff['work_cell']
        need(my == 0 and rows[(d-1-mz+depth)*h+height][w-1-mx] == 'C', 'controller work origin')
        need(len({tuple(p['pattern_xyz']) for p in handoff['ports']}) == chars['C'] + chars['X'] + chars['Q'], 'port count / uniqueness')
        for port in handoff['ports']:
            x, y, z = port['pattern_xyz']
            need(rows[z*h+y][x] == port['symbol'] and [x-(w-1-mx), y, z-(d-1-mz)] == port['model'], 'port symbol or coordinate')
        if name == 'universal_joint_factory':
            panel = obj(folder / 'blueprint/panel.json')['positions']
            need(len(panel) == 143 and Counter(p['assignment'] for p in panel) == {'A':109,'Service':1,'IN':30,'C':1,'Power':2}, 'panel layout')
        desired = obj(folder / 'blueprint/manifest.entry.json')['/' + normal]
        need(manifest['/' + normal] == desired and desired['sourceSha256'] == sha(raw) == desired['optimizedSha256'], 'hollow manifest')
        shell = gzip.decompress(jar.read(DATA + f'collision/{name}.bin.gz'))
        need(shell[:6] == b'CTV1' + struct.pack('>H', pages) and len(shell) == 6 + 515 * pages, 'CTV1 format')
        page_ids = {shell[i:i+3] for i in range(6, len(shell), 515)}
        need(len(page_ids) == pages and sum(sum(bool(v) for v in shell[i+3:i+515]) for i in range(6, len(shell), 515)) == cells, 'CTV1 page and cell count')
        rec.update(grid=w*h*d, ports=chars['X']+chars['Q'], passThrough=chars.get(' ',0), ctvPages=pages, ctvCells=cells)
    need(len(used) == 58, 'runtime inventory')
    return result


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--jar', type=Path, required=True)
    p.add_argument('--delivery', type=Path)
    p.add_argument('--wings-only', action='store_true', help='Verify the in-tree AW-6 release without external machines')
    p.add_argument('--material-revisions', type=Path, help='Approved exact shader changes; default is original delivery')
    p.add_argument('--baseline-jar', type=Path, help='Before the material edits, with original delivery shaders')
    args = p.parse_args()
    with zipfile.ZipFile(args.jar) as jar:
        if bool(args.material_revisions) != bool(args.baseline_jar):
            p.error('--material-revisions and --baseline-jar must be supplied together')
        approved = None
        if args.material_revisions:
            with zipfile.ZipFile(args.baseline_jar) as baseline:
                approved = approved_shaders(jar, baseline, args.material_revisions)
        if not args.wings_only and args.delivery is None:
            p.error('--delivery is required for the full inventory')
        receipt = {'astral_wings': check_six(jar)[1]} if args.wings_only else check(jar, args.delivery, approved)
    print(json.dumps({'status':'PASS', 'jarSha256':sha(args.jar.read_bytes()), 'machines':receipt, 'approvedShaders':sorted(approved or {})}, indent=2))
