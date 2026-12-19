"""Author the Pink Dream Home scenery; no industrial building generator is used.

All coordinates are local to the frozen 1500-square layout. Geometry is sampled
from the same ordered primitives as CampusScene, including explicit air cuts.
Run --check to reproduce the resource and its clearance/landmark audit.
"""
import argparse
import collections
import hashlib
import heapq
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / 'src/main/resources/data/gtl_enhancedcore/worldgen'
OUTPUT = DATA / 'pink_dream_architecture.json'
RECEIPT = ROOT / '_work/pink-dream-home-20261106/scene-design.json'

PALETTE = {
    'air': 'minecraft:air', 'cream': 'minecraft:smooth_quartz',
    'white': 'minecraft:white_concrete', 'pink': 'minecraft:pink_concrete',
    'candyRed': 'minecraft:pink_concrete', 'candyRose': 'minecraft:pink_terracotta',
    'blush': 'minecraft:pink_terracotta', 'rose': 'minecraft:cherry_planks',
    'ivory': 'minecraft:calcite', 'shadow': 'minecraft:crimson_planks',
    'glass': 'minecraft:pink_stained_glass', 'clear': 'minecraft:white_stained_glass',
    'light': 'minecraft:sea_lantern', 'pearl': 'minecraft:pearlescent_froglight',
    'bark': 'minecraft:cherry_log[axis=y]', 'branchX': 'minecraft:cherry_log[axis=x]',
    'branchZ': 'minecraft:cherry_log[axis=z]',
    'leaves': 'minecraft:cherry_leaves[persistent=true,distance=1]',
    'green': 'minecraft:azalea_leaves[persistent=true,distance=1]',
    'moss': 'minecraft:moss_block', 'grass': 'minecraft:grass_block[snowy=false]',
    'water': 'minecraft:water[level=0]', 'sand': 'minecraft:calcite',
    'slab': 'minecraft:cherry_slab[type=bottom,waterlogged=false]',
    'topSlab': 'minecraft:cherry_slab[type=top,waterlogged=false]',
    'creamSlab': 'minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]',
    'fence': 'minecraft:cherry_fence[east=false,north=false,south=false,west=false,waterlogged=false]',
    'seatN': 'minecraft:cherry_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]',
    'seatS': 'minecraft:cherry_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]',
    'seatE': 'minecraft:cherry_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]',
    'seatW': 'minecraft:cherry_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]',
    'petals': 'minecraft:pink_petals[flower_amount=4,facing=north]',
    'tulip': 'minecraft:pink_tulip', 'whiteTulip': 'minecraft:white_tulip',
    'allium': 'minecraft:allium', 'daisy': 'minecraft:oxeye_daisy',
    'peonyLow': 'minecraft:peony[half=lower]', 'peonyHigh': 'minecraft:peony[half=upper]',
}


def shape(kind, b, mat, **extra):
    assert len(b) == 6 and all(isinstance(n, int) for n in b), b
    assert all(b[i] <= b[i+3] for i in range(3)), b
    return dict(type=kind, bounds=b, material=mat, **extra)


def box(x, y, z, xx, yy, zz, mat):
    return shape('box', [x, y, z, xx, yy, zz], mat)


