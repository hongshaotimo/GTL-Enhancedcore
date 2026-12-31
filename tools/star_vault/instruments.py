"""Small observatory instruments, flower sprays and pendant lights. No active renderers."""
import json
import sys
from pathlib import Path

from skyplan import FACES
sys.path.append(str(Path(__file__).resolve().parents[1] / 'tidal_harbor'))
from models import Model, ASSETS


def brass():
    return Model(gold='gold_block',bronze='yellow_terracotta',steel='dark_prismarine',foot='polished_blackstone',
                 opal='sea_lantern',glow='ochre_froglight_side',star='pearlescent_froglight_side',
                 white='quartz_block_side',blue='lapis_block',ice='diamond_block',glass='amethyst_block')


def armillary():
    m=brass()
    for k,w,y,Y in [('foot',7,0,1),('gold',6,1,1.8),('steel',5,1.8,3),('bronze',2.8,3,5),('gold',4,5,6)]:
        m.square(k,w,y,Y)
    m.square('opal',2,10.8,15)
    m.part('gold',7.6,5,7.6,8.4,21,8.4,('z',-22.5,[8,13,8]))
    # Octagonal meridian and equatorial bands with a small orbiting globe.
    for k,r,axis in [('gold',7,'z'),('bronze',8,'y'),('gold',5.6,'x')]:
        a=r*.416
        for deg in (0,45):
            rot=(axis,deg,[8,13,8]) if deg else None
            for d in [-r,r]:
                if axis=='z':
                    m.part(k,8+d-.48,13-a,7.5,8+d+.48,13+a,8.5,rot)
                    m.part(k,8-a,13+d-.48,7.5,8+a,13+d+.48,8.5,rot)
                elif axis=='y':
                    m.part(k,8+d-.5,12.45,8-a,8+d+.5,13.55,8+a,rot)
                    m.part(k,8-a,12.45,8+d-.5,8+a,13.55,8+d+.5,rot)
                else:
                    m.part(k,7.5,13+d-.4,8-a,8.5,13+d+.4,8+a,rot)
                    m.part(k,7.5,13-a,8+d-.4,8.5,13+a,8+d+.4,rot)
    m.part('ice',11.5,11.4,12.5,14.5,14.4,15.5)
    return m


def refractor():
    m=brass()
    m.square('gold',3.25,8,9)
    m.square('foot',2.45,9,12)
    for sign in (-1,1):
        m.part('bronze',7,-.5,7,9,8.7,9,('z',sign*45,[8,8.5,8]))
        m.part('bronze',7,-.45,7.1,9,8.7,8.9,('x',sign*45,[8,8.5,8]))
    m.square('foot',6.75,0,1.75)
    m.square('gold',6,1.75,2.25)
    for k,r,z,Z in [('opal',2,-4,-3),('gold',3.25,-3,0),('steel',2.9,0,6),
                    ('gold',3.1,5,6),('bronze',2.55,6,11),('gold',2.75,11,12),
                    ('steel',1.9,12,15),('gold',2,15,16),('foot',1.3,16,18),('ice',1,18,18.3)]:
        m.part(k,8-r,13-r,z,8+r,13+r,Z,('x',22.5,[8,13,8]))
    m.part('gold',4,10,7,12,13,9)
    return m


def lamp():
    m=brass()
    for k,w,y,Y in [('foot',7,0,1),('gold',6.6,1,1.65),('steel',5.7,1.65,2.5),
                    ('glow',4.8,2.5,11.5),('bronze',5.45,11.5,12.5),('gold',6.6,12.5,13.2),
                    ('foot',5,13.2,14),('gold',2,14,15),('opal',1,15,16)]:m.square(k,w,y,Y)
    for x in (2.7,12.3):
        for z in (2.7,12.3):m.part('bronze',x,2.5,z,x+1,11.5,z+1)
    for t in (-45,45):
        for z in (2.7,13.3):m.part('gold',7.5,3,z-.25,8.5,11,z+.25,('z',t,[8,7,z]))
        for x in (2.7,13.3):m.part('gold',x-.25,3,7.5,x+.25,11,8.5,('x',t,[x,7,8]))
    return m


def pendant():
    m=brass()
    for n in (0,1):
        for a in (-1,1):
            r=6
            rot=('z' if n==0 else 'x',45,[8,8,8])
            x=8+a*5
            if n==0:
                m.part('gold',x-.4,3,7.6,x+.4,13,8.4,rot)
                m.part('gold',3,x-.4,7.6,13,x+.4,8.4,rot)
            else:
                m.part('gold',7.6,x-.4,3,8.4,x+.4,13,rot)
                m.part('gold',7.6,3,x-.4,8.4,13,x+.4,rot)
    m.part('opal',7,0,7,9,16,9)
    m.part('glow',1,6.9,6.9,15,9.1,9.1)
    m.part('glow',6.9,6.9,1,9.1,9.1,15)
    m.part('star',5.5,5.5,5.5,10.5,10.5,10.5,('y',45,[8,8,8]))
    return m


