"""Winter scenery, built out of opaque and cutout parts in 1/16 block units."""
import json
from plan import DATA, FACES

ASSETS = DATA.parents[2] / 'assets/gtl_enhancedcore'


class Carving:
    def __init__(self, **textures):
        self.tex = textures
        self.parts = []

    def box(self, key, x, y, z, X, Y, Z, rotation=None):
        assert -16 <= x < X <= 32 and -16 <= z < Z <= 32 and -16 <= y < Y <= 32
        part = {'from': [x,y,z], 'to': [X,Y,Z]}
        if rotation:
            axis, angle, origin = rotation
            part['rotation'] = dict(origin=origin, axis=axis, angle=angle)
        faces = {}
        for side, (a,b) in zip(('north','south','east','west','up','down'),
                                [(X-x,Y-y)]*2+[(Z-z,Y-y)]*2+[(X-x,Z-z)]*2):
            face = dict(texture='#'+key,uv=[0,0,min(16,a),min(16,b)])
            if key == 'needles': face['tintindex'] = 0
            faces[side] = face
        part['faces'] = faces
        self.parts.append(part)

    def rim(self, key, radius, y, Y):
        self.box(key,8-radius,y,8-radius,8+radius,Y,8+radius)

    def model(self):
        textures={k:'minecraft:block/'+v for k,v in self.tex.items()}
        textures['particle']=next(iter(textures.values()))
        return dict(textures=textures, ambientocclusion=False, render_type='minecraft:cutout_mipped',
                    elements=self.parts)


def pine():
    # One cube per canopy voxel. The snow rim is
    # painted on the upper part so there is no extra layer above the tree.
    m=Carving(needles='spruce_leaves', snow='snow')
    m.box('needles',0,0,0,16,14,16)
    m.box('snow',0,14,0,16,16,16)
    for p in m.parts:
        for side,face in p['faces'].items():
            if side not in ('up','down'): face['cullface']=side
    return m


def drift(seed):
    m=Carving(s='snow')
    m.box('s',0,0,0,16,1.5,16)
    m.box('s',1,1.5,0,16,2.5+seed,11+seed*2)
    m.box('s',4,2.5+seed,1,14,3.5+seed,7)
    return m


def berry(seed):
    m=Carving(leaf='moss_block', dark='green_wool', fruit='red_concrete', bud='orange_terracotta', snow='snow')
    m.box('dark',0,0,2,16,7,14)
    for i,(x,z) in enumerate(((3,5),(8,4),(13,6),(5,11),(11,12))):
        h=8+(i*3+seed)%5
        m.box('leaf',x-3,3,z-3,x+3,h,z+3)
        if i!=seed: m.box('snow',x-3,h,z-3,x+3,h+1.4,z+3)
        m.box('fruit',x-1,h-2,z-3.9,x+1,h,z-2.9)
        m.box('fruit',x+1,h-3,z-3.5,x+2.4,h-1.4,z-2.5)
        m.box('bud',x-1,h-1,z+2.75,x+.4,h+.4,z+3.7)
    return m


def lantern():
    m=Carving(iron='deepslate_tiles', frame='stripped_dark_oak_log', glass='ochre_froglight_side',
              wick='shroomlight', copper='copper_block', snow='snow', gold='gold_block')
    for key,r,y,Y in [('iron',6,0,1),('copper',5.4,1,2),('frame',4.7,2,2.5),
                      ('glass',3.75,2.5,10),('gold',4.6,9.8,10.6),('iron',6.5,10.6,11.35),
                      ('copper',5.75,11.35,12.15),('snow',4.8,12.15,13),('iron',3.25,13,14),('gold',1,14,16)]:
        m.rim(key,r,y,Y)
    for x in (3.4,11.45):
        for z in (3.4,11.45): m.box('frame',x,2,z,x+1.15,10,z+1.15)
    for z in (4,11.7):
        m.box('wick',7,4,z,9,8,z+.5,('z',45,[8,6,z]))
    return m


def chime():
    m=Carving(rim='gold_block',metal='raw_gold_block',clapper='ochre_froglight_side',
              cord='dark_oak_planks',bow='red_wool')
    for k,r,y,Y in [('cord',.75,13,16),('rim',1.6,12,13),('metal',3.4,7,12),('metal',4.3,5,7),
                    ('rim',5,4,5),('clapper',1.4,1.25,4)]:
        m.rim(k,r,y,Y)
    for x in (3,9):m.box('bow',x,11,5,x+4,14,8)
    return m