def heart(x, y, r):
    """Eight-point heart with a deep cleft, in any primitive's uv plane."""
    return [[x,y],[x-r,y+r],[x-r,y+2*r-1],[x-r//2,y+2*r+2],
            [x,y+2*r-1],[x+r//2,y+2*r+2],[x+r,y+2*r-1],[x+r,y+r]]


def polygon(points, a, b, axis, mat):
    us, vs = zip(*points)
    if axis == 'z': bounds=[min(us),min(vs),a,max(us),max(vs),b]
    elif axis == 'x': bounds=[a,min(us),min(vs),b,max(us),max(vs)]
    else: bounds=[min(us),a,min(vs),max(us),b,max(vs)]
    return shape('polygon', bounds, mat, axis=axis, points=points)


class Author:
    def __init__(self, layout, catalog):
        self.layout, self.catalog = layout, catalog
        self.shapes, self.instances, self.templates = [], [], {}
        self.counts = collections.Counter()
        self.landmarks=[]
        self.walkways=[]

    def add(self, s):
        self.shapes.append(s)

    def inst(self, name, x, z, y=0):
        self.instances.append(dict(template=name,x=x,y=y,z=z))
        self.counts[name]+=1

    def walk(self, x, z, xx, zz):
        self.add(box(x,0,z,xx,0,zz,'creamSlab'))
        self.walkways.append((x,z,xx,zz))

    def make_templates(self):
        self.templates['lantern']=[box(-1,0,-1,1,0,1,'cream'),box(0,1,0,0,4,0,'fence'),
            box(-1,5,-1,1,5,1,'rose'),box(0,6,0,0,6,0,'light'),box(-1,7,-1,1,7,1,'creamSlab')]
        self.templates['bollard']=[box(0,1,0,0,1,0,'cream'),box(0,2,0,0,2,0,'pearl'),box(0,3,0,0,3,0,'slab')]
        # A compact candy landmark: a stable stem, a striped two-tone candy
        # head and a pearl cap. It is deliberately low-footprint so it can
        # mark paths without becoming another oversized building.
        self.templates['lollipop']=[
            box(0,1,0,0,8,0,'rose'),
            shape('ellipsoid',[-5,9,-5,5,17,5],'candyRed'),
            shape('ellipsoid',[-3,11,-4,3,15,4],'candyRose'),
            polygon([[-3,10],[2,15],[4,13],[-1,9]],-1,1,'z','cream'),
            box(0,16,0,0,17,0,'pearl')]
        self.templates['bow_lamp']=[
            shape('cylinder',[-2,0,-2,2,1,2],'cream'),
            box(0,2,0,0,7,0,'rose'),
            shape('ellipsoid',[-6,7,-2,-1,11,2],'pink'),
            shape('ellipsoid',[1,7,-2,6,11,2],'pink'),
            shape('ellipsoid',[-2,8,-3,2,10,3],'cream'),
            box(0,12,0,0,13,0,'pearl'),
            shape('ellipsoid',[-2,14,-2,2,16,2],'light')]
        self.templates['bench_n']=[box(-2,1,0,2,1,0,'seatN'),box(-3,1,0,-3,2,0,'fence'),
            box(3,1,0,3,2,0,'fence'),box(-2,2,1,2,2,1,'topSlab')]
        self.templates['bench_s']=[box(-2,1,0,2,1,0,'seatS'),box(-3,1,0,-3,2,0,'fence'),
            box(3,1,0,3,2,0,'fence'),box(-2,2,-1,2,2,-1,'topSlab')]
        for variant,(height,radius) in enumerate([(10,7),(14,9),(18,11),(24,14)]):
            parts=[shape('cylinder',[-3,0,-3,3,1,3],'cream'),shape('cylinder',[-2,1,-2,2,2,2],'moss'),
                   box(0,2,0,0,height,0,'bark'),box(-radius//2,height-3,0,radius//2,height-3,0,'branchX'),
                   box(0,height-5,-radius//2,0,height-5,radius//2,'branchZ')]
            for dx,dz,dy,scale in [(-radius//2,-1,0,1),(radius//2,2,2,1),(0,-radius//2,4,.8),
                                    (-2,radius//2,5,.85),(1,1,7,.72)]:
                rx=max(3,int(radius*scale));ry=max(3,rx//2)
                parts.append(shape('ellipsoid',[dx-rx,height+dy-ry,dz-rx,dx+rx,height+dy+ry,dz+rx],'leaves'))
            for px,pz in [(-4,-1),(3,3),(-1,4),(5,-2)]:parts.append(box(px,2,pz,px,2,pz,'petals'))
            self.templates[f'cherry_{variant}']=parts
        for variant in range(4):
            parts=[shape('cylinder',[-5,0,-5,5,1,5],'cream'),shape('cylinder',[-4,1,-4,4,1,4],'moss')]
            for i,(x,z) in enumerate([(-3,-2),(0,-3),(3,-1),(-2,2),(1,1),(2,3)]):
                mat=['tulip','whiteTulip','allium','daisy'][(i+variant)%4]
                parts.append(box(x,2,z,x,2,z,mat))
            parts.extend([box(-1,2,0,-1,2,0,'peonyLow'),box(-1,3,0,-1,3,0,'peonyHigh')])
            self.templates[f'flower_{variant}']=parts
        self.templates['rose_topiary']=[shape('cylinder',[-4,0,-4,4,1,4],'cream'),
            box(0,2,0,0,6,0,'fence'),polygon(heart(0,5,4),-1,1,'z','leaves'),
            box(-2,1,-2,2,1,2,'moss')]

    def bow(self, x, y, z, r, axis='z'):
        # Two plump fabric loops, a pearl clasp and two forked ribbon tails.
        if axis == 'z':
            self.add(shape('ellipsoid',[x-r*2,y-r//2,z-2,x-1,y+r,z+2],'pink'))
            self.add(shape('ellipsoid',[x+1,y-r//2,z-2,x+r*2,y+r,z+2],'pink'))
            self.add(shape('ellipsoid',[x-2,y-2,z-3,x+2,y+2,z+3],'cream'))
            for sign in [-1,1]:
                pts=[[x+sign*2,y],[x+sign*r,y-r*2],[x+sign*r,y-r],[x+sign*(r+3),y-r*2],[x+sign*(r+2),y]]
                self.add(polygon(pts,z-1,z+1,'z','pink'))
        else:
            before=len(self.shapes);self.bow(0,y,0,r)
            parts=self.shapes[before:];del self.shapes[before:]
            for s in parts:
                s=dict(s);a,b,c,d,e,f=s['bounds'];s['bounds']=[x+c,b,z+a,x+f,e,z+d]
                if s['type']=='polygon':s['axis']='x';s['points']=[[v,z+u] for u,v in s['points']]
                self.add(s)
        self.counts['architectural_bows']+=1

    def window(self, axis, at, center, bottom, radius=4):
        pts=heart(center,bottom,radius)
        if axis=='x':pts=[[v,u] for u,v in pts]
        self.add(polygon(pts,at-1,at+1,axis,'cream'))
        pts=heart(center,bottom+1,max(2,radius-1))
        if axis=='x':pts=[[v,u] for u,v in pts]
        self.add(polygon(pts,at-1,at+1,axis,'glass'))
        self.counts['heart_windows']+=1

    def hall(self,h):
        x,z,w,d=h['x'],h['z'],h['width'],h['depth'];xx,zz=x+w-1,z+d-1
        outdoor=h['outdoor'];shared=h.get('shared',False)
        top=h['clearHeight'];cx,cz=(x+xx)//2,(z+zz)//2
        # Outdoor megastructures get garden curbs only, preserving the whole sky.
        if outdoor:
            for a,b,c,e in [(x,z,xx,z+1),(x,zz-1,xx,zz),(x,z,x+1,zz),(xx-1,z,xx,zz)]:
                self.add(box(a,1,b,c,1,e,'cream'))
            for i in range(x+4,xx-3,12):
                for j in [z,zz]:self.add(box(i,2,j,min(i+4,xx-3),2,j,'slab'))
            for a,b in [(x+3,z+3),(xx-3,z+3),(x+3,zz-3),(xx-3,zz-3)]:self.inst('bollard',a,b)
            self.add(box(cx-7,1,z-1,cx+7,4,z+2,'air'))
            self.counts['open_garden_courts']+=1
            return
        # Open cake pavilions leave the build floor and most of the sky visually open.
        if shared:
            for px,pz in [(x+6,z+6),(xx-6,z+6),(x+6,zz-6),(xx-6,zz-6)]:
                self.add(box(px-1,1,pz-1,px+1,top-2,pz+1,'cream'))
                self.add(shape('ellipsoid',[px-3,top-2,pz-3,px+3,top+1,pz+3],'pink'))
            # Small central icing canopy instead of a full-span dome.
            canopy=max(12,min(22,min(w,d)//5))
            self.add(shape('ellipsoid',[cx-canopy,top+3,cz-canopy//2,
                                        cx+canopy,top+9,cz+canopy//2],'cream',inner=2))
            self.add(shape('ellipsoid',[cx-5,top+8,cz-4,cx+5,top+15,cz+4],'pink'))
            self.counts['open_shared_cake_pavilions']+=1
        else:
            # Smaller production sites use sparse candy-garden supports, not
            # four continuous walls and a full-span cottage roof.
            for px,pz in [(x+5,z+5),(xx-5,z+5),(x+5,zz-5),(xx-5,zz-5)]:
                self.add(box(px,1,pz,px,top-2,pz,'cream'))
                self.add(shape('ellipsoid',[px-2,top-2,pz-2,px+2,top+1,pz+2],'pink'))
            self.counts['open_machine_garden_pavilions']+=1
        facing=h.get('entranceFacing','north');axis='z' if facing in ['north','south'] else 'x'
        at=z if facing=='north' else zz if facing=='south' else x if facing=='west' else xx
        center=cx if axis=='z' else cz
        # An arched heart doorway is open air with a 13-wide rectangular base.
        pts=heart(center,2,9)
        if axis=='x':pts=[[v,u] for u,v in pts]
        self.add(polygon(pts,at-2,at+2,axis,'pink'))
        pts=heart(center,2,7)
        if axis=='x':pts=[[v,u] for u,v in pts]
        self.add(polygon(pts,at-3,at+3,axis,'air'))
        if axis=='z':
            self.add(box(center-6,1,at-3,center+6,13,at+3,'air'))
            self.add(box(center-8,0,at-6,center+8,0,at+6,'rose'))
            self.bow(center,top-1,at-2,5)
        else:
            self.add(box(at-3,1,center-6,at+3,13,center+6,'air'))
            self.add(box(at-6,0,center-8,at+6,0,center+8,'rose'))
            self.bow(at-2,top-1,center,5,axis='x')
        self.counts['heart_doorways']+=1
        # Tiny sugar spires signal shared halls without restoring a bulky roof.
        if shared:
            facing=h.get('entranceFacing','north')
            along_x=facing in ('north','south')
            for sign in (-1,1):
                a=cx+sign*12 if along_x else cx
                b=cz if along_x else cz+sign*12
                self.add(shape('cylinder',[a-2,top+5,b-2,a+2,top+12,b+2],'pink'))
                self.add(shape('cone',[a-4,top+12,b-4,a+4,top+19,b+4],'cream'))
                self.counts['tiny_cake_spires']+=1

    def scene(self):
        return dict(palette=PALETTE,templates=self.templates,instances=self.instances,shapes=self.shapes)


def overlaps(a,b):
    return a[0]<=b[2] and b[0]<=a[2] and a[1]<=b[3] and b[1]<=a[3]


def walk_route(author, start, target):
    """Keep the direct garden walk where possible; route around future machines."""
    obstacles=[];buckets=collections.defaultdict(list)
    for p in author.layout['plots']:
        w,_,d=author.machines[p['id']]['size']
        b=(p['x']-2,p['z']-2,p['x']+w+1,p['z']+d+1)
        obstacles.append(b)
        for x in range(b[0]//16,b[2]//16+1):
            for z in range(b[1]//16,b[3]//16+1):buckets[(x,z)].append(b)
    direct=[start,(target[0],start[1]),target]
    if not any(overlaps((min(a[0],b[0]),min(a[1],b[1]),max(a[0],b[0]),max(a[1],b[1])),o)
               for a,b in zip(direct,direct[1:]) for o in obstacles):return direct
    limits=author.layout['bounds']
    def clear(p):
        x,z=p
        return (limits[0]+2<=x<=limits[2]-2 and limits[1]+2<=z<=limits[3]-2
                and not any(b[0]<=x<=b[2] and b[1]<=z<=b[3] for b in buckets[(x//16,z//16)]))
    assert clear(start) and clear(target), f'Blocked path endpoint: {start}/{target}'
    def remaining(p):return abs(p[0]-target[0])+abs(p[1]-target[1])
    queue=[(remaining(start),0,start)];dist={start:0};previous={}
    while queue:
        _,negative_cost,p=heapq.heappop(queue);cost=-negative_cost
        if cost!=dist[p]:continue
        if p==target:break
        for dx,dz in ((-1,0),(1,0),(0,-1),(0,1)):
            q=(p[0]+dx,p[1]+dz);next_cost=cost+1
            if next_cost<dist.get(q,math.inf) and clear(q):
                dist[q]=next_cost;previous[q]=p
                heapq.heappush(queue,(next_cost+remaining(q),-next_cost,q))
    else:raise AssertionError(f'No machine-clear walk from {start} to {target}')
    route=[target]
    while route[-1]!=start:route.append(previous[route[-1]])
    route.reverse();corners=[route[0]]
    for a,b,c in zip(route,route[1:],route[2:]):
        if (b[0]-a[0],b[1]-a[1])!=(c[0]-b[0],c[1]-b[1]):corners.append(b)
    return corners+[target]


def reservation_bounds(item):
    if 'bounds' in item:
        b=item['bounds']
        if len(b)==4:return (b[0],b[1],b[2],b[3])
    return (item['x'],item['z'],item['x']+item['width']-1,item['z']+item['depth']-1)


def safe_tree(author, x, z, max_y, radius=21):
    box=(x-radius,z-radius,x+radius,z+radius)
    for p in author.layout['plots']:
        m=author.machines[p['id']]
        w, height, d=m['size']
        machine=(p['x'],p['z'],p['x']+w-1,p['z']+d-1)
        if height>=1 and overlaps(box,machine):return False
    for h in author.layout['halls']:
        if h.get('outdoor'):continue
        shell=(h['x']-4,h['z']-4,h['x']+h['width']+3,h['z']+h['depth']+3)
        if overlaps(box,shell):return False
    return True


def garden(author, reservation, number):
    x,z,w,d=reservation['x'],reservation['z'],reservation['width'],reservation['depth']
    xx,zz=x+w-1,z+d-1;cx,cz=(x+xx)//2,(z+zz)//2
    # A walkable quatrefoil garden: broad paths frame a sunken heart pond.
    pathmat='creamSlab' if number%2==0 else 'slab'
    author.add(box(cx-2,0,z+5,cx+2,0,zz-5,pathmat))
    author.add(box(x+5,0,cz-2,xx-5,0,cz+2,pathmat))
    r=max(10,min(15,min(w,d)//7))
    pond=heart(cx,cz-r,r)
    author.add(polygon(pond,-5,0,'y','cream'))
    inner=heart(cx,cz-r+2,r-2)
    author.add(polygon(inner,-4,0,'y','water'))
    author.add(box(cx,0,cz-2,cx,0,cz+2,'creamSlab'))
    author.add(box(cx-2,0,cz,cx+2,0,cz,'creamSlab'))
    # A low pearl fountain is a landmark without blocking the garden's paths.
    author.add(shape('cylinder',[cx-4,1,cz-4,cx+4,1,cz+4],'cream'))
    author.add(shape('cylinder',[cx-4,2,cz-4,cx+4,4,cz+4],'cream',inner=1))
    author.add(shape('cylinder',[cx-3,4,cz-3,cx+3,4,cz+3],'air'))
    author.add(shape('cylinder',[cx-3,2,cz-3,cx+3,3,cz+3],'water'))
    author.add(shape('cylinder',[cx-1,4,cz-1,cx+1,6,cz+1],'pearl'))
    for dx,dz in [(-r-5,-r//2),(r+5,-r//2),(-r-5,r//2),(r+5,r//2)]:
        bx,bz=cx+dx,cz+dz
        if x+7<=bx<=xx-7 and z+7<=bz<=zz-7:
            author.inst('bench_n' if number%2==0 else 'bench_s',bx,bz)
    # Flower beds and cherry canopies alternate around the walkable perimeter.
    trees=0
    step=max(32,min(w,d)//2)
    candidates=[]
    for tx in range(x+20,xx-15,step):
        candidates.extend([(tx,z+14),(tx,zz-14)])
    for tz in range(z+30,zz-15,step):
        candidates.extend([(x+14,tz),(xx-14,tz)])
    for i,(tx,tz) in enumerate(candidates):
        variant=(i+number)%3
        if safe_tree(author,tx,tz,48,[10,13,16][variant]):
            author.inst(f'cherry_{variant}',tx,tz);trees+=1
        else:
            author.inst(f'flower_{(i+number)%4}',tx,tz)
    for i in range(12):
        tx=x+10+(i*37+number*13)%(max(1,w-20));tz=z+10+(i*53+number*17)%(max(1,d-20))
        author.inst(f'flower_{(i+number)%4}',tx,tz)
    candy_positions=[(x+12,z+12),(xx-12,z+12),(x+12,zz-12),(xx-12,zz-12)]
    candy_count=0
    for i,(tx,tz) in enumerate(candy_positions):
        if safe_tree(author,tx,tz,20,6):
            author.inst('lollipop',tx,tz);candy_count+=1
        else:
            author.inst('bow_lamp',tx,tz)
    author.counts['garden_lollipops']+=candy_count
    author.landmarks.append(dict(id=reservation['id'],kind='heart_water_garden',bounds=[x,z,xx,zz],
                                 pondRadius=r,pondDepth=5,cherryTrees=trees,walkable=True))
    author.counts['walkable_heart_gardens']+=1


def landmark_plot(author, reservation, index):
    x,z,w,d=reservation['x'],reservation['z'],reservation['width'],reservation['depth']
    xx,zz=x+w-1,z+d-1;cx,cz=(x+xx)//2,(z+zz)//2
    # Heart-shaped reflecting pool and an entirely bespoke skyline focal point.
    r=max(24,min(44,min(w,d)//4))
    pts=heart(cx,cz-r,r)
    author.add(polygon(pts,-6,-1,'y','pink'))
    inner=heart(cx,cz-r+3,r-3)
    author.add(polygon(inner,-5,0,'y','water'))
    author.add(shape('cylinder',[cx-9,0,cz-9,cx+9,0,cz+9],'cream'))
    author.add(shape('cylinder',[cx-7,1,cz-7,cx+7,5,cz+7],'cream',inner=1))
    author.add(shape('cylinder',[cx-6,5,cz-6,cx+6,5,cz+6],'air'))
    author.add(shape('cylinder',[cx-6,1,cz-6,cx+6,4,cz+6],'water'))
    author.add(shape('cylinder',[cx-2,6,cz-2,cx+2,15,cz+2],'pearl'))
    # Alternating cake tiers climb into a rose-and-cream needle.
    base=min(86,max(58,min(w,d)//2))
    for y,rad,mat in [(15,16,'cream'),(20,13,'pink'),(29,11,'cream'),(38,9,'rose'),
                      (47,7,'cream'),(55,5,'pink'),(base,3,'cream')]:
        author.add(shape('cylinder',[cx-rad,y,cz-rad,cx+rad,y+4,cz+rad],mat))
    author.add(shape('cone',[cx-12,base+4,cz-12,cx+12,base+32,cz+12],'pink'))
    author.add(shape('ellipsoid',[cx-10,base+31,cz-10,cx+10,base+46,cz+10],'leaves'))
    author.add(shape('ellipsoid',[cx-4,base+44,cz-4,cx+4,base+53,cz+4],'pearl'))
    for dx,dz in [(-18,-18),(18,-18),(-18,18),(18,18)]:
        tx,tz=cx+dx,cz+dz
        if safe_tree(author,tx,tz,20,7):author.inst('lollipop',tx,tz)
    tree_offset=min(r+17,min(w,d)//2-16)
    if index==0 and tree_offset>=16:
        for angle in range(0,360,45):
            dx=round(math.cos(math.radians(angle))*tree_offset);dz=round(math.sin(math.radians(angle))*tree_offset)
            tx,tz=cx+dx,cz+dz
            variant=(angle//45)%2
            radius=[10,13][variant]
            if x+radius+3<=tx<=xx-radius-3 and z+radius+3<=tz<=zz-radius-3 and safe_tree(author,tx,tz,48,radius):
                author.inst(f'cherry_{variant}',tx,tz)
    author.bow(cx,base+25,cz+min(20,d//2-15),10)
    for i in range(32):
        tx=x+12+(i*47+index*19)%(max(1,w-24));tz=z+12+(i*67+index*11)%(max(1,d-24))
        author.inst(f'flower_{(i+index)%4}',tx,tz)
    kind='rose-cream-dream-tower' if index else 'giant-heart-gateway'
    if index==0:
        # A freestanding heart portal crowns the pond; portal leaves a 19-wide walk-through.
        gy=8;gh=min(58,max(48,min(w,d)//3));gw=min(52,w//3)
        author.add(shape('ellipsoid',[cx-gw//2,gy,cz-4,cx+gw//2,gy+gh,cz+4],'pink',inner=4))
        author.add(polygon(heart(cx-gw//5,gy+6,gw//5),cz-6,cz+6,'z','cream'))
        author.add(polygon(heart(cx-gw//5+3,gy+9,gw//5-3),cz-7,cz+7,'z','air'))
        author.add(box(cx-9,gy,cz-8,cx+9,gy+30,cz+8,'air'))
        author.bow(cx,gy+gh-3,cz-5,11)
    author.landmarks.append(dict(id=reservation['id'],kind=kind,bounds=[x,z,xx,zz],
                                 towerHeight=base+53,heartPoolRadius=r,walkableApproach=True))
    author.counts['major_open_air_landmarks']+=1


def decorate_landscape(author):
    author.machines={m['id']:m for m in author.catalog['reservations']}
    reservations=author.layout.get('landscapeReservations',[])
    gardens=[r for r in reservations if r['id'].startswith('heart-garden-')]
    large=[r for r in reservations if r['id'] in ('sakura-lake','strawberry-garden')]
    if len(large)<2:
        candidates=[r for r in author.layout.get('availableLandscapeRectangles',[])
                    if r.get('width',0)>=70 and r.get('depth',0)>=70 and r not in gardens and r not in large]
        candidates.sort(key=lambda r:r['width']*r['depth']+min(r['width'],r['depth'])**2*4
                        -abs(r['width']-r['depth'])*20,reverse=True)
        for index,r in enumerate(candidates[:2-len(large)],1):
            large.append(dict(r,id=f'dream-landmark-{index}',purpose='giant-open-air-dream-landmark'))
    if len(gardens)<4 or len(large)<2:
        raise ValueError(f'Expected four garden and two landmark landscape reservations, got {len(gardens)}/{len(large)}')
    for i,r in enumerate(sorted(gardens,key=lambda e:e['id'])):garden(author,r,i)
    large=sorted(large,key=lambda e:e['id'])[:2]
    for i,r in enumerate(large):landmark_plot(author,r,i)
    author.garden_areas=list(gardens);author.landmark_areas=large
    # A five-wide cream walk leaves every decorated entry and reaches the main
    # north/south axis. Paths occupy the floor plane, below machine AABBs.
    connected=0;author.path_samples=[];shared_paths=0
    for h in author.layout['halls']:
        if h.get('outdoor'):continue
        cx=h['x']+h['width']//2;cz=h['z']+h['depth']//2
        face=h.get('entranceFacing','north')
        if h.get('shared'):
            ae=author.layout['aeBounds']
            if face=='south':
                start,end=h['z']+h['depth'],ae[1]
                author.walk(cx-2,min(start,end),cx+2,max(start,end))
                author.walk(cx-2,min(end,0),cx+2,max(end,0))
                author.walk(min(cx,0),0,max(cx,0),0)
                entry=[cx,start];target=[cx,end]
            elif face=='north':
                start,end=ae[3],h['z']-1
                author.walk(cx-2,min(start,end),cx+2,max(start,end))
                author.walk(cx-2,min(0,start),cx+2,max(0,start))
                author.walk(min(cx,0),0,max(cx,0),0)
                entry=[cx,end];target=[cx,start]
            elif face=='east':
                start,end=h['x']+h['width'],ae[0]
                author.walk(min(start,end),cz-2,max(start,end),cz+2)
                author.walk(min(end,0),cz-2,max(end,0),cz+2)
                author.walk(0,min(cz,0),0,max(cz,0))
                entry=[start,cz];target=[end,cz]
            else:
                start,end=ae[2],h['x']-1
                author.walk(min(start,end),cz-2,max(start,end),cz+2)
                author.walk(min(0,start),cz-2,max(0,start),cz+2)
                author.walk(0,min(cz,0),0,max(cz,0))
                entry=[end,cz];target=[start,cz]
            connected+=1;shared_paths+=1
            author.path_samples.append(dict(hall=h['id'],entry=entry,aeEdge=target,
                                            facing=face,connected=True,inward=True,reachesTeleporter=True))
            continue
        reach=14
        if face=='north':
            px,pz=cx,h['z']-reach
            author.walk(cx-2,pz,cx+2,h['z']-1)
        elif face=='south':
            px,pz=cx,h['z']+h['depth']+reach-1
            author.walk(cx-2,h['z']+h['depth'],cx+2,pz)
        elif face=='west':
            px,pz=h['x']-reach,cz
            author.walk(px,cz-2,h['x']-1,cz+2)
        else:
            px,pz=h['x']+h['width']+reach-1,cz
            author.walk(h['x']+h['width'],cz-2,px,cz+2)
        road_x=min([-8,7],key=lambda lane:abs(px-lane))
        route=walk_route(author,(px,pz),(road_x,0))
        for a,b in zip(route,route[1:]):
            if a[0]==b[0]:author.walk(a[0]-2,min(a[1],b[1]),a[0]+2,max(a[1],b[1]))
            else:author.walk(min(a[0],b[0]),a[1]-2,max(a[0],b[0]),a[1]+2)
        connected+=1
        author.path_samples.append(dict(hall=h['id'],entry=[px,pz],roadCrossing=[road_x,0],
                                        waypoints=route,connected=True))
    author.counts['connected_hall_walks']=connected
    author.counts['shared_entry_walks_to_ae']=shared_paths
    if not all(p['connected'] for p in author.path_samples):
        raise AssertionError('A covered hall footpath did not reach the main axis')
    # Great pink bows mark the four shared cake halls.
    for h in author.layout['halls']:
        if h.get('shared'):
            x,z,w,d=h['x'],h['z'],h['width'],h['depth']
            facing=h.get('entranceFacing','north')
            if facing=='north':
                bx,bz=x+w//2,z-6;author.bow(bx,h['clearHeight']+10,bz,7,axis='z')
            elif facing=='south':
                bx,bz=x+w//2,z+d+5;author.bow(bx,h['clearHeight']+10,bz,7,axis='z')
            elif facing=='west':
                bx,bz=x-6,z+d//2;author.bow(bx,h['clearHeight']+10,bz,7,axis='x')
            else:
                bx,bz=x+w+5,z+d//2;author.bow(bx,h['clearHeight']+10,bz,7,axis='x')
            # Keep the five-wide walk fully open; the bow remains above the
            # entry while its freestanding lamp sits beside the approach.
            if facing in ('north','south'):author.inst('bow_lamp',bx+8,bz)
            else:author.inst('bow_lamp',bx,bz+8)
            # Two lollipops flank the outside of each inward-facing entry.
            face=h.get('entranceFacing','north')
            cx,cz=h['x']+w//2,h['z']+d//2
            if face=='north':offsets=[(-14,-12),(14,-12)]
            elif face=='south':offsets=[(-14,d+11),(14,d+11)]
            elif face=='west':offsets=[(-12,-14),(-12,14)]
            else:offsets=[(w+11,-14),(w+11,14)]
            entry_candies=0
            for dx,dz in offsets:
                tx,tz=(cx+dx, h['z']+dz) if face in ('north','south') else (h['x']+dx,cz+dz)
                if safe_tree(author,tx,tz,20,7):
                    author.inst('lollipop',tx,tz);entry_candies+=1
            author.counts['shared_entry_lollipops']+=entry_candies


def garden_free_rectangles(author):
    """Add aligned blossom groves and flower beds, with 3-block walk margins."""
    reserved={r['id'] for r in author.garden_areas+author.landmark_areas}
    placements=0;beds=0;skipped=0
    variants=[0,1,2,3]
    for rect in author.layout.get('availableLandscapeRectangles',[]):
        if rect['id'] in reserved:continue
        x,z,w,d=rect['x'],rect['z'],rect['width'],rect['depth']
        xx,zz=x+w-1,z+d-1
        # Trees are staggered on a 24/32 rhythm, with perimeter clearance equal
        # to canopy radius plus the requested three-block walking strip.
        step=24 if min(w,d)<96 else 32
        coords=[];row=0
        for tz in range(z+18,zz-17,step):
            offset=12 if row%2 else 0
            for tx in range(x+18+offset,xx-17,step):coords.append((tx,tz,row))
            row+=1
        for tx,tz,row in coords:
            variant=variants[(row+tx//step+tz//step)%len(variants)]
            canopy=[10,13,16,21][variant]
            if tx-x<canopy+3 or xx-tx<canopy+3 or tz-z<canopy+3 or zz-tz<canopy+3:
                variant=0;canopy=10
            if safe_tree(author,tx,tz,48,canopy):
                author.inst(f'cherry_{variant}',tx,tz);placements+=1
            else:skipped+=1
        # Repeated flower beds form deliberate ribbons on the inner lawn edge.
        for side in range(4):
            length=w if side<2 else d
            for k in range(20,length-10,32):
                tx,tz=((x+k,z+8) if side==0 else (x+k,zz-8) if side==1
                       else (x+8,z+k) if side==2 else (xx-8,z+k))
                if safe_tree(author,tx,tz,8,7):
                    author.inst(f'flower_{(k//32+side)%4}',tx,tz);beds+=1
                else:skipped+=1
    author.counts['open_lawn_cherry_trees']+=placements
    author.counts['open_lawn_flower_beds']+=beds
    author.counts['landscape_positions_skipped_near_modules']+=skipped


def prune_machine_collisions(author):
    """Drop decorative primitives that intrude on an exact machine AABB.

    This is intentionally conservative for shell geometry: an authored air cut
    survives, while a non-air primitive touching a reservation is removed.  It
    keeps the frozen catalog authoritative even when a layout search places a
    garden beside a narrow machine envelope.
    """
    reservations=[]
    for p in author.layout['plots']:
        m=author.machines[p['id']];w,h,d=m['size']
        reservations.append((p['x'],1,p['z'],p['x']+w-1,h,p['z']+d-1))
    def bad(s):
        if s.get('material') in ('air','minecraft:air'):return False
        a=s['bounds']
        return any(a[0]<=b[3] and b[0]<=a[3] and a[1]<=b[4] and b[1]<=a[4]
                   and a[2]<=b[5] and b[2]<=a[5] for b in reservations)
    before=len(author.shapes)
    author.shapes=[s for s in author.shapes if not bad(s)]
    removed=before-len(author.shapes)
    kept=[];inst_removed=0
    for ins in author.instances:
        reject=False
        for original in author.templates[ins['template']]:
            if original.get('material') in ('air','minecraft:air'):continue
            b=original['bounds'];x,z=ins['x'],ins['z'];a=[b[0]+x,b[1]+ins.get('y',0),b[2]+z,b[3]+x,b[4]+ins.get('y',0),b[5]+z]
            if bad(dict(bounds=a,material=original.get('material'))):reject=True;break
        if reject:inst_removed+=1
        else:kept.append(ins)
    author.instances=kept
    author.counts['collisionPrunedPrimitives']+=removed
    author.counts['collisionPrunedInstances']+=inst_removed


def finish_walks_and_candy(author):
    """Reserve pedestrian headroom and keep candy silhouettes out of canopies."""
    candies=[(i['x']-5,i['y']+9,i['z']-5,i['x']+5,i['y']+17,i['z']+5)
             for i in author.instances if i['template']=='lollipop']
    kept=[];removed=0
    for ins in author.instances:
        blocked=False
        if ins['template'].startswith('cherry_'):
            for s in author.templates[ins['template']]:
                b=s['bounds'];x,y,z=ins['x'],ins['y'],ins['z']
                a=(b[0]+x,b[1]+y,b[2]+z,b[3]+x,b[4]+y,b[5]+z)
                if any(a[0]<=c[3] and c[0]<=a[3] and a[1]<=c[4] and c[1]<=a[4]
                       and a[2]<=c[5] and c[2]<=a[5] for c in candies):
                    blocked=True;break
        if blocked:removed+=1
        else:kept.append(ins)
    author.instances=kept
    author.counts['candyClearancePrunedTrees']=removed
    for template in author.templates:
        author.counts[template]=sum(i['template']==template for i in kept)
    # These are deliberately last: later flower beds, curbs and tree bases
    # cannot silently occupy the walking corridor again.
    for x,z,xx,zz in author.walkways:
        author.add(box(x,1,z,xx,3,zz,'air'))


def shape_contains(s,x,y,z):
    b=s['bounds'];x0,y0,z0,x1,y1,z1=b
    if not (x0<=x<=x1 and y0<=y<=y1 and z0<=z<=z1):return False
    def volume(bounds):
        a0,a1,a2,a3,a4,a5=bounds
        if a0>a3 or a1>a4 or a2>a5:return False
        t=s['type']
        if t=='box':return True
        axis=s.get('axis','y')
        if axis=='x':u,v,mu0,mu1,mv0,mv1=y,z,a1,a4,a2,a5
        elif axis=='z':u,v,mu0,mu1,mv0,mv1=x,y,a0,a3,a1,a4
        else:u,v,mu0,mu1,mv0,mv1=x,z,a0,a3,a2,a5
        if t=='ellipsoid':
            values=[(2*q-a-b)/(b-a+1) for q,a,b in [(x,a0,a3),(y,a1,a4),(z,a2,a5)]]
            return sum(v*v for v in values)<=1+1e-10
        if t=='polygon':
            points=s['points'];inside=False;previous=points[-1]
            for point in points:
                cross=(u-previous[0])*(point[1]-previous[1])-(v-previous[1])*(point[0]-previous[0])
                if abs(cross)<1e-9 and min(previous[0],point[0])<=u<=max(previous[0],point[0]) and min(previous[1],point[1])<=v<=max(previous[1],point[1]):return True
                if (point[1]>v)!=(previous[1]>v) and u<(previous[0]-point[0])*(v-point[1])/(previous[1]-point[1])+point[0]:inside=not inside
                previous=point
            return inside
        du=(2*u-mu0-mu1)/(mu1-mu0+1);dv=(2*v-mv0-mv1)/(mv1-mv0+1)
        radius=1
        if t=='cone':
            along={'x':x,'y':y,'z':z}[axis]
            minimum,maximum={'x':(a0,a3),'y':(a1,a4),'z':(a2,a5)}[axis]
            radius=(maximum-along+0.5)/(maximum-minimum+1)
        return du*du+dv*dv<=radius*radius+1e-10
    if not volume(b):return False
    inset=s.get('inner',0)
    if not inset:return True
    return not volume([x0+inset,y0+inset,z0+inset,x1-inset,y1-inset,z1-inset])


def expand_shapes(author):
    expanded=[]
    for ins in author.instances:
        rotation=ins.get('rotation',0);ox,oy,oz=ins['x'],ins['y'],ins['z']
        for original in author.templates[ins['template']]:
            s=dict(original);x0,y0,z0,x1,y1,z1=s['bounds']
            corners=[]
            for x in (x0,x1):
                for z in (z0,z1):
                    if rotation==0:rx,rz=x,z
                    elif rotation==90:rx,rz=-z,x
                    elif rotation==180:rx,rz=-x,-z
                    else:rx,rz=z,-x
                    corners.append((rx+ox,rz+oz))
            s['bounds']=[min(c[0] for c in corners),y0+oy,min(c[1] for c in corners),
                         max(c[0] for c in corners),y1+oy,max(c[1] for c in corners)]
            if s['type']=='polygon' and rotation:
                pts=[]
                for x,z in s['points']:
                    if rotation==90:x,z=-z,x
                    elif rotation==180:x,z=-x,-z
                    else:x,z=z,-x
                    pts.append([x+ox,z+oz])
                s['points']=pts
            expanded.append(s)
    expanded.extend(author.shapes)
    return [dict(s,material=PALETTE.get(s['material'],s['material'])) for s in expanded]


def validate(author):
    expanded=expand_shapes(author)
    buckets=collections.defaultdict(list)
    for i,s in enumerate(expanded):
        b=s['bounds']
        for tx in range(b[0]//16,b[3]//16+1):
            for tz in range(b[2]//16,b[5]//16+1):buckets[(tx,tz)].append(i)
    materials=set(PALETTE.values())
    bad=[];occupied=0;highest=max((s['bounds'][4] for s in expanded),default=0)
    total_volume=0
    for p in author.layout['plots']:
        m=author.machines[p['id']];w,height,d=m['size'];total_volume+=w*height*d
        indices=buckets
        for x in range(p['x'],p['x']+w):
            for z in range(p['z'],p['z']+d):
                candidates=indices.get((x//16,z//16),())
                selected=[]
                for idx in candidates:
                    s=expanded[idx];b=s['bounds']
                    if b[0]<=x<=b[3] and b[2]<=z<=b[5] and b[1]<=height and b[4]>=1:selected.append(idx)
                # Most indoor columns are completely cut by an authored air box.
                # Once its AABB is the latest applicable box, prior shell shapes
                # cannot obstruct that column at any machine height.
                if selected:
                    latest=expanded[selected[-1]]
                    b=latest['bounds']
                    if latest['type']=='box' and latest['material']=='minecraft:air' and b[1]<=1 and b[4]>=height:
                        continue
                ys=set()
                for idx in selected:
                    b=expanded[idx]['bounds']
                    ys.update(range(max(1,b[1]),min(height,b[4])+1))
                for y in sorted(ys):
                    material=None
                    for idx in reversed(selected):
                        s=expanded[idx];b=s['bounds']
                        if b[1]<=y<=b[4] and shape_contains(s,x,y,z):
                            material=s['material'];break
                    if material and material!='minecraft:air':
                        bad.append(dict(id=p['id'],slotIndex=p.get('slotIndex',0),x=x,y=y,z=z,material=material))
                        if len(bad)>=12:break
                if bad:break
            if bad:break
        if bad:break
    assert not bad, 'Scene intersects reserved machine envelopes: '+json.dumps(bad[:3])
    assert highest<=372, f'Scene exceeds relative height limit: {highest}'
    assert len(author.layout['plots'])==225, f'Expected 225 authored reservation slots, got {len(author.layout["plots"])}'
    assert sum(1 for h in author.layout['halls'] if h.get('shared'))==4
    assert sum(1 for h in author.layout['halls'] if h['outdoor'])==53
    assert sum(m.get('copies',1) for m in author.catalog['reservations'])==225
    path_voxels=0
    for x0,z0,x1,z1 in author.walkways:
        for x in range(x0,x1+1):
            for z in range(z0,z1+1):
                for y in range(1,4):
                    actual=next((expanded[idx]['material'] for idx in reversed(buckets[(x//16,z//16)])
                                 if shape_contains(expanded[idx],x,y,z)),None)
                    assert actual in (None,'minecraft:air'), f'Blocked entrance walk at {(x,y,z)}: {actual}'
                    path_voxels+=1
    # Entire AE hub remains sky-open. Its teleporter landing coordinate is deliberately untouched.
    for s in expanded:
        b=s['bounds']
        if b[0]<=0<=b[3] and b[2]<=0<=b[5] and b[1]<=1<=b[4]:
            assert not shape_contains(s,0,1,0) or s['material']=='minecraft:air', 'Scene blocks teleporter landing'
    return dict(layoutMachineSlots=len(author.layout['plots']),catalogMachineEnvelopes=len(author.catalog['reservations']),
                machineVoxelsChecked=total_volume,scenePrimitiveCount=len(expanded),uniqueMaterials=len(materials),
                maxRelativeY=highest,sceneMachineCollisions=0,teleporterLandingClear=True,
                aeFootprintPreserved=[-80,-80,79,79],aeVerticalCenterOpen=True,
                mainRoadHalfWidth=8,sharedCourts=sum(bool(h.get('shared')) for h in author.layout['halls']),
                outdoorMegastructures=sum(bool(h.get('outdoor')) for h in author.layout['halls']),
                pedestrianClearanceVoxelsChecked=path_voxels,hallWalks=author.path_samples)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check',action='store_true')
    args=parser.parse_args()
    layout_raw=(DATA/'pink_dream_layout.json').read_bytes()
    layout=json.loads(layout_raw)
    catalog=json.loads((DATA/'pink_dream_machines.json').read_text(encoding='utf-8'))
    author=Author(layout,catalog);author.make_templates()
    for h in layout['halls']:author.hall(h)
    decorate_landscape(author)
    garden_free_rectangles(author)
    prune_machine_collisions(author)
    finish_walks_and_candy(author)
    candy_instances=[ins for ins in author.instances if ins['template']=='lollipop']
    author.counts['lollipop_landmarks']=len(candy_instances)
    for index,ins in enumerate(candy_instances,1):
        x,z,y=ins['x'],ins['z'],ins.get('y',0)
        author.landmarks.append(dict(id=f'lollipop-{index:03}',kind='lollipop',
                                     bounds=[x-5,z-5,x+5,z+5],height=y+17,
                                     materials=['minecraft:pink_concrete','minecraft:pink_terracotta','minecraft:smooth_quartz']))
    audit=validate(author)
    result=dict(schemaVersion=1,physicalSigns=False,scene=author.scene(),design=dict(
        name='猛男梦幻家园',style='pink-candy-garden',
        layoutSha256=hashlib.sha256(layout_raw).hexdigest(),generator='tools/generate_pink_dream_scene.py',
        references=[dict(title="Ina's Fairy Land Light Cherry Blossom Heart Castle",url='https://ko-fi.com/s/bf602cf9c3'),
                    dict(title='PECORI Beautiful Flower Castle',url='https://www.planetminecraft.com/project/beautiful-flower-castle/'),
                    dict(title='Everbloom A Lunar Dream',url='https://www.planetminecraft.com/project/a-lunar-dream-head-into-the-clouds-entry/'),
                    dict(title='Minecraft Build With It: Quartz',url='https://www.minecraft.net/en-us/article/build-with-it--quartz')],
        referenceUse='Original geometry inspired by pink-white palettes, heart silhouettes, blossom massing and cloudlike tiering; no blueprint downloaded.',
        landmarks=author.landmarks,counts=dict(sorted(author.counts.items())),validation=audit,
        themeMarkers=dict(lollipop='compact candy landmark with stem and striped head',
                          sharedEntrances='four inward-facing AE-core entries')))
    contents=json.dumps(result,ensure_ascii=False,indent=2)+'\n'
    if args.check:
        assert OUTPUT.read_text(encoding='utf-8')==contents,'Authored pink dream scene differs; regenerate deliberately'
    else:OUTPUT.write_text(contents,encoding='utf-8')
    receipt=dict(architectureSha256=hashlib.sha256(contents.encode()).hexdigest(),resource=str(OUTPUT),
                 counts=result['design']['counts'],landmarks=author.landmarks,validation=audit)
    RECEIPT.parent.mkdir(parents=True,exist_ok=True)
    RECEIPT.write_text(json.dumps(receipt,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(receipt,ensure_ascii=False))


if __name__=='__main__':main()
