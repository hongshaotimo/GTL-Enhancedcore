"""Stone-and-timber landscape for the rebuilt V2. The published V2 supplies the reservations only."""
from collections import defaultdict
import json
from math import cos, hypot, pi, sin
from random import Random

from generate_woodland_lakes_v2 import (
    HUB, ISLAND, WORLDGEN, Scene, centered, contains, encode, expanded, footprint, overlaps,
)

PRESET = 'woodland_lakes_v2_rebuilt'
ORIGINAL = 'woodland_lakes_v2'
PALETTE = {
    'grass': ('grass_block', 0x758747), 'moss': ('moss_block', 0x718646),
    'soil': ('podzol', 0x676144), 'earth': ('rooted_dirt', 0x867455),
    'gravel': ('mossy_cobblestone', 0x8c8b78), 'mud': ('packed_mud', 0xa38a6d),
    'tuff': ('tuff', 0x696b61),
    'rock': ('cobblestone', 0x77796b), 'mossy': ('mossy_stone_bricks', 0x797c68),
    'stone': ('stone_bricks', 0x92918a), 'block': ('polished_andesite', 0xa4a19a),
    'setts': ('andesite', 0x878984), 'curb': ('smooth_stone', 0xadaba1),
    'sandstone': ('smooth_sandstone', 0xcab786), 'carved': ('cut_sandstone', 0xbeab80),
    'cream': ('cut_sandstone_slab[type=bottom]', 0xcebc93), 'bronze': ('brown_terracotta', 0x8a694d),
    'road': ('gray_concrete', 0x484b4d), 'line': ('light_gray_concrete', 0xa7a49a),
    'dark': ('deepslate_bricks', 0x4f504f), 'roof': ('deepslate_tiles', 0x3d4241),
    'roof_edge': ('deepslate_tile_slab[type=bottom]', 0x45494a),
    'board': ('spruce_planks', 0x8c6e4a), 'beam': ('stripped_dark_oak_wood[axis=y]', 0x563d2a),
    'bench': ('spruce_slab[type=bottom]', 0x8c6d4c), 'rail': ('spruce_trapdoor[open=false,half=top]', 0x7b5b3d),
    'lamp': ('lantern[hanging=true]', 0xe2ac56), 'floor_light': ('ochre_froglight', 0xeac879),
    'water': ('water', 0x477985), 'bark': ('oak_wood[axis=y]', 0x665036),
    'spruce': ('spruce_wood[axis=y]', 0x573e29), 'birch': ('birch_wood[axis=y]', 0xc7c1ad),
    'blackwood': ('dark_oak_wood[axis=y]', 0x473421),
    'oak_leaf': ('oak_leaves[persistent=true]', 0x547344),
    'dark_leaf': ('dark_oak_leaves[persistent=true]', 0x405c37),
    'fir_leaf': ('spruce_leaves[persistent=true]', 0x3e5942),
    'birch_leaf': ('birch_leaves[persistent=true]', 0x678348),
    'azalea': ('azalea_leaves[persistent=true]', 0x688146),
    'bloom': ('flowering_azalea_leaves[persistent=true]', 0x827e54),
}


def stretch(a, b, extra=0):
    return min(a[0], b[0])-extra, min(a[1], b[1])-extra, max(a[0], b[0])+extra, max(a[1], b[1])+extra


def circle(x, z, rx, rz, count=32, phase=0, irregular=False):
    for step in range(count):
        angle = step * 2*pi / count + phase
        scale = 1 + .075*sin(3*angle+phase) + .052*sin(5*angle-phase) if irregular else 1
        yield x+round(rx*scale*cos(angle)), z+round(rz*scale*sin(angle))


