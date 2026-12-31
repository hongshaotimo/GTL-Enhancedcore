"""Condense occupied GT pattern cells into a small set of local acoustic emitters.

No pattern creation, chunk scanning or resource deserialization per machine at runtime.
The first point is always the controller. Fixed GT layouts use LEFT, UP, FRONT.
"""
from pathlib import Path
import argparse
import gzip
import json
import zipfile
import numpy as np

ROOT = Path(__file__).resolve().parents[2]
PREFIX='data/gtl_enhancedcore/structures/'
RENAME={
    'integrated_universal_factory':'universal_joint_factory',
    'qdys':'infinity_singularity_compressor',
    'dragonfieldproliferationcorestructure':'dragon_field_proliferation_core',
    'stellarconfinementfusionreactorstructure':'stellar_confinement_fusion_reactor',
    'desulfurizer_ds01':'desulfurizer',
    'neutron_control_factory_sq1':'neutron_control_factory',
    'large_cracker_lr01':'large_cracker',
    'voidconstrainedminingfieldstructure':'void_constrained_mining_field',
}
# Repeatable, auxiliary and retired layouts have no single fixed field.
SKIP={'assembly_line_asl1','zzkzgc','ivsijiantao','head','repeat','tail'}
CONTROLLERS={'qdys':'~','lucid_etchdreamer':'C','electric_implosion_compressor':'S',
             'mega_blast_furnace':'S','large_gas_collector':'S'}


def clouds(raw, name):
    head,content=gzip.decompress(raw).split(b'\n',1)
    w,h,d=map(int,head.split())
    if max(w,h,d)<18:return
    if b'\r' in content: content=content.replace(b'\r',b'')
    grid=np.frombuffer(content.rstrip(b'\n')+b'\n','u1').reshape(d,h,w+1)[:,:,:w]
    controller=CONTROLLERS.get(name)
    if not controller:
        ones=np.flatnonzero(np.bincount(grid.ravel(),minlength=128)==1)
        controller=next((ch for ch in '@~C' if ord(ch) in ones),None)
        if not controller and len(ones)==1: controller=chr(ones[0])
        if not controller:
            print('No fixed origin', name,w,h,d,''.join(map(chr,ones)));return
    index=np.argwhere(grid==ord(controller))
    if len(index)!=1:raise ValueError((name,controller,len(index)))
    origin=index[0]
    # Coarse cells over the actual occupied shape. Choose an occupied location close to
    # each centroid so empty corners of a ring or an underpass don't become speakers.
    points=[[0,0,0]]
    step=max(14,min(44,(max(w,h,d)+5)//6))
    for z in range(0,d,step):
        for y in range(0,h,step):
            for x in range(0,w,step):
                part=grid[z:z+step,y:y+step,x:x+step]
                indices=np.argwhere((part!=32)&(part!=ord('.')))
                if len(indices)<5:continue
                best=indices[((indices-indices.mean(axis=0))**2).sum(axis=1).argmin()]
                dz,dy,dx=(best+np.array([z,y,x])-origin).tolist()
                if dx*dx+dy*dy+dz*dz<25:continue
                points.append([dx,dy,dz])
    if len(points)>1:return points


def build(file=None):
    if file:
        archive=zipfile.ZipFile(file)
        inputs={n[len(PREFIX):]:n for n in archive.namelist() if n.startswith(PREFIX) and n.endswith('.pattern.gz')}
        read=archive.read
    else:
        folder=ROOT/'src/main/resources'/PREFIX
        inputs={n.relative_to(folder).as_posix():n for n in folder.rglob('*.pattern.gz')}
        read=Path.read_bytes
    output={}
    for path,source in sorted(inputs.items()):
        if '/' in path and not (path.startswith('gtl/') and path.count('/')==1):continue
        name=Path(path).name.split('.')[0]
        if name in SKIP:continue
        pts=clouds(read(source),name)
        if pts:
            key=RENAME.get(name,name)
            assert key not in output
            output[key]=pts
    if file:archive.close()
    print('Mapped',len(output),'structures;',sum(map(len,output.values())),'points')
    return '{\n'+',\n'.join('  '+json.dumps(k)+': '+json.dumps(v,separators=(',',':')) for k,v in sorted(output.items()))+'\n}\n'


if __name__=='__main__':
    ap=argparse.ArgumentParser()
    ap.add_argument('output',type=Path)
    ap.add_argument('--jar',type=Path)
    args=ap.parse_args()
    args.output.write_bytes(build(args.jar).encode('ascii'))
