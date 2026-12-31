"""Original block models. A palm uses long split blades, four lower fans and dipped tips."""
import json
from berths import DATA, FACES

ASSETS = DATA.parents[2] / 'assets/gtl_enhancedcore'

class Model:
    def __init__(self, **textures):
        self.elements=[]
        self.textures=textures
        self.textures['particle']=next(iter(textures.values()))

    def part(self,key,x,y,z,X,Y,Z,rot=None):
        assert -16<=x<X<=32 and -16<=y<Y<=32 and -16<=z<Z<=32
        e=dict(zip(('from','to'),([x,y,z],[X,Y,Z])))
        if rot:
            axis,angle,origin=rot
            e['rotation']=dict(axis=axis,angle=angle,origin=origin)
        e['faces']={side:dict(texture='#'+key,uv=[0,0,min(a,16),min(b,16)])
                    for side,(a,b) in zip(('north','south','west','east','up','down'),
                                         [(X-x,Y-y)]*2+[(Z-z,Y-y)]*2+[(X-x,Z-z)]*2)}
        self.elements.append(e)

    def square(self,key,width,y,Y):
        self.part(key,8-width,y,8-width,8+width,Y,8+width)

    def render(self):
        return dict(ambientocclusion=False,render_type='minecraft:cutout_mipped',
                    textures={key:'minecraft:block/'+val for key,val in self.textures.items()},elements=self.elements)

def lantern():
    m=Model(brass='gold_block',shade='yellow_terracotta',patina='dark_prismarine',
            shell='quartz_block_side',lens='ochre_froglight_side',sun='shroomlight')
    for k,w,y,Y in [('patina',7,0,1.25),('brass',6,1.25,2),('shade',5.3,2,3),('lens',4.4,3,11.5),
                    ('shade',5.6,11.5,12.3),('brass',6.6,12.3,13),('patina',5,13,14.25),
                    ('brass',3,14.25,15.2),('sun',1.25,15.2,16.5)]:m.square(k,w,y,Y)
    for x in (3,12):
        for z in (3,12):m.part('brass',x,3,z,x+1,11.5,z+1)
    m.square('shade',4.7,5,5.5)
    m.square('brass',4.7,10,10.6)
    return m

def frond(tip=False,fan=False):
    m=Model(dark='green_wool',stem='lime_terracotta',leaf='moss_block',light='lime_wool')
    # Local north is the direction from the crown to the blade tip. The corners
    # of neighbouring blocks meet along the central vein of a diagonal frond.
    turn=('y',45,[8,8,8]) if fan else ('x',-45,[8,9,16]) if tip else None
    lo,hi=(-3.6,19.6) if fan else (-16,16)
    m.part('stem',6,6.8,lo,10,11,hi,turn)
    for j in range(6):
        z=lo+j*(hi-lo)/6
        reach=(4,6,8,11,13,16)[j] if tip else (14,16,15,18,15,17)[j]
        if fan:reach*=.86
        length=(hi-lo)/6-.38
        for sign in (-1,1):
            x,X=sorted((8+sign*.8,8+sign*(1+reach)))
            y=(7.1 if sign==-1 else 7.3) + (j%2)*.6
            mat=('leaf','dark','leaf','stem','leaf','dark')[j]
            rot=turn or ('z',-22.5*sign,[8,9,8])
            m.part(mat,x,y,z,X,y+2.6,z+length,rot)
            if not tip and not fan:
                x,X=sorted((8+sign*(reach-1),8+sign*(reach+4)))
                m.part('dark',x,y-2.6,z,X,y+.4,z+length-1.2,rot)
    return m


def shoots():
    m=Model(dark='green_wool',stem='lime_terracotta',leaf='moss_block')
    m.part('dark',4,0,4,12,10,12)
    for sign in (-1,1):
        for i in range(4):
            l,r=sorted([8+sign*i*5,8+sign*(i+1)*5])
            w=6-i
            m.part('leaf' if i%2 else 'stem',l,5,8-w,r,8,8+w,('z',sign*45,[8,5,8]))
            m.part('stem' if i%2 else 'leaf',8-w,6,l,8+w,9,r,('x',-sign*45,[8,6,8]))
    return m


def bend():
    # A two-block elbow. The top meets the base of the next log one metre north.
    m=Model(bark='stripped_jungle_log',band='spruce_planks',wood='jungle_log')
    m.part('wood',.5,0,.5,15.5,4,15.5)
    m.part('bark',1,1,0,15,31,14,('x',-22.5,[8,1,8]))
    for h in (5,13,21,29):
        m.part('band',.65,h,-.45,15.35,h+1.5,14.45,('x',-22.5,[8,1,8]))
    m.part('wood',.5,27,-15.5,15.5,32,-.5)
    return m

def flowers(color,accent):
    m=Model(bush='moss_block',leaves='green_wool',petal=color,lip=accent,gold='yellow_wool')
    m.part('leaves',1,0,2,15,7,14)
    m.part('bush',3,2,0,13,8,16)
    m.part('bush',0,1,4,16,8,12)
    for x,y,z in [(4,8,4),(11,10,8),(5,8.5,12)]:
        rot=('y',22.5,[x,y,z])
        m.part('bush',x-1,4,z-1,x+1,y,z+1)
        m.part('petal',x-3,y-.4,z-1.4,x+3,y+1.3,z+1.4,rot)
        m.part('lip',x-1.4,y-.3,z-3,x+1.4,y+1.4,z+3,rot)
        m.part('gold',x-.7,y+1.4,z-.7,x+.7,y+2.9,z+.7)
    return m

def coral(color,tint):
    m=Model(coral=color,tip=tint,stone='sandstone_top')
    m.part('stone',2,0,2,14,2,14)
    m.part('coral',6,1,6,10,10,10)
    for x,z,h in [(2,7,11),(12,7,9),(7,2,8),(7,12,6)]:
        m.part('coral',min(x,7),3,min(z,7),max(x+2,9),5,max(z+2,9))
        m.part('coral',x,4,z,x+2,h,z+2)
        m.part('tip',x-.25,h,z-.25,x+2.25,h+1.5,z+2.25)
    m.part('tip',7,10,7,9,14,9)
    return m

def models():
    groups={'palm_shoots':[shoots()],'palm_bend':[bend()],'quay_lantern':[lantern()],'palm_frond':[frond()],'palm_tip':[frond(tip=True)],'palm_fan':[frond(fan=True)],
            'hibiscus':[flowers('pink_wool','magenta_wool'),flowers('white_wool','pink_wool'),flowers('red_wool','pink_wool')],
            'coral_spray':[coral('brain_coral_block','pink_wool'),coral('fire_coral_block','orange_wool'),
                           coral('bubble_coral_block','magenta_wool'),coral('horn_coral_block','yellow_wool')]}
    def encoded(obj):
        return (json.dumps(obj,separators=(',',':'))+'\n').encode()
    for name,group in groups.items():
        variants={}
        refs=[]
        for j,m in enumerate(group):
            path=name+('_'+str(j) if len(group)>1 else '')
            refs.append('gtl_enhancedcore:block/'+path)
            yield ASSETS/'models/block'/(path+'.json'),encoded(m.render())
        for i,d in enumerate(FACES):
            variants['facing='+d]=[dict(model=ref,y=90*i) for ref in refs]
        yield ASSETS/'blockstates'/(name+'.json'),encoded(dict(variants=variants))
