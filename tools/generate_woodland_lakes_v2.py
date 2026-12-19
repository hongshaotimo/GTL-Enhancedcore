"""Build the file-scene preset from the original woodland machine reservations."""
from collections import Counter
from dataclasses import dataclass
import gzip
import hashlib
import json
from math import cos, hypot, pi, sin
from pathlib import Path
from random import Random

WORLDGEN = Path(__file__).resolve().parents[1] / 'src/main/resources/data/gtl_enhancedcore/worldgen'
PRESET = 'woodland_lakes_v2'
ISLAND = (-2500, -2500, 2499, 2499)
HUB = (-216, -216, 216, 216)
CREATIVE = 'gtceu:create_aggregation'
QUARTERS = (
    ('metallurgy', -1, -1, ('metallurgy', 'logistics')),
    ('chemistry', 1, -1, ('chemistry', 'biology')),
    ('assembly', -1, 1, ('assembly', 'computation')),
    ('space', 1, 1, ('energy', 'cosmic')),
)
# Row and wing for the principal landmarks. The other machines fill adjacent streets by tier.
LANDMARK_SITES = {
    'gtl_enhancedcore:infinity_singularity_compressor': (0, 1),
    'gtladditions:space_infinity_integrated_ore_processor': (2, 0),
    'gtladditions:fuxi_bagua_heaven_forging_furnace': (1, 1),
    'gtladditions:apocalyptic_torsion_quantum_matrix': (1, 1),
    'gtceu:a_mass_fabricator': (0, 1),
    'gtladditions:heart_of_the_universe': (2, 1),
    'gtl_enhancedcore:stellar_vortex_space_station': (0, 1),
    'gtladditions:arcanic_astrograph': (1, 1),
}
PALETTE = {
    'grass': ('grass_block', 0x627d51), 'moss': ('moss_block', 0x758c4b),
    'earth': ('coarse_dirt', 0x84714a), 'root': ('rooted_dirt', 0x877456),
    'mud': ('packed_mud', 0xb29e74), 'sand': ('smooth_sandstone', 0xcebc87),
    'clay': ('terracotta', 0x8b715b), 'stone': ('stone_bricks', 0x8d9090),
    'cobble': ('mossy_cobblestone', 0x81875f), 'rock': ('tuff', 0x626c60),
    'paving': ('polished_andesite', 0xa8aea7), 'curb': ('smooth_stone', 0xc1c5bb),
    'asphalt': ('gray_concrete', 0x515a5c), 'line': ('white_concrete', 0xdcd8c1),
    'ochre': ('yellow_terracotta', 0xc49358), 'basalt': ('deepslate_bricks', 0x626a6e),
    'black': ('polished_blackstone_bricks', 0x484d53),
    'pad': ('light_gray_concrete', 0xc3c6b8), 'quartz': ('smooth_quartz', 0xe4dece),
    'pillar': ('quartz_pillar[axis=y]', 0xd5cebb), 'cap': ('polished_andesite_slab[type=bottom]', 0xadb2aa),
    'copper': ('waxed_copper_block', 0xbc7e56), 'patina': ('waxed_oxidized_cut_copper', 0x5a9c8c),
    'prism': ('dark_prismarine', 0x3c7273), 'purple': ('purple_terracotta', 0x8d749e),
    'light': ('sea_lantern', 0xf3e6c4), 'amber': ('ochre_froglight', 0xf5c77a),
    'water': ('water', 0x4b8594), 'deck': ('spruce_planks', 0x856e4b),
    'wood': ('stripped_dark_oak_log[axis=y]', 0x5e4836), 'spruce_wood': ('spruce_log[axis=y]', 0x5d4530),
    'birch_wood': ('birch_log[axis=y]', 0xc6bfb0), 'mangrove_wood': ('mangrove_log[axis=y]', 0x625043),
    'oak_leaf': ('oak_leaves[persistent=true]', 0x415f39), 'dark_leaf': ('dark_oak_leaves[persistent=true]', 0x3c593b),
    'spruce_leaf': ('spruce_leaves[persistent=true]', 0x3d6353), 'birch_leaf': ('birch_leaves[persistent=true]', 0x708246),
    'cherry_leaf': ('cherry_leaves[persistent=true]', 0xcd899a), 'azalea': ('azalea_leaves[persistent=true]', 0x6e8a40),
    'bloom': ('flowering_azalea_leaves[persistent=true]', 0xbc9b80),
}
ACCENTS = {'metallurgy': 'copper', 'logistics': 'ochre', 'assembly': 'ochre', 'computation': 'purple',
           'chemistry': 'prism', 'biology': 'patina', 'energy': 'patina', 'cosmic': 'purple'}
