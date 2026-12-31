"""New baked landscape pieces. Rotations use vanilla element angles and block-state facings."""
import json
from wards import DATA, FACES
from models import Model

ASSETS=DATA.parents[2]/'assets/gtl_enhancedcore'


def agave(bud):
    m=Model(old='dark_prismarine',blue='oxidized_copper',mint='weathered_copper',
            bloom=bud,heart='yellow_wool')
    m.square('old',3,0,4)
    for d in (-1,1):
        for tilt,rise,depth,k in [(45,12,2.1,'blue'),(22.5,13,1.0,'mint')]:
            for j in range(3):
                w=2.1-j*.57
                a=8+depth*d
                low=.3+(rise-.3)/3*j
                high=.5+(rise-.3)/3*(j+1)
                m.part(k,a-.66,low,8-w,a+.66,high,8+w,('z',-d*tilt,[a,.3,8]))
                m.part(k,8-w,low,a-.66,8+w,high,a+.66,('x',d*tilt,[8,.3,a]))
    m.square('old',.75,2,13)
    m.square('bloom',1.8,12,15)
    m.square('heart',.95,15,16)
    return m


def pear(berry):
    m=Model(pad='moss_block',sprout='lime_terracotta',rib='green_concrete',
            flower=berry,pollen='yellow_wool')
    for x,y,z,a in [(8,0,8,0),(5.6,6,8.3,22.5),(10.3,4.4,7,-45),(7.4,10,7.5,-22.5)]:
        rot=('z',a,[x,y,z]) if a else None
        m.part('pad',x-2.1,y+.9,z-1.35,x+2.1,y+6,z+1.35,rot)
        m.part('sprout',x-1.32,y,z-1.49,x+1.32,y+7,z+1.49,rot)
        for i in (-1,1):
            m.part('rib',x-.25,y+.8,z+1.5*i-.25,x+.25,y+5.7,z+1.5*i+.25,rot)
        if a:
            m.part('flower',x-1.2,y+6.5,z-1.1,x+1.2,y+8.4,z+1.1,rot)
            m.part('pollen',x-.72,y+8.4,z-.57,x+.72,y+9.2,z+.57,rot)
    return m


def ocotillo():
    m=Model(stem='dark_oak_log',leaf='moss_block',flower='red_wool',orange='orange_wool')
    for x,z,h,axis,angle in [(8,8,18,'x',0),(6,8,13,'z',22.5),(8,6,15,'x',-22.5),
                               (10,8,15,'z',-22.5),(8,10,12,'x',22.5)]:
        rot=(axis,angle,[x,1,z]) if angle else None
        m.part('stem',x-.5,0,z-.55,x+.5,h,z+.55,rot)
        for i in range(2,h-2,3):
            a=x+i%2-1
            m.part('leaf',a-.5,i,z-.74,a+1.5,i+1.4,z+.74,rot)
        m.part('flower',x-1.2,h-1,z-1.2,x+1.2,h+2,z+1.2,rot)
        m.part('orange',x-.71,h+2,z-.71,x+.71,h+3.6,z+.71,rot)
    return m


def bronze():
    return Model(iron='polished_blackstone',copper='copper_block',rim='cut_copper',
                 face='ochre_froglight_side',jade='oxidized_copper',brass='gold_block',
                 ivory='sandstone_top',wick='shroomlight',ink='black_terracotta')


def torch():
    m=bronze()
    for k,w,a,b in [('iron',6.5,0,1.5),('rim',5.5,1.5,3),('brass',4.5,3,3.6),
                    ('face',3.6,3.6,11.5),('brass',4.6,11.5,12),('iron',6,12,12.8),
                    ('copper',5,12.8,13.6),('jade',3.8,13.6,14.5),('brass',1.6,14.5,16)]:
        m.square(k,w,a,b)
    for i in (-1,1):
        for j in (-1,1):
            u=8+i*4.2
            v=8+j*4.2
            m.part('iron',u-.59,2.5,v-.59,u+.59,12,v+.59)
        m.part('rim',3,7.3,7.65+4*i,13,8,8.35+4*i)
        m.part('rim',7.65+4*i,7.3,3,8.35+4*i,8,13)
    return m


def medallion(mode):
    m=bronze()
    # Paired oblique braces form a solid octagon. A star has a luminous centre,
    # a manometer has an ivory face, the flywheel has visible spokes and cutouts.
    dial=mode=='dial'
    star=mode=='sun'
    r=6 if dial else 7
    for i in (-1,1):
        for angle in (0,45):
            rot=('z',angle,[8,8,14]) if angle else None
            k='jade' if star else 'iron'
            for shift in range(2):
                d=i*(r-.5)
                a,b=(d,0) if shift==0 else (0,d)
                w,h=(.84,3.04) if shift==0 else (3.04,.84)
                m.part(k,8+a-w,8+b-h,12.2,8+a+w,8+b+h,16,rot)
                m.part('brass' if star else 'copper',8+a-.72*w,8+b-.72*h,11.8,8+a+.72*w,8+b+.72*h,12.3,rot)
    if dial:
        m.part('face',3.2,3.2,12.52,12.8,12.8,15.6)
        for a in (-45,-22.5,0,22.5,45):
            m.part('ink',7.65,11,11.65,8.35,12.7,12.56,('z',a,[8,8,12]))
        m.part('rim',7.48,6.7,10.4,8.4,12,11.7,('z',-22.5,[8,8,12]))
    else:
        for a in (-45,-22.5,0,22.5):
            rot=('z',a,[8,8,13]) if a else None
            if star or a in (0,-45):
                k='face' if star else 'rim'
                m.part(k,1,7.22,12.45,15,8.78,14,rot)
                m.part(k,7.22,1,12.45,8.78,15,14,rot)
            if not star:
                for sign in (-1,1):
                    m.part('copper',7+7.25*sign,7,12,9+7.25*sign,9,15.9,rot)
                    m.part('copper',7,7+7.25*sign,12,9,9+7.25*sign,15.9,rot)
    m.part('iron',6,6,10.2,10,10,15)
    m.part('brass',6.52,6.52,9.6,9.48,9.48,10.3)
    m.part('face' if star else 'jade',7,7,9,9,9,9.68)
    return m


def models():
    groups={'agave':[agave(k) for k in ('ochre_froglight_side','orange_wool')],
            'pear':[pear(k) for k in ('magenta_wool','red_wool')],
            'ocotillo':[ocotillo()],'lantern':[torch()],
            **{k:[medallion(k)] for k in ('gear','dial','sun')}}
    def json_bytes(item):
        return (json.dumps(item,separators=(',',':'))+'\n').encode()
    for key,shapes in groups.items():
        name='canyon_'+key
        links=[]
        for i,m in enumerate(shapes):
            file=name+('_'+str(i) if len(shapes)>1 else '')
            yield ASSETS/'models/block'/(file+'.json'),json_bytes(m.render())
            links.append('gtl_enhancedcore:block/'+file)
        variants={'facing='+f:[dict(model=link,y=90*n) for link in links] for n,f in enumerate(FACES)}
        yield ASSETS/'blockstates'/(name+'.json'),json_bytes(dict(variants=variants))