def wreath():
    m=Carving(pine='green_wool', fir='moss_block', bow='red_wool', seed='red_concrete', bead='gold_block')
    for i,(x,y) in enumerate(((5,14),(9,14),(12,12),(14,9),(14,6),(12,3),(9,2),(6,2),(3,4),(2,7),(2,10),(4,12))):
        m.box('pine' if i%2 else 'fir',x-2,y-2,12,x+2,y+2,16)
        m.box('bead' if i%3 else 'seed',x-1,y-1,11,x+1,y+1,12)
    for x,a in ((2,22.5),(8,-22.5)):m.box('bow',x,1,9,x+6,5,11,('z',a,[8,3,10]))
    m.box('bead',6.5,2,8,9.5,5,11)
    return m


def star():
    m=Carving(brass='gold_block',light='ochre_froglight_top', amber='shroomlight')
    for a in (None,('z',45,[8,8,8])):
        m.box('brass',6,0,7,10,16,9,a)
        m.box('brass',0,6,7.25,16,10,8.75,a)
    m.box('light',4,4,6,12,12,10,('z',45,[8,8,8]))
    m.box('amber',6,6,5,10,10,11)
    # A second set of rays lets the star read from both axes of the street.
    for a in (None,('x',45,[8,8,8])):
        m.box('brass',7,0,6,9,16,10,a)
        m.box('brass',7.25,6,0,8.75,10,16,a)
    m.box('light',6,4,4,10,12,12,('x',45,[8,8,8]))
    m.box('amber',5,6,6,11,10,10)
    return m


def festoon(rising):
    """A snowy rope spans face centre to face centre, including the 1:1 rise."""
    m=Carving(pine='green_wool',fir='moss_block',gold='gold_block',berry='red_concrete',
              snow='snow',ribbon='red_wool',sap='spruce_leaves')
    length=16*(2**.5 if rising else 1)
    def part(k,x,y,z,X,Y,Z):
        m.box(k,x,y,z,X,Y,Z,('z',45,[0,8,8]) if rising else None)
    part('gold',-.6,7,6.5,length+.6,9,9.5)
    part('pine',-.35,5,5,length+.35,10,11)
    for j in range(4 if rising else 3):
        a=(j+.5)*length/(4 if rising else 3)
        low=4-j%2
        part('fir' if j%2 else 'pine',a-3,low,4-j%2,a+3,10+j%2,12+j%2)
        part('snow',a-2.7,10+j%2,4.4,a+2.7,11.5+j%2,11.6)
        for z in (3-j%2,11.5+j%2):
            part('berry',a-1.8,low+1,z,a,low+3,z+1.5)
            part('gold',a+.3,7,z+.1,a+1.5,8.1,z+1.4)
    x=length/2
    part('ribbon',x-1,3.4,3,x+1,11.4,13)
    # Pendant hook is plumb even on sloping sections.
    m.box('gold',7.25,0,7.25,8.75,16 if rising else 6,8.75)
    return m


def logs():
    m=Carving(bark='spruce_log', end='stripped_spruce_log_top', strap='gray_terracotta',snow='snow')
    for h in range(3):
        for j in range(4-h):
            x,y=2*h+4*j,4*h
            m.box('bark',x,y,1,x+4,y+4,15)
            for z in (.85,15):m.box('end',x+.5,y+.5,z,x+3.5,y+3.5,z+.15)
    m.box('snow',3,12,3,13,13.5,14)
    return m


def icicles():
    m=Carving(ice='packed_ice', frost='blue_ice')
    for x,l in ((1,6),(5,12),(9,4),(13,9)):
        m.box('ice',x,18-l,7,x+2.5,16,9.5)
        m.box('frost',x+.65,14-l,7.65,x+1.9,18-l,8.9)
    return m


def models():
    groups = {'bough':[pine()], 'drift':[drift(i) for i in range(2)],
              'berries':[berry(i) for i in range(3)], 'lantern':[lantern()], 'chime':[chime()],
              'wreath':[wreath()], 'star':[star()], 'log_pile':[logs()], 'icicles':[icicles()],
              'garland':[festoon(False)], 'garland_rise':[festoon(True)]}
    encode=lambda ob:(json.dumps(ob,separators=(',',':'))+'\n').encode()
    for stem,items in groups.items():
        key='cedar_'+stem
        refs=[]
        for j,m in enumerate(items):
            name=key if len(items)==1 else key+'_'+str(j+1)
            yield ASSETS/'models/block'/(name+'.json'),encode(m.model())
            refs.append('gtl_enhancedcore:block/'+name)
        variants={'facing='+f:[dict(model=ref,y=90*i) for ref in refs] for i,f in enumerate(FACES)}
        yield ASSETS/'blockstates'/(key+'.json'),encode(dict(variants=variants))