TREES = {
    'oak': ('wood', 'oak_leaf', 'birch_leaf'), 'fir': ('spruce_wood', 'spruce_leaf', 'dark_leaf'),
    'birch': ('birch_wood', 'birch_leaf', 'oak_leaf'), 'cherry': ('mangrove_wood', 'cherry_leaf', 'bloom'),
    'dark': ('wood', 'dark_leaf', 'oak_leaf'),
}


def contains(outer, inner):
    x, z, max_x, max_z = inner
    return outer[0] <= x <= max_x <= outer[2] and outer[1] <= z <= max_z <= outer[3]


def overlaps(a, b):
    return a[0] <= b[2] and b[0] <= a[2] and a[1] <= b[3] and b[1] <= a[3]


def centered(x, z, rx, rz=None):
    rz = rx if rz is None else rz
    return x - rx, z - rz, x + rx, z + rz


def footprint(x, z, width, depth):
    return x, z, x + width - 1, z + depth - 1


def expanded(rect, margin):
    x, z, max_x, max_z = rect
    return x - margin, z - margin, max_x + margin, max_z + margin


@dataclass
class Row:
    z: int
    end_z: int
    side: int
    inner: int
    outer: int
    used: int = 0

    def place(self, machine):
        width, height, depth = machine['size']
        late = machine['stage'] == 'late'
        giant = late and max(width, height, depth) >= 130
        side = 41 if giant else 31 if late and max(width, depth) > 60 else 22 if late else 11
        front = 38 if giant else 32 if late else 17
        rear = 20 if late else 12
        start_x = self.inner + self.used
        court_width = width + 2 * side
        if start_x + court_width - 1 > self.outer or self.z + front + depth + rear - 1 > self.end_z:
            return None
        x = start_x if self.side > 0 else -start_x - court_width + 1
        court = footprint(x, self.z + 1, court_width, front + depth + rear - 1)
        self.used += court_width + (12 if late else 6)
        return x + side, self.z + front, court, giant


def plan_sites(machines):
    sites, streets = [], []
    for district, x_sign, z_sign, themes in QUARTERS:
        inner = [(-606, -455), (-780, -624), (-975, -796), (-1184, -996)] if z_sign < 0 else [
            (429, 595), (613, 777), (795, 979), (997, 1193)]
        outer = [(-2303, -1965), (-1946, -1608), (-1589, -1245)] if z_sign < 0 else [
            (1284, 1628), (1647, 1991), (2010, 2326)]
        near = [Row(start, end, x_sign, 155, 1183) for start, end in inner]
        far = [[Row(start, end, x_sign, lo, hi) for lo, hi in ((158, 1183), (1257, 2315))] for start, end in outer]
        local = sorted((m for m in machines if m['theme'] in themes), key=lambda m: (m['id'] not in LANDMARK_SITES,
                       m.get('placementTier', m['planningTier']), m['id'], m['slotIndex']))
        for machine in local:
            stage = machine['stage']
            if machine['id'] in LANDMARK_SITES:
                band, wing = LANDMARK_SITES[machine['id']]
                choices = [far[band][wing]]
            elif stage == 'early':
                choices = near[:2]
            elif stage == 'mid':
                choices = near[2:]
            else:
                preferred = (2, 1, 0) if z_sign < 0 else (0, 1, 2)
                if machine['planningTier'] >= 10:
                    preferred = preferred[::-1]
                choices = [far[index][wing] for index in preferred for wing in (0, 1)]
            for row in choices:
                location = row.place(machine)
                if location is not None:
                    sites.append((machine, *location, district, row.z))
                    break
            else:
                raise ValueError(f'No space in {district} {stage} for {machine["id"]}')
        for row in [*near, *(r for band in far for r in band)]:
            if row.used:
                endpoints = (0, 1220) if row.inner < 1000 else (1220, 2350)
                streets.append((row.z, *sorted(x_sign * end for end in endpoints), abs(row.z) > 1220))
    assert len(sites) == len(machines)
    return sites, sorted(streets)


