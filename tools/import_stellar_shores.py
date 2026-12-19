"""Import Two Shores from its signed-off Sponge blueprint and embedded glTF assets."""
from pathlib import Path
import gzip, hashlib, io, json, struct, sys
import nbtlib
import numpy as np
from PIL import Image
from scipy import ndimage
from scipy.spatial.transform import Rotation
from aggregation_shell import samples

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'src/main/resources'
DATA = RES / 'data/gtl_enhancedcore'
ASSETS = RES / 'assets/gtl_enhancedcore'
ID = 'stellar_vortex_space_station'


def pattern(folder):
    spec = json.loads((folder/'handoff.json').read_bytes())
    ref = spec['pattern_reference']
    file = folder/(ID+'.schem')
    assert hashlib.sha256(file.read_bytes()).hexdigest() == spec['schem_sha256']
    nbt = nbtlib.load(file)
    w,h,d = spec['size_xyz']
    assert [nbt[k] for k in ('Width','Height','Length')] == [w,h,d] == [451,219,219]
    chars = {v:k for k,v in spec['symbol_map'].items()}
    chars.update({'minecraft:air':' ', 'minecraft:diamond_block':'C', 'minecraft:diamond_ore':'X'})
    palette = np.zeros(len(nbt['Palette']), dtype='S1')
    for block, index in nbt['Palette'].items():
        palette[int(index)] = chars[block]
    cells = palette[np.asarray(nbt['BlockData']).reshape(h,d,w)].transpose(1,0,2)[::-1,:,::-1].copy()
    rows = cells.view(f'S{w}').reshape(d,h)
    assert rows.tolist() == [[s.encode() for s in layer] for layer in json.load(gzip.open(folder/'aisles.json.gz'))]
    assert np.argwhere(cells==b'X')[:,::-1].tolist() == ref['ports_in_preview_order']
    assert np.argwhere(cells==b'C')[:,::-1].tolist() == [ref['controllerPosition']]
    counts = ref['counts']
    assert all(np.count_nonzero(cells==s.encode()) == n for s,n in counts.items())
    raw = ref['header'].encode()+b'\n'+b'\n'.join(rows.ravel())+b'\n'
    base = DATA/'structures'/ID
    casing = spec['symbol_map']['D']
    bindings = {' ':{'mode':'any'}, 'C':{'mode':'controller'}, 'X':{'mode':'hatch','fallback':casing}}
    for ch,block in spec['symbol_map'].items():
        if ch not in bindings:
            bindings[ch] = dict(mode='literal',block=block,properties={})
    source = Path('SchemTool/input/two_shores')/file.name
    digest = hashlib.sha256(raw).hexdigest()
    out = dict(size=[w,h,d],controller='C',ports=ref['ports_in_preview_order'],bindings=bindings,
               sourceSha256=spec['schem_sha256'],sourceSize=[w,h,d],sourceController=ref['sourceController'],
               sourceNormal=ref['sourceNormal'],controllerPosition=ref['controllerPosition'],centerOffset=ref['centerOffset'],
               hatches=['X'],counts=counts,sourceCounts=counts,diamondOreMarkers=counts['X'],hatchFallback=casing,
               sha256=digest,rawPatternSha256=digest,sourceRevision='two-shores-20261212',sourceSchematic=source.as_posix(),
               hiddenRemoval=dict(algorithm='none',removed=0,removedBySymbol={}))
    target = ROOT/source
    target.parent.mkdir(parents=True, exist_ok=True)
    if not target.exists():
        with target.open('xb') as output:
            output.write(file.read_bytes())
    elif target.read_bytes() != file.read_bytes():
        raise ValueError(f'Preserving existing schematic: {target}')
    base.with_suffix('.pattern.gz').write_bytes(gzip.compress(raw,mtime=0))
    base.with_suffix('.json').write_bytes((json.dumps(out, indent=2)+'\n').encode())
    print('structure',spec['non_air'],flush=True)