def petals(tall,shade):
    m=Model(stem='green_terracotta',leaf='moss_block',pale='lime_terracotta',
            blue=shade,tip='white_wool',heart='ochre_froglight_side')
    if tall:
        for x,z,h in [(4,6,10),(9,10,13),(13,5,8)]:
            m.part('stem',x-.5,0,z-.5,x+.5,h,z+.5)
            for sign in (-1,1):
                for a in ('x','z'):
                    pivot=[x,h,z]
                    m.part('blue',x-1.4,h-1,z-1.35,x+1.4,h+3,z+1.35,(a,sign*45,pivot))
                m.part('tip',x-1,h+1,z-.65,x+1,h+4.5,z+.65,('x',sign*22.5,[x,h+1,z]))
            m.part('heart',x-.55,h+.5,z-.55,x+.55,h+2,z+.55)
    else:
        for x,z,h in [(4,5,7),(8,12,5),(13,6,9)]:
            m.part('stem',x-.55,0,z-.55,x+.55,h,z+.55)
            for k,turn in [('blue',None),('tip',('y',45,[x,h,z]))]:
                y=h-(.5 if turn else 0)
                m.part(k,x-1,y,z-3,x+1,y+1,z+3,turn)
                m.part(k,x-3,y-.05,z-1,x+3,y+.95,z+1,turn)
            m.part('heart',x-1,h+1,z-1,x+1,h+2,z+1)
    for x,z in [(4,4),(10,9),(11,5)]:
        for sign in (-1,1):
            m.part('leaf',x-1.5,0,z-.65,x+1.5,8 if tall else 5,z+.65,('x',sign*45,[x,0,z]))
            m.part('pale',x-.6,0,z-1.5,x+.6,7 if tall else 4,z+1.5,('z',sign*45,[x,0,z]))
    return m


def wisteria():
    m=Model(vine='green_terracotta',bud='magenta_terracotta',plum='purple_wool',
            violet='amethyst_block',light='pink_wool',leaf='moss_block')
    for x,z,y in [(3,4,4),(3,12,1),(8,7,-5),(13,4,7),(12,12,-1)]:
        m.part('vine',x-.45,y,z-.45,x+.45,16,z+.45)
        m.part('leaf',x-2,14,z-1.2,x+2,16,z+1.2,('z',22.5,[x,15,z]))
        for i,k in enumerate(('light','violet','plum','bud')):
            r=1+i*.42
            m.part(k,x-r,y+i*2.1,z-r,x+r,y+i*2.1+2.1,z+r,('y',45,[x,0,z]) if i%2 else None)
    return m


def geode():
    m=brass()
    for x,z,angle,h,k in [(4,4,22.5,9,'glass'),(12,7,-22.5,11,'ice'),(7,10,0,14,'glass'),(10,14,-45,6,'blue')]:
        turn=('z',angle,[x,0,z]) if angle else None
        m.part(k,x-2,0,z-2,x+2,h-3,z+2,turn)
        m.part('opal',x-1.4,h-3,z-1.4,x+1.4,h-1,z+1.4,turn)
        m.part('star',x-.8,h-1,z-.8,x+.8,h,z+.8,turn)
    return m


def models():
    groups={'armillary':[armillary()], 'refractor':[refractor()], 'pendant':[pendant()], 'lamp':[lamp()],
            'starlily':[petals(False,c) for c in ('light_blue_wool','pink_wool','white_wool')],
            'iris':[petals(True,c) for c in ('amethyst_block','blue_wool','magenta_wool')],
            'wisteria':[wisteria()], 'geode':[geode()]}
    def encoded(obj):
        return (json.dumps(obj,separators=(',',':'))+'\n').encode()
    for key,group in groups.items():
        name='vault_'+key
        refs=[]
        for j,m in enumerate(group):
            path=name+('_'+str(j) if len(group)>1 else '')
            refs.append('gtl_enhancedcore:block/'+path)
            yield ASSETS/'models/block'/(path+'.json'),encoded(m.render())
        variants={'facing='+d:[dict(model=ref,y=90*i) for ref in refs] for i,d in enumerate(FACES)}
        yield ASSETS/'blockstates'/(name+'.json'),encoded(dict(variants=variants))