class Exclusions:
    """Index the authored setbacks once, then query them while scattering vegetation."""
    def __init__(self):
        self.tiles = defaultdict(list)

    @staticmethod
    def keys(rect):
        x, z, u, v = rect
        return ((i,j) for i in range(x//64,u//64+1) for j in range(z//64,v//64+1))

    def add(self, rect):
        for key in self.keys(rect):
            self.tiles[key].append(rect)

    def hits(self, rect):
        return any(overlaps(rect, other) for key in self.keys(rect) for other in self.tiles.get(key, ()))


class Park(Scene):
    def __init__(self):
        super().__init__()
        self.rng = Random(885093)
        self.templates = {}
        self.extents = {}
        self.trees = defaultdict(list)
        self.setbacks = Exclusions()
        self.envelopes = Exclusions()
        self.arrivals = Exclusions()
        self.lanes = Exclusions()
        self.shore_links = Exclusions()

    def template(self, name, draw):
        local = Scene()
        draw(local)
        self.templates[name] = local.shapes
        self.extents[name] = max(abs(n) for s in local.shapes for i,n in enumerate(s['bounds']) if i%3 != 1)

    def instance(self, name, x, z, y=0, rotation=0):
        self.instances.append(dict(template=name,x=x,y=y,z=z,rotation=rotation))

    def free(self, x, z, radius):
        rect = centered(x,z,radius)
        return contains(ISLAND,rect) and not self.setbacks.hits(rect)

    def plant(self, x, z, kind, size='stand', y=0, placed=False):
        name = self.rng.choice(self.trees[kind,size])
        if placed or self.free(x,z,self.extents[name]):
            self.instance(name,x,z,y,90*self.rng.randrange(4))

    def prism(self, points, bottom, top, material):
        self.polygon([(int(x),int(z)) for x,z in points],bottom,top,material)

    def ribbon(self, points, width, bottom, top, material):
        for (x,z),(u,v) in zip(points,points[1:]):
            span = hypot(u-x,v-z)
            dx,dz = (z-v)*width/span, (u-x)*width/span
            self.polygon([(round(a+s*dx),round(b+s*dz)) for a,b,s in
                          ((x,z,-1),(u,v,-1),(u,v,1),(x,z,1))],bottom,top,material)
        for x,z in points:
            self.disk(x,z,width,bottom,top,material)

    def walk(self, points, width=3, center='mud', edge='setts', reserve=True):
        self.ribbon(points,width+1,0,0,edge)
        self.ribbon(points,width,0,0,center)
        if reserve:
            for a,b in zip(points,points[1:]):
                # Break diagonal corridors into short envelopes instead of clipping an entire hillside.
                count = max(1,int(hypot(b[0]-a[0],b[1]-a[1])/12))
                nodes = [(round(a[0]+(b[0]-a[0])*i/count),round(a[1]+(b[1]-a[1])*i/count)) for i in range(count+1)]
                for s,t in zip(nodes,nodes[1:]):
                    self.setbacks.add(stretch(s,t,width+2))

    def lamp(self, x, z, rotation=0):
        self.instance('lantern-post',x,z,rotation=rotation)

    def access(self, x, z, rx):
        self.setbacks.add(centered(x,z,rx))

    def roads_at_grade(self):
        def band(road, lo, hi, material, start=None, end=None):
            x,z,u,v,_,_ = road
            rect = ((x+lo, z if start is None else start, x+hi, v if end is None else end) if x==u
                    else (x if start is None else start, z+lo, u if end is None else end, z+hi))
            self.box(rect,0,0,material)

        def coords(road):
            x,z,u,v,r,kind = road
            return (z,v,x,r,kind) if x==u else (x,u,z,r,kind)

        def junctions(road):
            start,end,c,r,_ = coords(road)
            for other in self.roads:
                if (road[0]==road[2]) == (other[0]==other[2]):
                    continue
                a,b,cross,w,_ = coords(other)
                if start <= cross <= end and a-w <= c <= b+w:
                    yield cross,w

        for road in self.roads:
            x,z,u,v,r,_ = road
            self.setbacks.add(expanded((x,z,u,v), r+11) if z==v else (x-r-11,z-2,x+r+11,v+2))
            if x==u:
                self.lanes.add((x-r,z,x+r,v))
            else:
                self.lanes.add((x,z-r,u,z+r))
            band(road,-r-8,r+8,'setts')
            for sign in (-1,1):
                band(road,*sorted((sign*(r+3),sign*(r+7))),'block')
                band(road,sign*(r+2),sign*(r+2),'curb')
                band(road,sign*(r+8),sign*(r+8),'stone')
        for road in self.roads:
            r=road[4]
            band(road,-r-1,r+1,'road')
            for sign in (-1,1):
                band(road,sign*(r+1),sign*(r+1),'dark')
        # The next pass touches only the interior of each lane; crossings stay clear of junction centers.
        crosswalks = set()
        for road in self.roads:
            start,end,c,r,kind = coords(road)
            joins = sorted(set(junctions(road)))
            for p in range(((start+22)//26+1)*26,end-16,26):
                if all(abs(p-j)>w+20 for j,w in joins):
                    band(road,0,0,'sandstone' if kind=='arterial' else 'line',p,p+7)
            for cross,w in joins:
                for sign in (-1,1):
                    p=cross+sign*(w+14)
                    if start+4<=p<=end-4 and all(j==cross or abs(p-j)>ww+9 for j,ww in joins):
                        key=(road[0]==road[2],c,p)
                        if key in crosswalks:
                            continue
                        crosswalks.add(key)
                        band(road,-r-8,r+8,'setts',p-2,p+2)
                        band(road,-r-1,r+1,'road',p-2,p+2)
                        for offset in range(-r+1,r,3):
                            band(road,offset,offset,'line',p-2,p+2)
                        for off in (-r-2,r+2):
                            band(road,off,off,'sandstone',p-2,p+2)
            spacing = 74 if kind=='arterial' else 82
            for index,p in enumerate(range(start+29,end-24,spacing)):
                off=(r+6)*(-1 if index%2 else 1)
                x,z = (c+off,p) if road[0]==road[2] else (p,c+off)
                if (all(abs(p-j)>w+27 for j,w in joins) and not self.envelopes.hits(centered(x,z,4))
                        and not self.arrivals.hits(centered(x,z,4))):
                    self.lamp(x,z,(90 if off>0 else 270) if road[0]==road[2] else (0 if off<0 else 180))

    def pier(self, x, z, top, large=False):
        # Stone footing and cornice, with a recessed timber face under a projecting capital.
        r=6 if large else 3
        self.box(centered(x,z,r+1),1,1,'dark')
        self.box(centered(x,z,r),2,3,'stone')
        self.box(centered(x,z,r-1),4,5,'carved')
        self.box(centered(x,z,r-2),6,top-4,'carved')
        if top>=12:
            for dx,dz in ((r-2,0),(-r+2,0),(0,r-2),(0,-r+2)):
                self.box(centered(x+dx,z+dz,0),7,top-5,'beam')
        self.box(centered(x,z,r-1),top-3,top-3,'sandstone')
        self.box(centered(x,z,r),top-2,top-1,'stone')
        self.box(centered(x,z,r+1),top,top,'roof')
        if large:
            self.box(centered(x,z,4),top+1,top+2,'stone')
            self.box(centered(x,z,2),top+3,top+8,'carved')
            for dx,dz in ((3,0),(-3,0),(0,3),(0,-3)):
                self.box(centered(x+dx,z+dz,0),top+5,top+6,'floor_light')
            self.box(centered(x,z,4),top+7,top+8,'beam')
            self.box(centered(x,z,5),top+9,top+10,'roof')
            self.box(centered(x,z,3),top+11,top+12,'roof')
            self.box(centered(x,z,1),top+13,top+14,'roof_edge')

    def lintel(self, a, b, y, width=4):
        self.ribbon((a,b),width-2,y-2,y-1,'beam')
        self.ribbon((a,b),width,y,y+1,'roof')
        self.ribbon((a,b),width-1,y+2,y+2,'roof')
        self.ribbon((a,b),width-3,y+3,y+3,'roof_edge')
        for t in (1,2,3):
            x,z = (round((a[i]*(4-t)+b[i]*t)/4) for i in (0,1))
            self.box(centered(x,z,0),y-3,y-3,'lamp')

    def shelter(self, x, z, rx, rz, tall=8):
        self.box(centered(x,z,rx+4,rz+4),0,0,'setts')
        self.box(centered(x,z,rx+2,rz+2),0,0,'board')
        for a in (x-rx,x+rx):
            for b in (z-rz,z+rz):
                self.box(centered(a,b,1),1,2,'stone')
                self.box(centered(a,b,0),3,tall-1,'beam')
        self.box(centered(x,z,rx+2,rz+2),tall,tall,'beam')
        self.box(centered(x,z,rx+3,rz+3),tall+1,tall+1,'roof')
        self.box(centered(x,z,rx+2,max(1,rz-1)),tall+2,tall+2,'roof')
        self.box(centered(x,z,rx+1,max(1,rz-3)),tall+3,tall+3,'roof_edge')
        for a in (x-rx//2,x+rx//2):
            self.box(centered(a,z,0),tall-1,tall-1,'lamp')
        for b in (z-rz+1,z+rz-1):
            self.box(centered(x,b,max(1,rx-4),0),1,1,'bench')

    def planter(self, x, z, rx, rz):
        self.box(centered(x,z,rx+1,rz+1),0,0,'stone')
        self.box(centered(x,z,rx+1,rz+1),1,1,'stone')
        self.box(centered(x,z,rx,rz),1,1,'earth')
        for offset in range(-rx+1,rx,3):
            self.disk(x+offset,z,1,2,2,'bloom' if offset%4==0 else 'azalea',max(1,rz-1))

    def hub(self):
        self.setbacks.add(HUB)
        self.landmarks.append(dict(id='stone-timber-court',x=0,z=0,radius=[187,187]))
        self.prism(tuple(circle(0,0,77,77,16,pi/16)),0,0,'setts')
        self.disk(0,0,66,0,0,'stone')
        self.disk(0,0,53,0,0,'setts')
        self.disk(0,0,42,0,0,'block')
        for r,mat in ((27,'stone'),(25,'dark'),(23,'stone'),(12,'bronze'),(10,'sandstone'),(5,'carved')):
            self.prism(tuple(circle(0,0,r,r,8,pi/8)),0,0,mat)
        for step in range(8):
            a=step*pi/4
            x,z=round(cos(a)*19),round(sin(a)*19)
            self.prism(((x-3,z),(x,z-3),(x+3,z),(x,z+3)),0,0,'dark')
            self.box(centered(x,z,0),0,0,'floor_light')

        for axis in range(4):
            angle=axis*pi/2
            def xy(u,v):
                return round(u*cos(angle)-v*sin(angle)),round(u*sin(angle)+v*cos(angle))

            # Dark stone thresholds and slit planting frame an increasingly narrow promenade.
            profile=[(37,8),(66,9),(93,11),(125,14),(152,18),(180,18),(188,15)]
            for d,mat in ((5,'setts'),(1,'dark'),(0,'block')):
                points=[xy(u,v+d) for u,v in profile]+[xy(u,-v-d) for u,v in reversed(profile)]
                self.prism(points,0,0,mat)
            self.prism([xy(u,v) for u,v in ((157,-16),(188,-15),(188,15),(157,16))],0,0,'stone')
            self.prism([xy(u,v) for u,v in ((177,-15),(188,-15),(188,15),(177,15))],0,0,'setts')
            for u in (159,170,181,187):
                a,b=xy(u,-17),xy(u,17)
                self.box(stretch(a,b),0,0,'curb' if u==187 else 'stone')
            for sign in (-1,1):
                a,b=xy(185,sign*20),xy(223,sign*20)
                self.walk((a,b),2,'block','setts',reserve=False)
                for u in (99,134,162):
                    x,z=xy(u,sign*(24 if u<160 else 29))
                    self.lamp(x,z,(axis*90+90 if sign>0 else axis*90+270)%360)
                a,b=xy(187,sign*14),xy(193,sign*23)
                self.walk((a,b),2,'block','setts',reserve=False)
            for off in range(-11,12,3):
                self.box(stretch(xy(202,off),xy(206,off)),0,0,'line')
            for off in (-19,19):
                self.box(stretch(xy(202,off-3),xy(206,off+3)),0,0,'setts')

            # A low arcade ties each of the tall courtyard piers to four supporting piers.
            walkway=[]
            for a in (16,30,45,60,74):
                r=a*pi/180
                x,z=xy(round(64*cos(r)),round(64*sin(r)))
                self.pier(x,z,34 if a==45 else 16,large=a==45)
                walkway.append((x,z))
            self.ribbon(walkway,7,0,0,'stone')
            self.ribbon(walkway,5,0,0,'block')
            for a,b in zip(walkway,walkway[1:]):
                self.lintel(a,b,17)
            # Each arcade opens to a separate garden with a connected walk and stone basin.
            x,z=xy(99,97)
            self.walk([xy(70,18),xy(77,40),xy(73,72),xy(78,106),xy(97,124),xy(130,115),
                       xy(138,88),xy(119,64),xy(59,43)],4,reserve=False)
            self.disk(x,z,20,-3,0,'stone',14)
            self.disk(x,z,17,-2,0,'water',11)
            self.disk(x,z,4,0,1,'mossy',3)
            for u,v in ((84,89),(105,116),(115,87)):
                a,b=xy(u,v)
                self.box(centered(a,b,1),0,0,'floor_light')
            a,b=xy(111,63)
            self.shelter(a,b,6,5)
            for u,v,kind,size in ((137,62,'oak','giant'),(77,113,'birch','stand'),(120,113,'oak','stand'),
                                  (146,106,'fir','stand'),(94,144,'fir','stand'),(152,44,'fir','sapling'),
                                  (70,140,'oak','stand'),(56,95,'birch','stand')):
                a,b=xy(u,v)
                self.plant(a,b,kind,size,placed=True)
            self.walk([xy(160,19),xy(171,41),xy(181,64),xy(167,87),xy(145,104),xy(130,115)],
                      3,'mud','setts',reserve=False)
            for u,v,kind,size in ((171,55,'birch','stand'),(192,76,'fir','stand'),(177,108,'fir','stand'),
                                  (150,124,'oak','stand'),(154,156,'oak','giant'),(181,158,'fir','stand'),
                                  (189,182,'birch','stand'),(118,178,'fir','stand'),(190,125,'birch','sapling')):
                a,b=xy(u,v)
                self.plant(a,b,kind,size,placed=True)
            for u,v in ((38,28),(30,40),(35,18),(73,22),(171,46),(149,106)):
                a,b=xy(u,v)
                self.planter(a,b,3,2)

    def architecture(self):
        return {'schemaVersion':1,'physicalSigns':False,'authoritativeSurface':True,
                'scene':{'groundCoverSeed':885093,
                         'palette':{k:'minecraft:'+v[0] for k,v in PALETTE.items()},
                         'previewColors':{k:v[1] for k,v in PALETTE.items()},
                         'templates':self.templates,'instances':self.instances,'shapes':self.shapes}}

    def grow_templates(self):
        def lamp(post):
            post.box(centered(0,0,1),1,1,'stone')
            post.box(centered(0,0,0),2,2,'carved')
            post.box(centered(0,0,0),3,7,'beam')
            post.box((-1,-1,1,2),7,7,'dark')
            post.box((0,2,0,2),6,6,'lamp')
            post.box((-1,-1,1,2),8,8,'roof_edge')
        self.template('lantern-post',lamp)

        def crown(tree, x, y, z, rx, ry, rz, leaf):
            tree.shape('ellipsoid',centered(x,z,rx,rz),y-ry,y+ry,leaf)

        def limb(tree, u, y, v, reach, rise, thick, axis, bark):
            tip=u+reach
            points=((u,y-thick),(tip,y+rise-1),(tip,y+rise+1),(u,y+thick))
            lo,hi=sorted((u,tip))
            rect=(lo,v-thick,hi,v+thick) if axis=='z' else (v-thick,lo,v+thick,hi)
            if axis=='x':
                points=tuple((v,u) for u,v in points)
            tree.shape('polygon',rect,y-thick,y+rise+1,bark,axis=axis,points=points)

        for kind,bark,leaf,shade in (('oak','bark','oak_leaf','dark_leaf'),('birch','birch','birch_leaf','oak_leaf'),
                                     ('dark','blackwood','dark_leaf','oak_leaf'),('fir','spruce','fir_leaf','fir_leaf')):
            for size,heights in (('sapling',(7,9,11)),('stand',(13,16,19,22,26)),('giant',(42,49,57))):
                for index,h in enumerate(heights):
                    name=f'{kind}-{size}-{index}'
                    rng=Random(3706+index*143+h*261+sum(map(ord,kind)))
                    def draw(tree):
                        giant=size=='giant'
                        r=max(1,h//11) if giant else 1 if h>16 and kind!='birch' else 0
                        spread=max(2,round(h*(.27 if kind=='fir' else .30 if kind=='birch' else .36)))
                        tree.disk(0,0,spread+2,0,0,'soil',max(2,spread-1))
                        tree.disk(0,0,r+1,1,max(1,h//9),bark)
                        tree.disk(0,0,r,1,round(h*.62),bark)
                        drift=rng.choice((-1,1)) if h>10 else 0
                        tree.disk(drift,0,max(0,r-1),round(h*.32),round(h*.9),bark)
                        if giant:
                            for dx,dz in ((-1,0),(1,0),(0,-1),(0,1)):
                                length=r+rng.randrange(4,8)
                                limb(tree,dx*length+dz*length,2,0,-(dx+dz)*length,h//7,2,'z' if dx else 'x',bark)
                                tree.disk(dx*length,dz*length,2,1,1,bark)
                        if kind=='fir':
                            for i,height in enumerate((.35,.46,.57,.68,.79,.88)):
                                cy=round(h*height)
                                radius=max(2,spread-i*spread//7)
                                cx,cz=rng.randint(-1,1),rng.randint(-1,1)
                                tree.shape('cone',centered(cx,cz,radius,max(1,radius-rng.randrange(3))),
                                           cy,min(h,cy+max(4,int(h*.32))),leaf)
                                if h>=16 and i<4:
                                    ox,oz=rng.choice(((-radius//2,1),(radius//2,-1),(0,radius//2),(1,-radius//2)))
                                    crown(tree,ox,cy+1,oz,max(2,radius//2),1,max(2,radius//2),shade)
                            tree.shape('cone',centered(drift,0,max(1,spread//3)),round(.81*h),h+1,leaf)
                        elif size=='sapling':
                            crown(tree,drift,round(h*.70),1,spread,max(2,h//4),spread,leaf)
                            crown(tree,drift+2,h-1,-1,max(2,spread-1),2,max(1,spread-2),shade)
                        else:
                            arms=[(1,'z'),(-1,'x'),(-1,'z'),(1,'x')]
                            rng.shuffle(arms)
                            for i,(sign,axis) in enumerate(arms):
                                reach=sign*(spread//2+rng.randrange(1,max(2,spread//2)))
                                side=rng.randint(-max(1,r//2),max(1,r//2))
                                y=round(h*(.43+.063*i))
                                rise=round(h*rng.uniform(.13,.22))
                                limb(tree,0,y,side,reach,rise,max(1,r-1),axis,bark)
                                px,pz=(reach,side) if axis=='z' else (side,reach)
                                rx=max(2,int(spread*rng.uniform(.43,.66)))
                                cy=y+rise+max(1,h//12)
                                crown(tree,px,cy,pz,rx,max(2,int(h*.14)),max(2,rx+rng.randint(-2,1)),shade if i%2==0 else leaf)
                                if giant or i%2==0:
                                    dx,dz=sign*max(2,rx//2),rng.choice((-2,2))
                                    if axis=='x':
                                        dx,dz=dz,dx
                                    crown(tree,px+dx,cy+max(1,h//12),pz+dz,max(2,rx//2),max(2,h//10),max(2,rx//2),leaf)
                            crown(tree,drift+1,round(h*.88),-2,max(2,int(spread*.63)),max(2,h//6),max(2,int(spread*.55)),leaf)
                            if giant:
                                crown(tree,-spread//3,h-2,spread//3,spread//2,h//7,spread//2,shade)
                    self.template(name,draw)
                    self.trees[kind,size].append(name)

    def court(self, q, machine):
        x0,z0,x1,z1=q['courtBounds']
        mx,mz=q['x'],q['z']
        width,height,depth=machine['size']
        fx,fz=q['forecourt']
        sx,sz=mx+width-1,mz+depth-1
        street=z0-1
        late=q['stage']=='late'
        monumental=late and max(width,height,depth)>=125
        # The surveyed pad remains flush, and markers still overlay it at the same anchors.
        shoulder=3 if late else 1
        self.box(expanded((mx,mz,sx,sz),shoulder+1),0,0,'dark' if late else 'stone')
        self.box(expanded((mx,mz,sx,sz),shoulder),0,0,'block')
        if monumental and min(width,depth)>=50:
            # Flush inlays mark the loading apron and the outer service strip without obstructing builds.
            for px in (mx+4,sx-4):
                self.box((px,mz+4,px,sz-4),0,0,'setts')
                for pz in range(mz+8,sz-4,22):
                    self.box((px-1,pz,px+1,pz+1),0,0,'stone')
            for pz in (mz+4,sz-4):
                self.box((mx+4,pz,sx-4,pz),0,0,'setts')
        at=street+(11 if abs(street)>1220 else 8)
        gate_width=18 if monumental else 10 if late else min(5,max(2,width//2+1))
        self.box((fx-gate_width-1,at,fx+gate_width+1,mz-1),0,0,'setts')
        self.box((fx-gate_width,at,fx+gate_width,mz-1),0,0,'stone' if late else 'block')
        for off in (-gate_width,gate_width):
            self.box((fx+off,at,fx+off,mz-1),0,0,'curb')
        if not late:
            # Small workshops share the same lane and one planted corner instead of a bare rectangular yard.
            self.box((x0+4,at+2,x0+9,mz+2),0,0,'soil')
            self.box(centered(x0+6,mz-1,1),1,2,'mossy')
            self.disk(x0+6,mz-2,1,3,4,'azalea')
            return

        entry=street+24
        for off in (-gate_width-4,gate_width+4):
            self.pier(fx+off,entry,20 if monumental else 12)
        self.lintel((fx-gate_width-4,entry),(fx+gate_width+4,entry),21 if monumental else 13,5)
        self.box((x0+5,entry-5,x1-5,entry+4),0,0,'stone')
        self.box((fx-gate_width,entry-5,fx+gate_width,entry+4),0,0,'block')
        self.box((x0+5,entry+3,x1-5,entry+3),0,0,'curb')
        self.walk(((x0+7,entry),(x0+7,sz+10),(x1-7,sz+10),(x1-7,entry)),3,'setts','mossy')
        for side,px in ((-1,x0+8),(1,x1-8)):
            self.planter(px,entry-5,3,2)
            self.lamp(px,entry+10,0)
            if monumental:
                # Open side galleries sit outside the build envelope, leaving two full delivery lanes.
                length=min(96,depth-8)
                if length>=18:
                    for offset in (0,length//2,length):
                        self.pier(px,mz+offset,10)
                    self.lintel((px,mz),(px,mz+length//2),11)
                    self.lintel((px,mz+length//2),(px,mz+length),11)
                kx=px-side*7
                for index,pz in enumerate(range(mz+20,sz+4,44)):
                    self.plant(kx,pz,'fir' if index%2 else 'birch','sapling',placed=True)
            else:
                self.plant(px,sz+10,'oak' if side<0 else 'birch','sapling',placed=True)
        if monumental:
            self.landmarks.append(dict(id='court-'+q['id'].split(':')[1]+'-'+str(q['slotIndex']),
                                       x=fx,z=entry,radius=[gate_width,8]))

    def yard(self, hall):
        x,z=hall['x'],hall['z']
        x1,z1=x+hall['width']-1,z+hall['depth']-1
        cx=(x+x1)//2
        self.box((x,z,x1,z1),0,0,'stone')
        self.box(tuple(hall['productionBounds']),0,0,'block')
        for off in (-1,1):
            px=cx+off*74
            self.shelter(px,z+30,4,8,9)
            self.shelter(px,z1-21,4,8,9)
        self.walk(((cx,z+16),(cx,-403 if z<0 else 260)),7,'block','setts')
        for px in (cx-28,cx+28):
            self.planter(px,z+6,8,2)
        self.box((x,z+12,x1,z+12),0,0,'curb')

    def lake(self, name, x, z, rx, rz, phase, tree):
        self.setbacks.add(centered(x,z,round(rx*1.35),round(rz*1.35)))
        def shoreline(s):
            points=[]
            for i in range(40):
                a=i*pi/20
                radius=s*(1+.085*sin(3*a+phase)+.052*cos(5*a-phase))
                points.append((x+round(rx*radius*cos(a)),z+round(rz*radius*sin(a))))
            return points
        for s,y,top,material in ((1.09,0,0,'earth'),(1.034,0,0,'gravel'),(1,-1,0,'water'),(.88,-3,-2,'water'),
                                 (.70,-5,-4,'water'),(.48,-8,-6,'water')):
            self.prism(shoreline(s),y,top,material)
        ring=shoreline(1.17)
        self.walk(ring+ring[:1],4,'mud','gravel',reserve=False)
        west,east=ring[20][0],ring[0][0]
        entry,exit_=(1240,2330) if x>0 else (-2330,-1240)
        for a,b in ((entry,west),(east,exit_)):
            self.walk(((a,z),(b,z)),4,'setts','stone',reserve=False)
            self.shore_links.add((a,z-5,b,z+5))
        side=-1 if x>0 else 1
        tx=x+side*38
        self.disk(tx,z,35,-3,0,'earth',27)
        self.disk(tx,z,29,0,0,'grass',23)
        self.disk(tx,z+8,18,1,2,'earth',16)
        self.disk(tx,z+8,15,3,3,'moss',13)
        self.plant(tx,z+8,tree,'giant',3,placed=True)
        bridge=sorted(((west if side<0 else east),tx))
        self.box((bridge[0],z-4,bridge[1],z+4),0,0,'board')
        for dz in (-5,5):
            self.box((bridge[0],z+dz,bridge[1],z+dz),0,0,'stone')
            self.box((bridge[0],z+dz,bridge[1],z+dz),1,1,'rail')
            for i in range(bridge[0]+12,bridge[1]-8,18):
                self.box((i,z+dz,i,z+dz),-7,2,'stone')
                if i%3==0:
                    self.box((i,z+dz,i,z+dz),3,3,'floor_light')
        for offset,ori in ((10,1),(30,-1)):
            px,pz=ring[offset]
            self.walk(((px,pz),(px+8*ori,pz+18*ori)),4,'stone','setts',reserve=False)
            self.shelter(px+10*ori,pz+20*ori,10,7,10)
        for i,(px,pz) in enumerate(shoreline(1.09)):
            if abs(pz-z)<24 or i%3==0:
                continue
            self.disk(px,pz,self.rng.randint(2,5),1,1,'azalea',2)
        for j,s in enumerate((1.11,1.26)):
            for i,(px,pz) in enumerate(shoreline(s)):
                if abs(pz-z)<28 or abs(i-10)<=1 or abs(i-30)<=1:
                    continue
                px+=self.rng.randint(-6,6)
                pz+=self.rng.randint(-6,6)
                self.plant(px,pz,tree if (j+i)%4 else 'birch','stand' if j else 'sapling',placed=True)
        self.landmarks.append(dict(id=name,x=x,z=z,radius=[rx,rz],tree=[tx,z+8]))

    def glade(self, x, z, entry):
        self.access(x,z,21)
        self.walk((entry,(x,z)),3)
        self.disk(x,z,16,0,0,'gravel',12)
        self.disk(x,z,13,0,0,'mud',10)
        self.shelter(x,z,6,4)
        for side in (-1,1):
            a,b=x+side*12,z-9*side
            self.disk(a,b,4,0,0,'soil',3)
            self.disk(a,b,3,1,1,'mossy',2)
            self.disk(a+side,b,2,2,2,'azalea')

    def greenways(self):
        for sx in (-1,1):
            for z in (-1094,-710,-507,634,1071):
                points=[(sx*x,z+dz) for x,dz in ((22,0),(108,10),(202,26),(314,15),(427,-22),(524,-28),
                                                 (638,-9),(705,27),(821,31),(925,7),(1034,-19),(1112,-16),(1200,0))]
                self.walk(points,4)
                for i in (2,6,9):
                    x,pz=points[i]
                    zz=pz+(-1 if i%3 else 1)*22
                    self.glade(x,zz,(x,pz))
                    self.lamp(x+sx*7,pz+6,0)
            # Two shorter branches connect the docks with the quiet trails outside the perimeter streets.
            for z in (-2230,-1398,-365,369,1060,2166):
                self.walk([(sx*x,z+dz) for x,dz in ((2370,0),(2398,-6),(2427,7),(2466,0))],4)
                self.glade(sx*2466,z,(sx*2466,z+8))
        # A connected park behind the fusion yards, including the once-empty (587, 911) view.
        points=[(524,811),(524,833),(535,863),(552,891),(587,917),(657,921),
                (728,946),(790,1004),(868,1034),(917,1080)]
        self.walk(points,4)
        self.glade(642,950,points[5])
        for x,z,kind,size in ((594,952,'oak','giant'),(573,885,'birch','stand'),(573,952,'fir','stand'),
                              (625,887,'fir','stand'),(680,885,'fir','stand'),(692,943,'oak','stand'),
                              (621,919,'birch','sapling'),(729,978,'oak','stand'),(558,916,'birch','stand')):
            self.plant(x,z,kind,size,placed=True)
        self.landmarks.append(dict(id='fusion-woodland-trail',x=587,z=917,radius=[105,42]))

    def woodlands(self):
        # Continuous woodland with elongated meadows; the field varies coverage, not the visible tree grid.
        first_tree=len(self.instances)
        step=24
        for z in range(-2472,2472,step):
            for x in range(-2472,2472,step):
                gx,gz=x+self.rng.randint(-10,10),z+self.rng.randint(-10,10)
                strength=0.62 + .24*sin(gx/62+cos(gz/105)) + .27*sin(gz/107+gx/167) + .13*cos(gx/45-gz/62)
                if self.rng.random()>strength or not self.free(gx,gz,6):
                    continue
                kind=self.rng.choice(('fir','fir','dark','birch') if gz<0 and gx<0 else
                                     ('fir','birch','birch','oak') if gz<0 else
                                     ('oak','oak','dark','fir') if gx<0 else ('oak','fir','oak','birch'))
                self.plant(gx,gz,kind,'stand' if self.rng.random()<.85 else 'sapling')
                if strength>.82:
                    self.plant(gx+self.rng.choice((-9,9)),gz+self.rng.choice((-7,8)),kind,'sapling')
        # Retain the natural canopy above the feeder paths, not trunks in their walking surface.
        self.instances[first_tree:]=[tree for tree in self.instances[first_tree:]
                                     if not self.shore_links.hits(centered(tree['x'],tree['z'],3))]
        # Rock outcrops, low foliage and groups of saplings give open patches depth at walking height.
        for _ in range(2300):
            x,z=(self.rng.randint(-2470,2470) for _ in range(2))
            if not self.free(x,z,8):
                continue
            height,offset,leaf=self.rng.randint(2,3),self.rng.choice((-4,4)),self.rng.choice(('bloom','azalea'))
            if self.shore_links.hits(centered(x,z,6)):
                continue
            self.disk(x,z,5,0,0,'earth',3)
            self.shape('ellipsoid',centered(x,z,3,2),0,height,'tuff')
            self.disk(x+1,z,2,2,2,'moss')
            self.disk(x+offset,z+2,2,1,1,leaf)


def build():
    catalog=(WORLDGEN/f'{ORIGINAL}_machines.json').read_bytes()
    layout=json.loads((WORLDGEN/f'{ORIGINAL}_layout.json').read_bytes())
    machines={m['id']:m for m in json.loads(catalog)['reservations']}
    park=Park()
    park.grow_templates()
    streets=defaultdict(set)
    for plot in layout['plots']:
        xmin,zmin,xmax,zmax=plot['courtBounds']
        sx=1 if xmax>0 else -1
        lanes=(0,1220) if abs(xmin if sx>0 else xmax)<1220 else (1220,2350)
        streets[zmin-1].add(tuple(sorted(sx*x for x in lanes)))
        w,_,d=machines[plot['id']]['size']
        park.envelopes.add(footprint(plot['x'],plot['z'],w,d))
        park.arrivals.add(centered(*plot['forecourt'],3))
        park.setbacks.add(expanded((xmin,zmin,xmax,zmax),2))
    for hall in layout['halls']:
        park.envelopes.add(tuple(hall['productionBounds']))
        park.setbacks.add(expanded(footprint(hall['x'],hall['z'],hall['width'],hall['depth']),12))
    for side in (-1,1):
        a,b=sorted((side*188,side*2350))
        park.road(0,a,0,b,14,'arterial')
        park.road(a,0,b,0,14,'arterial')
        for r in (1220,2350):
            park.road(r*side,-r,r*side,r,12,'ring')
            park.road(-r,r*side,r,r*side,12,'ring')
    for z,spans in streets.items():
        # Merge adjacent arms into one continuous street so lanes and crossings share a single layer.
        runs=[]
        for a,b in sorted(spans):
            if runs and runs[-1][1]==a:
                runs[-1]=(runs[-1][0],b)
            else:
                runs.append((a,b))
        for a,b in runs:
            park.road(a,z,b,z,10 if abs(z)>1220 else 7,'local')
    park.road(-321,-419,321,-419,7,'local')
    park.road(-321,252,321,252,7,'local')
    park.roads_at_grade()
    park.hub()
    for hall in layout['halls']:
        park.yard(hall)
    for q in layout['plots']:
        park.court(q,machines[q['id']])
    for lake in (('mist-fir-lake',-1775,-686,268,203,0.9,'fir'),('terraced-lake',1777,-711,289,221,1.7,'birch'),
                 ('amber-bay',-1760,714,293,210,3.1,'dark'),('star-mirror-lake',1795,718,279,218,4.8,'oak')):
        park.lake(*lake)
    park.greenways()
    park.woodlands()
    lo,_,hi,_=ISLAND
    for y,inset,material in ((-9,1,'dark'),(-5,2,'tuff'),(-1,3,'mossy')):
        for rect in ((lo,lo,lo+inset,hi),(hi-inset,lo,hi,hi),(lo,lo,hi,lo+inset),(lo,hi-inset,hi,hi)):
            park.box(rect,y,y,material)
    layout['landmarks']=park.landmarks
    check_geometry(park)
    return catalog,layout,park.architecture()


def check_geometry(park):
    references=0
    for s in [*park.shapes,*(s for template in park.templates.values() for s in template)]:
        b=s['bounds']
        assert all(lo<=hi for lo,hi in zip(b,b[3:])),s
        if s['type']=='polygon':
            u,v={'x':(1,2),'y':(0,2),'z':(0,1)}[s.get('axis','y')]
            assert all(b[u]<=x<=b[u+3] and b[v]<=z<=b[v+3] for x,z in s['points']),s
    for s in park.shapes:
        x,y,z,u,h,v=s['bounds']
        rect=(x,z,u,v)
        assert contains(ISLAND,rect) and h<=70,s
        if h>0 or s['material']=='water':
            assert not park.envelopes.hits(rect),s
        if h>=1 and y<=4:
            assert not park.arrivals.hits(rect),s
            assert not park.lanes.hits(rect),s
        references+=(u//16-x//16+1)*(v//16-z//16+1)
    for instance in park.instances:
        x,y,z,r,key=(instance[k] for k in ('x','y','z','rotation','template'))
        for s in park.templates[key]:
            a,j,b,c,k,d=s['bounds']
            if r==90: a,b,c,d=-d,a,-b,c
            if r==180: a,b,c,d=-c,-d,-a,-b
            if r==270: a,b,c,d=b,-c,d,-a
            rect=(a+x,b+z,c+x,d+z)
            assert contains(ISLAND,rect) and y+k<=70,instance
            if y+k>0:
                assert not park.envelopes.hits(rect),(instance,s)
            if y+k>=1 and y+j<=4:
                assert not park.arrivals.hits(rect) and not park.lanes.hits(rect),(instance,s)
            references+=((c+x)//16-(a+x)//16+1)*((d+z)//16-(b+z)//16+1)
    assert references <= 1_000_000,references


def main():
    catalog,layout,architecture=build()
    (WORLDGEN/f'{PRESET}_machines.json').write_bytes(catalog)
    for role,data in (('layout',layout),('architecture',architecture)):
        (WORLDGEN/f'{PRESET}_{role}.json').write_text(encode(data)+'\n',encoding='utf-8',newline='\n')
    print(f'{len(layout["plots"])} preserved machine sites; {len(architecture["scene"]["instances"])} landscape instances')


if __name__=='__main__':
    main()
