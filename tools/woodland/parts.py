"""Small timber buildings, garden furniture, specimen trees and pier lights for the woodland scene."""
from math import cos, sin, pi
from plan import FACES, PRESET
from terrain import state, SEED

GLOW = 'lantern[hanging=true]'
IRON = 'polished_blackstone_brick_wall[up=true]'
CHAIN = 'chain[axis=y]'
TOP = 'spruce_slab[type=top]'
SLAB = 'spruce_slab[type=bottom]'
TILE = 'deepslate_tile_slab[type=bottom]'
TEAL = 'waxed_oxidized_cut_copper_slab[type=bottom]'
SILL = 'smooth_quartz_slab[type=bottom]'
BARK = 'dark_oak_wood'
PETALS = 'cherry_leaves[persistent=true]'


class Part:
    def __init__(self):
        self.shapes = []

    def b(self, material,x,y,z,xx=None,yy=None,zz=None,shape='box',**extras):
        xx = x if xx is None else xx
        yy = y if yy is None else yy
        zz = z if zz is None else zz
        bounds = [min(a,b) for a,b in ((x,xx),(y,yy),(z,zz))]+[max(a,b) for a,b in ((x,xx),(y,yy),(z,zz))]
        self.shapes.append(dict(type=shape, material=material,bounds=bounds,**extras))

    def crown(self, m, x,y,z, a,h,b):
        self.b(m, x-a,y-h,z-b,x+a,y+h,z+b,'ellipsoid')

    def branch(self, m, a, b):
        lo = [min(a[i]-a[3], b[i]-b[3]) for i in range(3)]
        lo[1]=max(1,lo[1])
        hi = [max(a[i]+a[3], b[i]+b[3]) for i in range(3)]
        self.b(m,*lo,*hi,'taper',endpoints=[a,b])


def furniture():
    parts={}
    def part(name):
        k=parts[name]=Part()
        return k
    for color in ('jade','copper','patina','gold'):
        # Five-block pier light. A glowing block is sheltered between two eaves.
        b=part('pier_'+color).b
        b('stone',0,1,0)
        b('log',0,2,0)
        b(color,0,3,0)
        b('warm',0,4,0)
        b(TILE,0,5,0)
        b=part('lantern_'+color).b
        b('stone',0,1,0)
        b('white',0,2,0)
        b('log',0,3,0,0,6,0)
        b(color,0,6,0)
        b('log',0,7,-3,0,7,1)
        b(TOP,0,6,-1)
        b(SLAB,0,8,-2,0,8,1)
        b(CHAIN,0,6,-3)
        b(GLOW,0,5,-3)
        b(GLOW,0,6,1)
        b=part('marker_'+color).b
        b('slate',0,1,0)
        b(color,0,2,0)
        b('warm',0,3,0)
        b(TILE,0,4,0)
        b=part('trellis_'+color).b
        for x in (-4,4):
            b('stone',x,1,0)
            b('log',x,2,0,x,5,0)
            b(color,x,5,0)
            b(TOP,x,5,-1,x,5,1)
            b('log',x,4,0)
            b('log',x,5,0)
            b(color,x,3,0)
        b('log',-5,6,0,5,6,0)
        b('teak',-5,6,1,5,6,1)
        for x in range(-5,6,2):
            b(TOP,x,6,-2,x,6,2)
            b('hedge' if x%3 else 'bloom',x,7,-1,x,7,1)
        for x in (-3,3):
            b('teak',x,6,-1)
            b(GLOW,x,5,-1)
        b('bloom',-5,5,-1,-5,6,-1)
        b('hedge',4,7,0,5,7,1)
    for direction in FACES:
        b=part('bench_'+direction).b
        # State properties are world directions. Instances only rotate the actual geometry.
        b(f'spruce_stairs[facing={direction}]',-1,1,0,1,1,0)
        for x in (-2,2): b('smooth_sandstone_slab',x,1,0)
    b=part('bank').b
    b('shore',-2,1,0,2,1,0)
    b('moss',-1,2,0,1,2,0)
    b('hedge',-2,2,0,-1,2,0)
    b('bloom',0,2,0)
    b('hedge',1,2,0,2,2,0)
    b('bloom',1,3,0)
    b=part('bollard').b
    b('slate',0,1,0)
    b('warm',0,2,0)
    b(TILE,0,3,0)
    b=part('rail').b
    b('log',-3,1,0)
    b('log',3,1,0)
    b(TOP,-2,1,0,2,1,0)
    for x in (-3,3): b('lantern',x,2,0)
    # Low broken balustrades leave both the horizon and side landings open.
    for name in ('walk','flowers'):
        b=part('rail_'+name).b
        b('log',-4,1,0)
        b('log',4,1,0)
        b(TOP,-3,1,0,3,1,0)
        b('lantern',-4,2,0)
        b(SLAB,4,2,0)
        if name=='flowers':
            b('log',-1,1,0,1,1,0)
            b('bloom',-1,2,0,1,2,0)
    b=part('snow_lamp').b
    b('stone',0,1,0)
    b('andesite_wall[up=true]',0,2,0)
    b('warm',0,3,0)
    b(TILE,-1,4,0,1,4,0)
    b(TILE,0,4,-1,0,4,1)
    b('slate',0,4,0)
    b(TILE,0,5,0)
    b=part('littoral').b
    b('rock',-2,1,-1,0,1,1)
    b('shore',-1,1,0,1,2,1)
    b('pebble',0,3,1)
    b('moss',-1,2,0)
    b('flower',-1,3,0)
    b('hedge',-3,1,0,-2,2,0)
    b('bloom',-3,1,1,-2,1,2)
    b('hedge',1,1,-1,3,1,0)
    b('bloom',2,2,-1)
    b('andesite_slab',1,1,2)
    b('andesite_slab',-1,1,-2)
    b('flower',3,1,1)
    return parts


