"""Acceptance checks for staged geometry, independent of its generation routines."""
import gzip
import hashlib
import json
import re
from pathlib import Path
import numpy as np
from scipy.ndimage import label
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT/'src/main/resources/data/gtl_enhancedcore/structures'
JAVA = ROOT/'src/main/java/com/gtl/enhancedcore'
HERE = Path(__file__).resolve().parent
IV = ['plasma_machine_tool','hadron_catalytic_refinery','quantum_mass_spectrum_array','superconducting_fusion_assembler']
OLD = ['large_furnace','steam_platform','ore_plant','zzkzgc','qdys']
FIELDS = ['weather_anchor','causality_terminal']

def read(path):
    rows=gzip.decompress(path.read_bytes()).splitlines()
    w,h,d=map(int,rows.pop(0).split())
    assert len(rows)==h*d and all(len(r)==w for r in rows),str(path)
    return np.frombuffer(b''.join(rows),dtype='S1').reshape(d,h,w)

def normalized(a,name):
    a=a.copy()
    if name=='large_furnace':
        a[np.isin(a,[b'B',b'C',b'G',b'K',b'M'])]=b'b'
        a[a==b'I']=b'H'
    return a

def main():
    report={}
    historic=json.loads((ROOT/'src/test/resources/structure-baseline.json').read_text())
    for name,entry in historic.items():
        raw=gzip.decompress((HERE/'originals'/name).read_bytes())
        assert hashlib.sha256(raw.split(b'\n',1)[1]).hexdigest()==entry['sha256'],f'Original changed: {name}'
    for name in OLD+IV+FIELDS:
        a=read(RES/(name+'.pattern.gz'))
        occupied=(a!=b' ') & (a!=b'.')
        _,components=label(occupied)
        if name!='weather_anchor': assert components==1,(name,'floating components',components)
        ctrl=b'A' if name=='large_furnace' else b'~' if name=='qdys' else b'C'
        positions=np.argwhere(a==ctrl)
        assert len(positions)==1,(name,'controller count')
        z,y,x=map(int,positions[0])
        assert z==a.shape[0]-1 or name=='qdys',(name,'front facing')
        if name in IV:
            assert set(np.unique(a))<=set([b' ',b'C',b'X',b'Q',b'A',b'B',b'D',b'G',b'I',b'J'])
            assert np.array_equal(a,a[:,:,::-1]),(name,'asymmetric details')
            port=a[z,y-1:y+2,x-1:x+2]
            assert int((port==b'X').sum())==8,(name,'3x3 hatch panel')
            assert (a[z-1,y-1:y+2,x-1:x+2]!=b' ').all(),(name,'unsupported port')
            # The whole controller face accepts hatches: the 7x5 apron bounding the
            # controller is 'Q' (outer ring) + 'X' (inner 3x3) + 'C'. Wider body
            # shoulders beyond that apron may stay plain casing 'I'.
            q=np.argwhere(a==b'Q')
            assert len(q)==26,(name,'hatch apron tile count',len(q))
            assert set(q[:,0])=={z},(name,'hatch apron must be the front slice only')
            assert int((a[z]==b'Q').sum())==len(q),(name,'hatch apron count mismatch')
            # Apron spans x-3..x+3 and y-2..y+2 around the controller.
            assert (q[:,2].min(),q[:,2].max(),q[:,1].min(),q[:,1].max())==(x-3,x+3,y-2,y+2),\
                (name,'hatch apron bounds')
            # Every apron tile is backed by solid casing so no hatch floats.
            assert (a[z-1][a[z]==b'Q']!=b' ').all(),(name,'unsupported hatch face')
            # The apron is symmetric about the controller column.
            assert np.array_equal(a[z,y-2:y+3,x-3:x+4],a[z,y-2:y+3,x-3:x+4][:,::-1]),\
                (name,'hatch apron asymmetric')
        elif name in OLD:
            old=read(HERE/'originals'/(name+'.pattern.gz'))
            crop=a[:old.shape[0],:old.shape[1],:old.shape[2]]
            markers=[ctrl]
            if name=='steam_platform': markers += [b'H',b'X']
            if name=='ore_plant': markers += [b'X',b'E']
            if name=='large_furnace': markers += [b'H',b'I']
            if name=='zzkzgc': markers += [b'A',b'D']
            if name=='qdys': markers += [b'X',b'N']
            for c in markers:
                assert np.array_equal(old==c,crop==c),(name,'moved functional marker/fluid',c)
            allowed=set(np.unique(old)) | ({b'P'} if name=='ore_plant' else set())
            assert set(np.unique(a))<=allowed,(name,'new material')
            same=normalized(crop,name)==normalized(old,name)
            retention=float((same&(old!=b' ')).sum()/(old!=b' ').sum())
            assert retention>.65,(name,'original not retained',retention)
            report[name]={'original_blocks_retained':round(retention,4)}
            if name in ['large_furnace','steam_platform','ore_plant','zzkzgc']:
                b=normalized(a,name)
                assert np.array_equal(b,b[:,:,::-1]),(name,'left/right detail mismatch')
        elif name=='causality_terminal':
            assert a.shape==(191,185,209) and (x,y,z)==(104,5,190)
            assert int(occupied.sum())==188607
            ports={(190,py,px) for py in (4,6) for px in (93,96,99,109,112,115)}
            assert {tuple(p) for p in np.argwhere(a==b'X')}==ports
            assert all(a[pz-1,py,px]==b'H' for pz,py,px in ports)
        elif name=='weather_anchor':
            assert a.shape==(23,29,23) and (x,y,z)==(11,2,22)
            assert {k.decode():int((a==k).sum()) for k in np.unique(a)}=={'.':14618,'C':1,'H':209,'R':510,'X':3}
            assert {tuple(p) for p in np.argwhere(a==b'X')}=={(22,2,8),(22,2,14),(0,2,11)}
            assert np.array_equal(a,read(RES/'hollow/weather_anchor.pattern.gz'))
        else:
            assert int((a[z,y-1:y+2,x-1:x+2]==b'X').sum())==8
            assert (a[z-1,y-1:y+2,x-1:x+2]!=b' ').all()
        report.setdefault(name,{}).update(dimensions=list(reversed(a.shape)),blocks=int(occupied.sum()),
                                          connected_components=components,controller_xyz=[x,y,z])
    # Registration must actually select all four new resources, not the retired common pattern.
    registration=(JAVA/'common/registration/ProcessingMachineRegistration.java').read_text(encoding='utf-8')
    assert 'GTLStructures::ivSijiantao' not in registration
    assert registration.count('IVProcessingStructures::')==4
    special=(JAVA/'common/registration/SpecialMachineRegistration.java').read_text(encoding='utf-8')
    assert 'FieldMachineStructures::weather' in special and 'FieldMachineStructures::causality' in special
    pattern=(JAVA/'common/data/machines/multiblock/IVProcessingStructures.java').read_text(encoding='utf-8')
    mapped=set(re.findall(r"\.where\('(.)'",pattern))
    for name in IV:
        assert {c.decode() for c in np.unique(read(RES/(name+'.pattern.gz')))}<=mapped
    # The neutron-star preview and real-world anchors agree in the reference orientation.
    q=read(RES/'qdys.pattern.gz')
    anchors=np.argwhere(q==b'N').mean(0)
    controller=np.argwhere(q==b'~')[0]
    assert np.array_equal(anchors-controller,[-83,0,0])
    renderer=(JAVA/'client/renderer/machine/NeutronStarInfinityRenderer.java').read_text(encoding='utf-8')
    assert 'centerY / count - controllerPos.getY() + CENTER_Y' in renderer
    # Check every OBJ index and texture reference, plus authored icon bounds.
    objdir=ROOT/'src/main/resources/assets/gtl_enhancedcore/models/obj'
    for path in objdir.glob('*.obj'):
        vs=uvs=triangles=0
        for line in path.read_text().splitlines():
            if line.startswith('v '):
                assert all(np.isfinite(float(x)) for x in line.split()[1:]);vs+=1
            elif line.startswith('vt '): uvs+=1
            elif line.startswith('f '):
                triangles+=1
                for word in line.split()[1:]:
                    p,t=map(int,word.split('/'))
                    assert 1<=p<=vs and 1<=t<=uvs
        assert (triangles>100
                or (path.stem=='neutron_halo' and triangles==2)) and triangles<10000
        data=json.loads(path.with_suffix('.json').read_text())
        texture=data['textures']['texture0'].split(':')[1]+'.png'
        im=Image.open(ROOT/'src/main/resources/assets/gtl_enhancedcore/textures'/texture)
        assert im.mode=='RGBA' and im.getchannel('A').getextrema()[1]>0
    im=Image.open(ROOT/'src/main/resources/assets/gtl_enhancedcore/textures/item/pattern_generator.png')
    assert im.size==(32,32) and im.getbbox()==(3,2,30,30)
    print(json.dumps(report,indent=2))
    print('PASS: original snapshots, materials, symmetry, connectivity, ports, registrations, anchor and assets')

if __name__=='__main__': main()