class Scene:
    def __init__(self):
        self.shapes = []
        self.instances = []
        self.roads = []
        self.landmarks = []
        self.garden_bounds = []
        self.rng = Random(45000)

    def shape(self, kind, rect, bottom, top, material, **properties):
        x, z, max_x, max_z = rect
        self.shapes.append(dict(type=kind, bounds=[x, bottom, z, max_x, top, max_z], material=material, **properties))

    def box(self, rect, bottom, top, material):
        self.shape('box', rect, bottom, top, material)

    def disk(self, x, z, radius, bottom, top, material, rz=None):
        self.shape('cylinder', centered(x, z, radius, rz), bottom, top, material)

    def polygon(self, points, bottom, top, material):
        xs, zs = zip(*points)
        self.shape('polygon', (min(xs), min(zs), max(xs), max(zs)), bottom, top, material, points=points)

    def path(self, points, width, material):
        for (x, z), (end_x, end_z) in zip(points, points[1:]):
            length = hypot(end_x - x, end_z - z)
            if length == 0:
                continue
            dx, dz = -(end_z - z)*width/length, (end_x - x)*width/length
            corners = [(x,z,-1),(end_x,end_z,-1),(end_x,end_z,1),(x,z,1)]
            self.polygon([[round(px+s*dx),round(pz+s*dz)] for px,pz,s in corners],0,0,material)
        for x, z in points:
            self.disk(x, z, width, 0, 0, material)

    def lamp(self, x, z, rotation=0):
        self.instances.append(dict(template='streetlamp', x=x, y=0, z=z, rotation=rotation))

    def road(self, x, z, max_x, max_z, half_width, kind):
        self.roads.append((x, z, max_x, max_z, half_width, kind))

    def road_layers(self):
        def band(road, left, right, material, start=None, end=None):
            x, z, max_x, max_z, _, _ = road
            if x == max_x:
                rect = x + left, z if start is None else start, x + right, max_z if end is None else end
            else:
                rect = x if start is None else start, z + left, max_x if end is None else end, z + right
            self.box(rect, 0, 0, material)

        for road in self.roads:
            half = road[4]
            band(road, -half-7, half+7, 'moss')
            band(road, -half-4, half+4, 'paving')
        for road in self.roads:
            x, z, max_x, max_z, half, kind = road
            band(road, -half, half, 'asphalt')
            band(road, -half, -half, 'curb')
            band(road, half, half, 'curb')
            start, end = (z, max_z) if x == max_x else (x, max_x)
            crosses = []
            for u, v, end_u, end_v, w, _ in self.roads:
                if x == max_x and u != end_u and u-w <= x <= end_u+w and z-w <= v <= max_z+w:
                    crosses.append((v-w-7, v+w+7))
                elif x != max_x and u == end_u and v-w <= z <= end_v+w and x-w <= u <= max_x+w:
                    crosses.append((u-w-7, u+w+7))
            for offset in range(start+18, end-17, 16 if kind=='main' else 23):
                if any(a <= offset+7 and offset <= b for a, b in crosses):
                    continue
                if kind == 'main':
                    band(road,-2,-2,'ochre',offset,offset+7)
                    band(road,2,2,'ochre',offset,offset+7)
                elif kind != 'local':
                    band(road,0,0,'line',offset,offset+6)
            for offset in range(start+31, end-30, 74 if kind=='main' else 64 if kind=='ring' else 52):
                if any(a-11 <= offset <= b+11 for a,b in crosses):
                    continue
                if kind in ('main', 'ring'):
                    for verge in (-half-3, half+3):
                        for delta in (-19, 0, 19):
                            light = offset + delta
                            if not any(a <= light <= b for a, b in crosses):
                                band(road, verge, verge, 'light', light, light+1)
                if x == max_x:
                    self.lamp(x-half-4,offset,270)
                    self.lamp(x+half+4,offset,90)
                else:
                    self.lamp(offset,z-half-4)
                    if kind not in ('local','terrace'):
                        self.lamp(offset,z+half+4,180)
            if kind == 'main':
                for approach in (start+22, end-25):
                    for strip in range(approach,approach+10,3):
                        band(road,-half+3,half-3,'line',strip,strip)
        # Interrupt the curbs at actual crossings while keeping corner planting strips.
        for x,z,max_x,max_z,half,_ in self.roads:
            if x != max_x:
                continue
            for u,v,end_u,end_v,w,_ in self.roads:
                if v==end_v and u<=x<=end_u and z<=v<=max_z:
                    self.box((max(u,x-half),max(z,v-w+1),min(end_u,x+half),min(max_z,v+w-1)),0,0,'asphalt')

    def pylon(self, x, z, height, accent):
        self.disk(x,z,12,0,2,'basalt')
        self.disk(x,z,9,3,5,'stone')
        self.disk(x,z,6,6,height-9,'pillar')
        for dx,dz in ((-7,0),(7,0),(0,-7),(0,7)):
            self.box(centered(x+dx,z+dz,1),6,height-10,accent)
        for y in (9,height//2,height-14):
            self.disk(x,z,7,y,y+1,'quartz')
        self.disk(x,z,8,height-8,height-6,'quartz')
        self.disk(x,z,6,height-5,height-3,'light')
        self.disk(x,z,8,height-2,height,accent)

    def tree(self, x, z, height, species, y=0):
        wood, leaf, lighter = TREES[species]
        trunk = max(1,height//14)
        self.disk(x,z,trunk,y+1,y+height-3,wood)
        if species == 'fir':
            for rise,radius in ((height//4,height//4),(height//2,height//5),(height*7//10,height//7)):
                self.shape('cone',centered(x,z,max(2,radius)),y+rise,y+height+1,leaf if rise<height//2 else lighter)
            return
        radius = max(4,height//3)
        reach = max(2,radius*2//3)
        for i,(dx,dz) in enumerate(((1,0),(-1,0),(0,1),(0,-1),(0,0))):
            vertex_x,vertex_z = x+dx*reach,z+dz*reach
            spread = radius if i==4 else radius-1
            rise = height if i==4 else height-self.rng.randint(1,max(2,height//6))
            if i<4 and height>=25:
                for step in range(2,reach+1,3):
                    level = y + height*3//5 + (height//5)*step//reach
                    self.disk(x+dx*step,z+dz*step,max(1,trunk//2),level,level+4,wood)
            self.shape('ellipsoid',centered(vertex_x,vertex_z,spread),y+rise-max(3,height//6),y+rise+max(3,height//7),
                       lighter if i in (1,3) else leaf)
        if height>=31:
            for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
                for step in range(trunk,2*trunk+4):
                    self.box(centered(x+dx*step,z+dz*step,1),y+1,y+max(1,2*trunk+3-step),wood)
        self.disk(x,z,trunk+3,y,y,'root')

    def pavilion(self, x, z, size=11, accent='patina'):
        self.box(centered(x,z,size+1),0,0,'paving')
        for dx in (-size+2,size-2):
            for dz in (-size+2,size-2):
                self.box(centered(x+dx,z+dz,1),1,1,'basalt')
                self.box(centered(x+dx,z+dz,0),2,8,'pillar')
        self.box(centered(x,z,size),8,8,'quartz')
        self.box(centered(x,z,size-2),9,9,accent)
        self.box(centered(x,z,size-5),10,10,accent)
        self.box(centered(x,z,1),7,7,'light')

    def court(self, machine, x, z, rect, giant, street):
        width, _, depth = machine['size']
        east,south = x+width-1,z+depth-1
        west_court,_,east_court,_ = rect
        mid = x+width//2
        late = machine['stage']=='late'
        rim = 6 if late else 3
        accent = ACCENTS[machine['theme']]
        self.box(expanded((x,z,east,south),rim),0,0,'paving')
        self.box(expanded((x,z,east,south),2),0,0,accent)
        self.box((x,z,east,south),0,0,'pad')
        self.box((mid-rim-1,street+5,mid+rim+1,z-1),0,0,'paving')
        bloom = 'bloom' if machine['theme'] in ('biology','chemistry','assembly') else 'azalea'
        if not late:
            for side in (west_court+3,east_court-3):
                self.disk(side,z-8,2,0,0,'moss')
                self.box(centered(side,z-8,1),1,1,bloom)
            return

        front = z-18
        span = min(width//2+rim,52)
        self.box((mid-span,front-6,mid+span,front+7),0,0,'stone')
        self.box((mid-span,front,mid+span,front+1),0,0,accent)
        self.box((mid-6,front-7,mid+6,front+8),0,0,'paving')
        species = {'copper':'fir','ochre':'birch','prism':'dark','patina':'oak','purple':'cherry'}[accent]
        for side in (x-12,east+12):
            self.box(centered(side,front,4,5),0,0,'basalt')
            self.box(centered(side,front,2),1,2,'stone')
            top = 14 if giant else 8
            self.box(centered(side,front,1),3,top-1,'pillar')
            self.box(centered(side,front,2),top,top,'light')
            self.box(centered(side,front,3),top+1,top+1,accent)
        for side in (west_court+8,east_court-8):
            self.disk(side,z-13,6,0,0,'moss')
            for dz in (-4,0,4):
                self.box(centered(side,z-13+dz,1),1,1,bloom)
        if giant:
            for side in (x-22,east+22):
                tree_z = z+min(depth//3,35)
                self.disk(side,tree_z,10,0,0,'moss',12)
                self.tree(side,tree_z,min(24,max(16,min(depth,width)//5)),species)
                if depth>=100:
                    self.pavilion(side,z+3*depth//4,9,accent)
        if machine['id'] in LANDMARK_SITES:
            for side in (x-23,east+23):
                if accent in ('prism','patina','purple'):
                    self.pool(side,south-22,10,17)
                else:
                    for dz in (-12,0,12):
                        self.disk(side,south-22+dz,7,0,0,'mud')
                        self.disk(side,south-22+dz,5,1,2,'stone')
                        self.disk(side,south-22+dz,3,3,9,accent)
                        self.disk(side,south-22+dz,4,10,10,'amber')
        self.box((mid-5,south+3,mid+5,south+7),0,0,accent)

    def pool(self, x, z, rx, rz):
        self.disk(x,z,rx+3,-4,0,'quartz',rz+3)
        self.disk(x,z,rx,-4,-4,'prism',rz)
        self.disk(x,z,rx,-3,0,'water',rz)

    def hub(self):
        for radius,mat in ((216,'paving'),(206,'grass'),(99,'basalt'),(94,'stone'),(77,'quartz'),(74,'paving'),
                           (51,'patina'),(47,'quartz'),(21,'basalt'),(16,'quartz'),(7,'prism')):
            self.disk(0,0,radius,0,0,mat)
        for sign in (-1,1):
            lo,hi = sorted((16*sign,228*sign))
            for width,mat in ((26,'quartz'),(18,'paving'),(2,'quartz')):
                self.box((-width,lo,width,hi),0,0,mat)
                self.box((lo,-width,hi,width),0,0,mat)
            for distance in (34,69,103,136,169,200):
                for side in (-20,20):
                    self.box(centered(side,distance*sign,1),0,0,'light')
                    self.box(centered(distance*sign,side,1),0,0,'light')
            for other in (-1,1):
                x,z = 108*sign,108*other
                accent = 'patina' if sign==other else 'copper'
                self.disk(x,z,52,0,0,'mud')
                self.disk(x,z,48,0,0,'moss')
                self.pool(x+29*sign,z,10,27)
                self.pool(x,z+29*other,27,10)
                self.pylon(x,z,61,accent)
                self.tree(x-19*sign,z-21*other,28,'cherry' if sign==other else 'oak')
                self.pavilion(x-26*sign,z+17*other,8,accent)
        self.landmarks.append(dict(id='central-plaza',x=0,z=0,height=61))

    def lake(self, name, x, z, rx, rz, species, approach):
        self.garden_bounds.append(centered(x, z, round(rx*1.20)+16, round(rz*1.20)+16))
        # A common irregular shore controls the walk, banks and nested water terraces.
        outline = [self.rng.uniform(.84,1.045) for _ in range(28)]

        def ring(factor):
            return [[x+round(rx*factor*r*cos(i*pi/14)),z+round(rz*factor*r*sin(i*pi/14))] for i,r in enumerate(outline)]

        bank = {'mist-fir-lake': 'cobble', 'terraced-lake': 'sand', 'amber-bay': 'clay',
                'star-mirror-lake': 'sand'}[name]
        walk = {'mist-fir-lake': 'deck', 'terraced-lake': 'paving', 'amber-bay': 'mud',
                'star-mirror-lake': 'quartz'}[name]
        for size,mat in ((1.105,'moss'),(1.067,bank),(1.035,walk),(1.011,bank)):
            self.polygon(ring(size),0,0,mat)
        for size,bed,mat in ((.99,-3,'clay'),(.81,-5,'clay'),(.62,-8,'prism')):
            self.polygon(ring(size),bed,bed,mat)
            self.polygon(ring(size),bed+1,0,'water')
        island_x,island_z = x+rx//8,z-rz//6
        shore_side = -1 if approach<x else 1
        pier = x+shore_side*round(rx*1.18)
        route = [(approach,z-64),(approach-shore_side*54,z-64),(pier,island_z)]
        self.path(route,6,'mud')
        self.disk(island_x,island_z,48,-5,0,'rock',34)
        self.disk(island_x,island_z,38,1,1,'earth',26)
        self.disk(island_x,island_z,33,2,2,'moss',22)
        self.tree(island_x,island_z,53,species,2)
        left,right = sorted((pier,island_x+shore_side*25))
        self.box((left,island_z-5,right,island_z+5),0,0,'deck')
        for dz in (-6,6):
            self.box((left,island_z+dz,right,island_z+dz),0,0,'stone')
            for step in range(left+8,right,17):
                self.box(centered(step,island_z+dz,0),1,2,'pillar')
                self.box(centered(step,island_z+dz,0),3,3,'amber')
        for step in range(left+20,right-14,38):
            for dz in (-4,4):
                self.disk(step,island_z+dz,1,-8,-1,'stone')
        for level,start,end in ((1,44,36),(2,36,25)):
            a,b = sorted((island_x+shore_side*start,island_x+shore_side*end))
            self.box((a,island_z-5,b,island_z+5),level,level,'deck')
        self.lamp(pier,island_z-12)
        for side in (-1,1):
            view_x,view_z = x+side*(rx//2),z-side*(rz+22)
            self.path([(view_x,view_z),(view_x+side*18,z-side*(rz-13))],4,'mud')
            self.pavilion(view_x,view_z,12,'patina' if side>0 else 'copper')
        for delta in (-1, 1):
            bank_x = x + delta * (rx * 3 // 4)
            bank_z = z - delta * (rz // 2)
            self.disk(bank_x, bank_z, 20, -5, 0, 'rock', 11)
            self.disk(bank_x, bank_z, 17, 1, 1, 'moss', 8)
            self.tree(bank_x, bank_z, 19 if delta > 0 else 23, species, 1)
        for _ in range(120):
            angle = self.rng.random()*2*pi
            spread = self.rng.uniform(1.12,1.19)
            sx,sz=x+round(rx*spread*cos(angle)),z+round(rz*spread*sin(angle))
            if abs(sz-island_z)<25:
                continue
            if self.rng.random()<.42:
                self.tree(sx,sz,self.rng.randint(10,19),species)
            else:
                self.disk(sx,sz,self.rng.randint(2,5),1,1,self.rng.choice(('bloom','azalea')))
        self.landmarks.append(dict(id=name,x=x,z=z,radius=[rx,rz],tree=[island_x,island_z]))

    def forest(self, x, z, rx, rz, species, giants=()):
        self.garden_bounds.append(centered(x, z, rx+22, rz+22))
        self.disk(x,z,rx,0,0,'moss',rz)
        self.path([(x-rx+8,z+rz//6),(x-rx//3,z+7),(x+rx//4,z-rz//8),(x+rx-6,z+rz//7)],4,'mud')
        for gx,gz in giants:
            self.tree(gx,gz,54,species)
        for dx in range(-rx+9,rx,21):
            for dz in range(-rz+9,rz,23):
                cx,cz=x+dx+self.rng.randrange(-7,8),z+dz+self.rng.randrange(-7,8)
                if ((cx-x)/rx)**2+((cz-z)/rz)**2>1 or abs(cz-z)<rz//4:
                    continue
                if any(hypot(cx-gx,cz-gz)<38 for gx,gz in giants):
                    continue
                if self.rng.random()<.74:
                    self.tree(cx,cz,self.rng.randint(9,24),species if self.rng.random()<.76 else 'birch')
                else:
                    self.disk(cx,cz,4,1,1,self.rng.choice(('azalea','bloom')))

    def woodland_walk(self, x, z, start_x, style):
        species, accent = style
        direction = 1 if start_x < x else -1
        self.garden_bounds.append(centered(x,z,180,135))
        self.garden_bounds.append((min(start_x,x),z-14,max(start_x,x),z+55))
        self.disk(x,z,125,0,0,'moss',93)
        self.disk(x,z,105,0,0,'earth',73)
        self.disk(x,z,83,0,0,'moss',54)
        path = [(start_x,z+8),(x-130*direction,z+33),(x-70*direction,z+22),(x-26*direction,z),(x+88*direction,z)]
        self.path(path,6,'mud')
        # A broad gateway frames the trail while retaining a tall, walkable opening.
        gate_x = x-54*direction
        for pole_z in (z-19,z+19):
            self.pylon(gate_x,pole_z,34,accent)
        self.box((gate_x-3,z-19,gate_x+3,z+19),23,24,'quartz')
        self.box((gate_x-2,z-18,gate_x+2,z+18),25,26,accent)
        for step in range(-16,17,8):
            self.box(centered(gate_x,z+step,1),22,22,'light')
        for sign in (-1,1):
            hill_x,hill_z = x+sign*66,z+sign*67
            for height in range(1,9):
                self.disk(hill_x,hill_z,42-3*height,height,height,'rock' if height<4 else 'moss',27-2*height)
            self.tree(hill_x,hill_z,44 if sign>0 else 39,species,8)
        self.pavilion(x+94*direction,z,13,accent)

    def woodland_cover(self, occupied):
        def road_bounds(road):
            x,z,max_x,max_z,half,_ = road
            return expanded((x,z,max_x,max_z),half+10)

        occupied = [*occupied, *map(road_bounds,self.roads), *self.garden_bounds]
        random = Random(91036)
        for step_x in range(-2434,2435,41):
            for step_z in range(-2434,2435,43):
                x,z = step_x+random.randint(-14,14),step_z+random.randint(-14,14)
                density = (sin(x*.0061+sin(z*.0023)) + cos(z*.0071+cos(x*.0029))
                           + .42*sin((x-z)*.018) + .26*cos((x+z)*.014))
                if density < -.31 or any(overlaps(centered(x,z,22),rect) for rect in occupied):
                    continue
                radius = random.randint(14,24)
                if not any(overlaps(centered(x,z,radius),rect) for rect in occupied):
                    self.disk(x,z,radius,0,0,'moss',random.randint(10,radius))
                if random.random()<.80:
                    main_species = ('fir' if x<0 else 'birch') if z<0 else ('oak' if x<0 else 'dark')
                    species = main_species if random.random()<.76 else ('cherry' if z>0 else 'oak')
                    self.tree(x,z,random.randint(11,26),species)
                else:
                    for dx,dz in ((-5,-4),(5,5),(0,-7)):
                        self.disk(x+dx,z+dz,random.randint(2,5),1,1,random.choice(('azalea','bloom')))

    def architecture(self):
        lamp = [
            ([-1,1,-1,1,1,1],'stone'),([0,2,0,0,9,0],'black'),
            ([-1,2,0,1,3,0],'prism'),([-1,9,0,1,9,5],'black'),
            ([-1,8,4,1,8,5],'amber'),([-1,10,3,1,10,6],'cap'),
        ]
        return {'schemaVersion':1,'physicalSigns':False,'authoritativeSurface':True,
                'scene':{'palette':{key:'minecraft:'+block for key,(block,_) in PALETTE.items()},
                         'previewColors':{key:color for key,(_,color) in PALETTE.items()},
                         'templates':{'streetlamp':[dict(type='box',bounds=b,material=m) for b,m in lamp]},
                         'instances':self.instances,'shapes':self.shapes}}


def build():
    original = json.loads((WORLDGEN/'planned_campus_machines.json').read_bytes())
    old_plan = json.loads(gzip.decompress((WORLDGEN/'campus_woodland_layout.json.gz').read_bytes()))['plan']
    reservations = {m['id']:m for m in original['reservations'] if m['id']!=CREATIVE}
    machines = [dict(reservations[p['id']],slotIndex=p['slotIndex']) for p in old_plan['plots'] if p['id']!=CREATIVE]
    sites, roads = plan_sites(machines)
    scene = Scene()
    for side in (-1,1):
        near,far=sorted((side*213,side*2490))
        scene.road(0,near,0,far,18,'main')
        scene.road(near,0,far,0,18,'main')
        for radius in (1220,2350):
            scene.road(radius*side,-radius,radius*side,radius,13,'ring')
            scene.road(-radius,radius*side,radius,radius*side,13,'ring')
    for z,start,end,outer in roads:
        scene.road(start,z,end,z,10 if outer else 7,'terrace' if outer else 'local')
    for x in (-321,321):
        scene.road(x,-419,x,-227,7,'local')
        scene.road(x,227,x,280,7,'local')
    scene.road(-321,-419,321,-419,7,'local')
    scene.road(-342,-227,342,-227,7,'local')
    scene.road(-342,227,342,227,7,'local')
    scene.road_layers()
    scene.hub()
    for district, sx, sz, _ in QUARTERS:
        accent = {'metallurgy': 'copper', 'chemistry': 'prism', 'assembly': 'ochre', 'space': 'patina'}[district]
        for x in (1260*sx, 1320*sx):
            scene.pylon(x, 1150*sz, 33, accent)
        a,b = sorted((1242*sx, 1335*sx))
        scene.box((a,1150*sz-5,b,1150*sz+5),0,0,'paving')
        scene.pavilion(1351*sx,1150*sz,10,accent)

    halls,shared = [],[]
    for index,(cx,cz) in enumerate(((-321,-339),(321,-339),(-321,333),(321,333)),1):
        rect = centered(cx,cz,77,62)
        x,z,max_x,max_z = rect
        scene.box(expanded(rect,4),0,0,'basalt')
        scene.box(rect,0,0,'stone')
        pad=(x+11,z+16,max_x-11,max_z-11)
        scene.box(pad,0,0,'pad')
        scene.box((cx-7,z-11,cx+7,z+18),0,0,'paving')
        for px in (x+4,max_x-4):
            for pz in (z+9,max_z-8):
                scene.lamp(px,pz)
        halls.append(dict(id=f'shared-{index}',department='precision',stage='early',x=x,z=z,width=max_x-x+1,
                          depth=max_z-z+1,clearHeight=20,variant=0,outdoor=True,shared=True,productionBounds=pad))
        shared.append(rect)
    plots,footprints,courts = [],[],[]
    for machine,x,z,court,giant,district,street in sites:
        dx,dy,dz = machine['groundOffset']
        width,_,depth = machine['size']
        plots.append(dict(id=machine['id'],stage=machine['stage'],x=x,z=z,slotIndex=machine['slotIndex'],
                          controller=[x+dx,1+dy,z+dz],district=district,forecourt=[x+width//2,z-3],courtBounds=court))
        footprints.append(footprint(x,z,width,depth))
        courts.append(court)
        scene.court(machine,x,z,court,giant,street)
    lakes=(('mist-fir-lake',-1775,-686,278,242,'fir',-1220),('terraced-lake',1777,-711,301,249,'birch',1220),
           ('amber-bay',-1760,714,308,228,'oak',-1220),('star-mirror-lake',1795,718,296,249,'cherry',1220))
    for lake in lakes:
        scene.lake(*lake)
    for grove in ((-1770,-277,280,84,'fir',[(-1760,-303)]),(1815,-317,305,77,'birch',[(1809,-342)]),
                  (-1787,295,300,93,'dark',[(-1885,319),(-1695,268)]),(1764,311,324,87,'cherry',[(1775,284)]),
                  (778,-331,250,78,'oak',[(793,-348)]),(-765,-329,273,74,'fir',[(-776,-318)]),
                  (777,297,262,79,'cherry',[(774,282)]),(-765,295,269,77,'birch',[(-775,313)])):
        scene.forest(*grove)
    for side in (-1,1):
        for z in (-2424,2424):
            for x in (545,1120,1880):
                scene.forest(side*x,z,188,31,'fir' if z<0 else 'dark')
        for z in (-1980,-1490,-1005,-438,438,1005,1490,1980):
            scene.forest(side*2422,z,29,112,'fir' if z<0 else 'dark')
    for walk in ((-1950,-1680,-2350,('fir','copper')),(1830,-1680,2350,('birch','prism')),
                 (-1920,1790,-2350,('oak','ochre')),(2070,1084,2350,('cherry','patina'))):
        scene.woodland_walk(*walk)
    scene.woodland_cover([*map(lambda bounds:expanded(bounds,9),courts),*shared,expanded(HUB,14)])
    low,_,high,_ = ISLAND
    for y,inset,material in ((-8,1,'black'),(-4,2,'rock'),(-1,3,'stone')):
        for rect in ((low,low,low+inset,high),(high-inset,low,high,high),(low,low,high,low+inset),(low,high-inset,high,high)):
            scene.box(rect,y,y,material)

    assert len(plots)==len({(p['id'],p['slotIndex']) for p in plots})
    assert Counter(p['id'] for p in plots)=={key:value['copies'] for key,value in reservations.items()}
    assert all(contains(ISLAND,p) for p in courts)
    assert all(not overlaps(a,b) for i,a in enumerate(courts) for b in courts[i+1:]+shared+[HUB])
    for shape in scene.shapes:
        x,bottom,z,max_x,top,max_z = shape['bounds']
        rect = x,z,max_x,max_z
        assert contains(ISLAND,rect),shape
        if top>0 or shape['material']=='water':
            assert all(not overlaps(rect,plot) for plot in footprints),shape
    for lamp in scene.instances:
        assert all(not overlaps(centered(lamp['x'],lamp['z'],6),plot) for plot in footprints),lamp
    for p,rect in zip(plots,footprints):
        x,y,z=p['controller']
        assert contains(rect,(x,z,x,z)) and 1<=y<=reservations[p['id']]['size'][1]
        assert not any(overlaps(centered(*p['forecourt'],2),plot) for plot in footprints)

    shared_ids=original['effectiveSharedIds']
    catalog={'schemaVersion':3,'machines':[m for m in original['machines'] if m['id'] in reservations or m['id'] in shared_ids],
             'reservations':list(reservations.values()),'effectiveSharedIds':shared_ids}
    catalog_text=json.dumps(catalog,ensure_ascii=False,indent=2)+'\n'
    layout={'schemaVersion':1,'catalogSha256':hashlib.sha256(catalog_text.encode()).hexdigest(),'bounds':ISLAND,'aeBounds':HUB,
            'halls':halls,'plots':plots,'maxStructureHeight':max(m['size'][1] for m in machines),'landmarks':scene.landmarks}
    return catalog_text,layout,scene.architecture()


def encode(value, depth=0):
    if isinstance(value,dict):
        return '{\n'+',\n'.join('  '*(depth+1)+json.dumps(k)+': '+encode(v,depth+1) for k,v in value.items())+'\n'+'  '*depth+'}'
    if isinstance(value,list) and value and isinstance(value[0],dict):
        return '[\n'+',\n'.join('  '*(depth+1)+json.dumps(row,separators=(',',':')) for row in value)+'\n'+'  '*depth+']'
    return json.dumps(value,separators=(',',':'))


def main():
    catalog,layout,architecture=build()
    (WORLDGEN/f'{PRESET}_machines.json').write_text(catalog,encoding='utf-8',newline='\n')
    for role,data in (('layout',layout),('architecture',architecture)):
        (WORLDGEN/f'{PRESET}_{role}.json').write_text(encode(data)+'\n',encoding='utf-8',newline='\n')
    print(f'{len(layout["plots"])} machine sites, {len(architecture["scene"]["shapes"])} landscape shapes')


if __name__=='__main__':
    main()