def roof(p, y, rx, rz, color='jade'):
    """Stacked hip roof with a dark shadow line, green patina, copper ridge and turned-up corners."""
    b=p.b
    edge = TEAL if color=='jade' else 'waxed_weathered_cut_copper_slab'
    b(TILE,-rx,y,-rz,rx,y,rz)
    b('dark',-rx+1,y,-rz+1,rx-1,y,rz-1)
    for k in range(rz):
        x,z = rx-k,rz-k
        level = y+1+(k//2)
        if k%2==0 and k:
            b('dark',-x,level-1,-z,x,level-1,z)
        for sign in (-1,1):
            b(edge if k%2==0 else color,-x,level,sign*z,x,level,sign*z)
            b(edge if k%2==0 else color,sign*x,level,-z,sign*x,level,z)
            if k==0:
                for end in (-1,1):
                    b(color,sign*x,level,end*z)
                    b('deepslate_tile_slab[type=top]',sign*(x+1),level,end*z)
                    b(edge,sign*(x+1),level+1,end*z)
                    b('copper',sign*(x-1),level,end*z)
            if k==1:
                for end in (-1,1): b(GLOW,sign*(x-1),y-1,end*(z-1))
    top=y+1+rz//2
    b('log',-(rx-rz+1),top-1,0,rx-rz+1,top,0)
    b(TILE,-(rx-rz+2),top+1,0,rx-rz+2,top+1,0)
    for sign in (-1,1):
        b('gold',sign*(rx-rz+2),top,0)
        b('slate',sign*(rx-rz+2),top+1,0)
        b(edge,sign*(rx-rz+2),top+2,0)
        b('deepslate_tile_slab[type=top]',sign*(rx-rz+3),top+1,0)
        b('gold',sign*rx,y,0)


def pavilion(p, long=False, color='jade'):
    b=p.b
    length = 8 if long else 4
    for x in range(-length,length+1,4):
        for z in (-3,3):
            b('stone',x,1,z)
            b('white',x,2,z)
            b('log',x,3,z,x,6,z)
            b('copper',x,6,z)
            b('teak',x,7,-4,x,7,4)
            for dx in (-1,1): b(TOP,x+dx,6,z)
            b(TOP,x,6,z+(-1 if z<0 else 1))
    for z in (-3,3):
        b('log',-length-1,7,z,length+1,7,z)
        b(TOP,-length,8,z,length,8,z)
    for x in (-length,length):
        b('teak',x,2,-2,x,2,2)
        b('dark',x,1,-2,x,1,2)
        b(SLAB,x-(1 if x>0 else -1),1,-2,x-(1 if x>0 else -1),1,2)
    for x in range(2-length,length,4):
        b('teak',x,8,-3,x,8,3)
        b('log',x,7,0)
        b(CHAIN,x,6,0)
        b('warm',x,5,0)
        b(TOP,x,4,0)
    roof(p,9,length+2,5,color)


def gateway(p, color):
    b=p.b
    for s in (-1,1):
        x=s*9
        # Paired columns stand clear of the whole axial walk.
        for z in (-2,2):
            b('stone',x-1,1,z-1,x+1,1,z+1)
            b('white',x,2,z,x,3,z)
            b('log',x,4,z,x,11,z)
            b('copper',x,4,z)
            b('gold',x,10,z)
            for k in (1,2,3):
                b('teak',x-s*k,8+k,z,x,8+k,z)
            b('log',x-2,11,z,x+2,11,z)
            b('dark',x,8,z,x+2*s,8,z)
            b(TILE,x+s*2,9,z)
            b(CHAIN,x+2*s,7,z)
            b(GLOW,x+s*2,6,z)
        b('log',x,10,-3,x,10,3)
        b('teak',x,9,-2,x,9,2)
        b(color,x,8,-2,x,8,2)
        b('log',x,11,-4,x,11,4)
        b('warm',x,7,0)
        b('copper',x,6,0)
        for z in (-2,2):
            b(CHAIN,s*5,10,z,s*5,9,z)
            b('warm',s*5,8,z)
            b(TOP,s*5,7,z)
    for z in (-2,2):
        b('log',-12,12,z,12,12,z)
        b(color,-8,11,z,8,11,z)
        for x in range(-6,7,3): b('gold',x,11,z)
        b('log',-2,10,z,2,10,z)
        b('warm',0,10,z)
        b(TOP,-1,9,z,1,9,z)
    b('log',-11,12,0,11,12,0)
    for x in range(-10,11,2): b('teak',x,13,-3,x,13,3)
    roof(p,14,13,4,color)


def specimen(p, kind):
    if kind == 3:
        willow(p)
        return
    leaf,wood = ((PETALS,'cherry_wood'),('bloom',BARK),('birch_leaves[persistent=true]','birch_wood'))[kind]
    # Branches reach individual, offset clumps instead of supporting a single solid umbrella.
    clusters = [(-6,10,1,4,2,4),(5,12,3,4,3,4),(3,13,-4,4,2,4),(-3,14,-4,5,3,4),
                (-2,15,3,5,3,4),(1,18,0,5,3,5),(-7,9,-2,3,2,2),(7,11,-1,3,2,3)]
    for i,(x,y,z,a,h,d) in enumerate(clusters):
        m = 'hedge' if kind==1 and i%2 else leaf
        p.crown(m,x,y,z,a,h,d)
        p.crown(m,x+1,y-1,z-2,a-1,h-1,d-1)
        for j in range(i%4+1):
            xx=x+(j*3+i)%5-2
            zz=z-2+(i+j)%3
            p.b(m,xx,y-h-1-(i+j)%2,zz,xx,y,zz)
    p.branch(wood,(0,1,0,2),(-1,7,0,1))
    p.branch(wood,(-1,6,0,1),(1,17,0,1))
    for i,(x,y,z,*_) in enumerate(clusters):
        p.branch(wood,(0,y-5,0,1),(x,y-1,z,1))
    for j in range(5):
        x,z=round(cos(j*pi*.4)*3),round(sin(j*pi*.4)*3)
        p.branch(wood,(0,2,0,1),(x,1,z,1))
    for x,y,z in [(-5,8,1),(4,10,3),(3,11,-4),(-3,12,-4)]:
        p.b(CHAIN,x,y-2,z,x,y+1,z)
        p.b(GLOW,x,y-3,z)


def willow(p):
    """A low leaning willow. Broken curtains at the bank frame a view through the trunk."""
    p.branch(BARK, (0,1,0,2),(1,7,1,1))
    p.branch(BARK, (1,7,1,1),(3,13,1,1))
    for i in range(5):
        a=i*2*pi/5
        p.branch(BARK,(0,2,0,1),(round(3*cos(a)),1,round(3*sin(a)),1))
    for i in range(9):
        a=i*2*pi/9
        x=round(6*cos(a))+1
        z=round(6*sin(a))
        y=10+(i*5)%4
        p.crown('leaf' if i%3 else 'hedge',x,y,z,3,2,3)
        p.branch(BARK, (1,6+i%4,1,1),(x,y,z,1))
        for k in (-1,0,1):
            u=x+round(2*cos(a+k*.57))
            v=z+round(2*sin(a+k*.57))
            p.b('leaf' if k else 'hedge',u,y-(4+(i*7+k)%5),v,u,y,v)
    p.crown('hedge',2,14,0,5,2,5)
    p.crown('leaf',0,13,2,4,2,4)


class Scene:
    def __init__(self, land):
        self.land = land
        self.parts = furniture()
        for i in range(4):
            p = self.parts[f'tree{i}'] = Part()
            specimen(p,i)
        for color in ('jade','patina'):
            p=self.parts['gate_'+color]=Part()
            gateway(p,color)
            for name in ('pavilion','gallery'):
                p=self.parts[name+'_'+color]=Part()
                pavilion(p,name=='gallery',color)
        self.instances = []
        self.direct = Part()

    def place(self, name, x, z, n=0, height=0):
        self.instances.append(dict(template=name,x=int(x),y=int(height),z=int(z),rotation=90*(n%4)))

    def architecture(self):
        templates = {k:v.shapes for k,v in self.parts.items() if any(i['template']==k for i in self.instances)}
        keys = {s['material'] for part in [*templates.values(),self.direct.shapes] for s in part}
        scene = dict(palette={v:state(v) for v in sorted(keys)}, templates=templates,
                     instances=self.instances, shapes=self.direct.shapes)
        return dict(schemaVersion=1, physicalSigns=False, groundMap=dict(
            resource='/data/gtl_enhancedcore/worldgen/'+PRESET+'.ground.gz',
            seed=SEED, profiles=self.land.profiles), scene=scene)