def shell(meshes, rotation, stream):
    # Dense temporary workspace only during import. The game gets only nonempty 8^3 pages.
    r = np.array([256,144,160] if rotation is None else [32]*3)
    grid = np.zeros(r*4, dtype=bool)
    def cells(points):
        return tuple(np.floor(points*2 + 2*r+1).astype(np.int32).T)
    positions = []
    for faces in meshes:
        tri = faces['pos'].astype('f')
        if rotation is not None:
            tri = tri @ rotation.T
        tri[:,:,2] *= -1
        positions.append(tri)
        for block in np.array_split(tri, max(1,len(tri)//512)):
            for _,points in samples(block):
                grid[cells(points)] = True
    inside = ndimage.binary_fill_holes(grid)
    grid &= ~ndimage.binary_erosion(inside)
    x,y,z = np.nonzero(grid)
    del grid
    mask = np.zeros(r*2, dtype=np.uint8)
    np.bitwise_or.at(mask, (x//2,y//2,z//2), 1 << ((x&1)+2*(y&1)+4*(z&1)))
    n,m,l = r//4
    pages = mask.reshape(n,8,m,8,l,8).transpose(0,2,4,1,3,5).reshape(n,m,l,512)
    used = np.argwhere(pages.any(axis=3))
    stream.write(struct.pack('>H',len(used)))
    for page in used:
        stream.write(struct.pack('bbb',*(page-r//8)))
        stream.write(pages[tuple(page)].tobytes())
    if rotation is None:
        for dx in (0,4,-4,8,-8):
            for dy in ((-1,1) if abs(dx)==4 else (0,)):
                assert not mask[256+dx,144-40+dy,160-54:160-42].any(), 'blocked port'
        pts=np.argwhere(mask>0)-r
        print('sample',pts[np.argmax(pts[:,0])],flush=True)
    print('shell pages',len(used),'cells',len(x),flush=True)
    # Never discard a face crossing the surface, even if all its corners are buried.
    outside = ~ndimage.binary_erosion(inside,iterations=2)
    result=[]
    for faces,tri in zip(meshes,positions):
        keep=outside[cells(tri.reshape(-1,3))].reshape(-1,3).any(axis=1)
        ids=np.flatnonzero(~keep)
        for idx,points in samples(tri[ids]):
            keep[ids[idx[outside[cells(points)]]]]=True
        result.append(faces[keep])
    return result


def model(file):
    with file.open('rb') as f:
        magic,version,size,length,kind=struct.unpack('<4s4I',f.read(20))
        assert (magic,version,size,kind)==(b'glTF',2,file.stat().st_size,0x4e4f534a)
        g=json.loads(f.read(length));f.read(8);blob=f.read()
    def view(i):
        v=g['bufferViews'][i];assert 'byteStride' not in v
        start=v.get('byteOffset',0)
        return memoryview(blob)[start:start+v['byteLength']]
    def array(i):
        a=g['accessors'][i]
        return np.frombuffer(view(a['bufferView']),{5121:'u1',5123:'<u2',5125:'<u4',5126:'<f4'}[a['componentType']],offset=a.get('byteOffset',0)).reshape(a['count'],-1)
    atlas=Image.new('RGB',(1280,2176))
    for i,img in enumerate(g['images']):
        im=Image.open(io.BytesIO(view(img['bufferView']))).convert('RGB')
        if i>=10:
            assert im.size==(1280,640) and img['name']==['helios','ocean','umberworld'][i-10]
            atlas.paste(im,(0,256+(i-10)*640))
        else:
            for lod in range(7):
                s=64>>lod
                x,y=(0,0) if not lod else (256,256-8*s)
                atlas.paste(im.resize((s,s),Image.Resampling.BOX if lod else Image.Resampling.NEAREST),(x+i%4*s,y+i//4*s))
    atlas.save(ASSETS/'textures/stellar_shores.png')
    colors=[]
    for mat in g['materials']:
        t=mat['pbrMetallicRoughness'].get('baseColorTexture')
        tile=g['textures'][t['index']]['source'] if t else 15
        emission=np.array(mat.get('emissiveFactor',[0.,0.,0.]))*mat.get('extensions',{}).get('KHR_materials_emissive_strength',{}).get('emissiveStrength',1)
        if 'emissiveTexture' in mat: assert g['textures'][mat['emissiveTexture']['index']]['source']==tile
        colors.append([*np.rint((emission/max(1,emission.max()))**(1/2.2)*255),tile])
    dtype=np.dtype([('pos','<3f'),('uv','<2f'),('color','4u1'),('normal','4i1')])
    def geometry(mesh):
        parts=[]
        for prim in mesh['primitives']:
            attr=prim['attributes'];idx=array(prim['indices']).reshape(-1,3)[:,::-1]
            v=np.zeros(idx.shape,dtype=dtype)
            v['pos']=array(attr['POSITION'])[idx];v['normal'][:,:,:3]=np.rint(array(attr['NORMAL'])[idx]*127)
            if 'TEXCOORD_0' in attr:v['uv']=array(attr['TEXCOORD_0'])[idx]
            v['color']=colors[prim['material']];parts.append(v)
        return np.concatenate(parts)
    meshes=[geometry(m) for m in g['meshes']]
    assert sum(map(len, meshes)) == 738760  # Unique near-field GLB triangles, before shell filtering.
    nodes=g['nodes']; anim,=g['animations']; tracks={}
    for c in anim['channels']:
        s=anim['samplers'][c['sampler']];target=c['target']
        assert s['interpolation']=='LINEAR' and np.allclose(array(s['input']).ravel(),np.arange(577)/24)
        tracks[target['node'],target['path']]=array(s['output'])
    assert len(tracks)==39
    static=[]; order={}; dynamic=[]; labels=set()
    def emit(i,parent=-1):
        node=nodes[i];code=node['name'].split('|')[0].strip();labels.add(code)
        if code[0] in 'HDCR':
            assert set(node)=={'name','mesh'} and parent==-1
            static.append(meshes[node['mesh']]);return
        order[i]=len(dynamic);dynamic.append((parent,i,code))
        for child in node.get('children',[]):emit(child,order[i])
    for i in g['scenes'][g['scene']]['nodes']:emit(i)
    assert len(dynamic)+len(static)==127 and all('B%02d'%i in labels for i in range(1,65))
    motor=next(i for _,i,c in dynamic if c=='G01');dial=next(nodes[i]['mesh'] for _,i,c in dynamic if c=='G01M')
    physical=io.BytesIO();physical.write(b'SHV1')
    hull=np.concatenate(shell(static,None,physical))
    meshes[dial],=shell([meshes[dial]],Rotation.from_quat(tracks[motor,'rotation'][0]).as_matrix(),physical)
    (DATA/'collision/stellar_shores.bin.gz').write_bytes(gzip.compress(physical.getvalue(),mtime=0))
    # Spatial batches make frustum rejection possible even when the player is inside the station.
    bins=np.floor((hull['pos'].mean(axis=1)+[48,0,64])/[96,144,128]).astype(int)
    _,groups=np.unique(bins,axis=0,return_inverse=True);groups=groups.ravel()
    packed=[hull[groups==i] for i in range(groups.max()+1)]
    count=len(packed);lookup={}
    for _,i,_ in dynamic:
        mesh=nodes[i].get('mesh')
        if mesh is not None and mesh not in lookup:
            lookup[mesh]=len(packed);packed.append(meshes[mesh])
    buf=io.BytesIO();buf.write(struct.pack('>4sHHH',b'SHM1',len(packed),count,len(dynamic)))
    triangles=vertices=0
    for faces in packed:
        pos=np.ascontiguousarray(faces['pos']); keys=np.sort(pos.view('V12').reshape(-1,3),axis=1)
        _,unique=np.unique(keys,axis=0,return_index=True);faces=faces[np.sort(unique)]
        verts,idx=np.unique(faces.view('V28'),return_inverse=True)
        triangles+=len(faces);vertices+=len(verts)
        buf.write(struct.pack('>II6f',len(verts),faces.size,*pos.min(axis=(0,1)),*pos.max(axis=(0,1))))
        buf.write(verts.tobytes());buf.write(idx.astype('<u4').tobytes())
    for parent,i,code in dynamic:
        node=nodes[i];index=node.get('extras',{}).get('array_index',0)
        assert code[0] in 'GFTBU' and (not code.startswith('B') or index==int(code[1:]))
        mode={'G':0,'F':1,'T':1,'U':2,'B':3}[code[0]]
        mode={'T02':4,'F50':4,'F51':4,'T03':5,'T04':6}.get(code,mode)
        buf.write(struct.pack('>hhBB',parent,lookup.get(node.get('mesh'),-1),mode,index))
        for path,default in [('translation',[0]*3),('rotation',[0,0,0,1]),('scale',[1]*3)]:
            values=tracks.get((i,path),[node.get(path,default)])
            buf.write(struct.pack('>H',len(values)));buf.write(np.asarray(values,dtype='>f4').tobytes())
    print('static batches',count,'triangles',triangles,'unique vertices',vertices,flush=True)
    (ASSETS/'models/formed/stellar_shores.bin.gz').write_bytes(gzip.compress(buf.getvalue(),mtime=0))


if __name__=='__main__':
    source=Path(sys.argv[1]);pattern(source/'blueprint');model(source/(ID+'.glb'))
