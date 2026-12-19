"""The Stone & Timber park's detailed landscape. Published machine surveys are read-only."""
from collections import defaultdict
from math import atan2, cos, exp, hypot, pi, sin
from random import Random
from typing import NamedTuple
import json

from generate_woodland_lakes_v2_rebuilt import (
    PRESET as PUBLISHED, ISLAND, WORLDGEN, Exclusions, Park, centered, circle, contains,
    encode, expanded, footprint, stretch,
)

PRESET = 'woodland_lakes_v2_refined'
TOWNS = ('setts', 'stone', 'block', 'flint')
PALETTE = {
    'flint': ('stone', 0x81827e),
    'brick': ('mud_bricks', 0x907158), 'stipple': ('coarse_dirt', 0x795f44),
    'slate': ('polished_deepslate', 0x575957), 'light_stone': ('calcite', 0xdcd6c7),
    'olive_stone': ('prismarine', 0x678e84), 'river_stone': ('dripstone_block', 0x89715c),
    'algae': ('dark_prismarine', 0x3b6260), 'copper': ('waxed_weathered_cut_copper', 0x68a491),
    'bronze_cap': ('waxed_exposed_cut_copper', 0xa8785d),
    'chain': ('chain[axis=y]', 0x42464c), 'slats': ('dark_oak_slab[type=bottom]', 0x493224),
    'lamp_upright': ('lantern', 0xe2ac56),
}


class Street(NamedTuple):
    vertical: bool
    start: int
    end: int
    center: int
    radius: int
    kind: str

    def xy(self, along, across=0):
        return (self.center+across, along) if self.vertical else (along, self.center+across)

    def rect(self, start, end, left, right):
        return stretch(self.xy(start, left), self.xy(end, right))


class Site(NamedTuple):
    plot: dict
    work: tuple
    clearance: tuple
    large: bool
    street: Street

    @property
    def front(self):
        return self.plot['forecourt'][0]


def bevel(rect, size):
    x,z,u,v=rect
    c=min(size,(u-x)//3,(v-z)//3)
    return ((x+c,z),(u-c,z),(u,z+c),(u,v-c),(u-c,v),(x+c,v),(x,v-c),(x,z+c))


def taper(scene, a, b, r, s, material):
    x,y,z=(min(i-r,j-s) for i,j in zip(a,b))
    u,v,w=(max(i+r,j+s) for i,j in zip(a,b))
    scene.shape('taper',(x,z,u,w),max(1,y),v,material,endpoints=((*a,r),(*b,s)))


def crown(scene, pos, rx, ry, rz, material, *, inner=0):
    x, y, z = pos
    properties = {'inner': inner} if inner else {}
    scene.shape('ellipsoid', centered(x, z, rx, rz), y - ry, y + ry, material, **properties)


def foliage_mass(scene, p, bearing, width, depth, height, palette, rng):
    """Soft, overlapping lobes along the grain of a bough, with ragged tips and a shaded underside."""
    x, y, z = p
    main, shade, light = palette
    dx, dz = cos(bearing), sin(bearing)

    # Thin shells give the foliage volume while allowing light through to the lower boughs.
    def lobe(forward, sideways, up, wx, wy, wz, material, shell=1):
        px = x + round(width * (dx * forward - dz * sideways))
        pz = z + round(width * (dz * forward + dx * sideways))
        crown(scene, (px, y + round(height * up), pz), round(width * wx),
              max(2, round(height * wy)), round(depth * wz), material, inner=shell)

    lobe(-.11, -.10, -.10, .81, .66, .68, main)
    for i, (u, v, h) in enumerate(((-.62, -.29, .19), (-.42, .48, .28), (.03, -.58, -.15),
                                    (.39, .44, -.17), (.66, -.12, .09), (.13, .27, .56))):
        lobe(u + rng.uniform(-.12, .12), v + rng.uniform(-.10, .10), h + rng.uniform(-.24, .18),
             rng.uniform(.39, .56), rng.uniform(.45, .78), rng.uniform(.37, .56),
             light if i == 5 else shade if i == 3 else main)
    for u, v, h in ((.68, .31, -.30), (.38, -.55, -.47), (-.37, .55, -.41)):
        lobe(u + rng.uniform(-.13, .13), v + rng.uniform(-.16, .16), h,
             rng.uniform(.20, .35), rng.uniform(.26, .41), rng.uniform(.19, .32), main, shell=0)


def ancient_tree(scene, h, spread, kind, seed):
    """An asymmetrical timber skeleton with branch-specific foliage, not an enlarged sapling."""
    rng=Random(seed)
    bark,grain,main,shade,light={
        'fir':('spruce','blackwood','fir_leaf','dark_leaf','fir_leaf'),
        'birch':('birch','bark','birch_leaf','oak_leaf','birch_leaf'),
        'dark':('blackwood','spruce','dark_leaf','oak_leaf','birch_leaf'),
        'oak':('bark','blackwood','oak_leaf','dark_leaf','birch_leaf'),
    }[kind]
    phase=rng.uniform(0,2*pi)
    drift=rng.choice((-1,1))
    trunk=[(0,5,0),(drift*4,round(h*.15),-5),(-drift*4,round(h*.36),4),
           (drift*6,round(h*.61),11),(drift*17,round(h*.81),3),(drift*12,h-10,-7)]
    r0=20 if kind=='dark' else 17 if kind=='oak' else 15
    for a,b,r,s in zip(trunk,trunk[1:],(r0,12,10,7,4),(12,10,7,4,1)):
        taper(scene,a,b,r,s,bark)
    # Exposed flutes wrap around the flared trunk; the buttresses curve down to the shore.
    for i in range(9):
        a=phase+i*2*pi/9+rng.uniform(-.17,.17)
        root=rng.randint(32,46)
        c,d=cos(a),sin(a)
        base=(round(r0*.62*c),rng.randint(17,34),round(r0*.62*d))
        knee=(round(root*.60*c),rng.randint(6,12),round(root*.60*d))
        tip=(round(root*cos(a+.16)),2,round(root*sin(a+.16)))
        taper(scene,base,knee,rng.randint(7,10),rng.randint(4,6),grain if i%4==1 else bark)
        taper(scene,knee,tip,5,rng.randint(1,3),bark)
        taper(scene,(round((r0-2)*c),8,round((r0-2)*d)),
              (trunk[1][0]+round(10*c),trunk[1][1]+rng.randint(2,9),trunk[1][2]+round(10*d)),3,1,grain)

    rings = ((.30, .36, .43, .49, .53, .58, .64, .69, .74, .79, .84) if kind == 'fir'
             else (.33, .40, .45, .51, .55, .60, .65, .70, .75, .79, .84))
    leaves = (main, shade, light)
    for i, fraction in enumerate(rings):
        angle = phase + i * 2.399963 + rng.uniform(-.25, .25)
        y = round(h * fraction)
        lo, hi = next((u, v) for u, v in zip(trunk, trunk[1:]) if u[1] <= y <= v[1])
        t = (y - lo[1]) / (hi[1] - lo[1])
        x, z = (round(lo[j] + (hi[j] - lo[j]) * t) for j in (0, 2))
        profile = 1.20 - .97 * fraction if kind == 'fir' else 1.03 - .44 * fraction
        reach = spread * profile * rng.uniform(.84, 1.13)
        if kind == 'birch' and i % 3 == 0:
            reach *= 1.10
        rise = round(h * rng.uniform(.08, .16))

        def tip(distance, bearing, yy):
            return (x + round(distance * cos(bearing)), yy, z + round(distance * sin(bearing)))

        fork = tip(reach * .34, angle + .19, y + rise // 2)
        arm = tip(reach * .72, angle - .08, y + rise - 5)
        thickness = max(4, round(14 - 11 * fraction))
        taper(scene, (x, y, z), fork, thickness, thickness - 2, bark)
        taper(scene, fork, arm, thickness - 2, 3, bark)
        # A lower branch has room to show through. Higher, shorter branches join into the canopy.
        for j, turn in enumerate((-.42, .16, .55)):
            bearing = angle + turn
            distance = reach * rng.uniform(.77, 1.14)
            end = tip(distance, bearing, min(h - 12, y + rise + rng.randint(7, 26)))
            start = fork if j == 0 else arm
            half = tuple(round(a + (b - a) * .55) for a, b in zip(start, end))
            twig = tip(distance * .66, bearing + rng.choice((-.23, .20)), min(h - 15, half[1] + rng.randint(7, 13)))
            taper(scene, start, half, 3 if j else 4, 2, bark)
            taper(scene, half, end, 2, 1, bark)
            taper(scene, half, twig, 2, 1, grain if kind == 'birch' else bark)
            breadth = rng.randint(24, 30) if kind == 'fir' else rng.randint(28, 38)
            if fraction < .42:
                breadth -= 6
            bed = round(breadth * rng.uniform(.72, .94))
            height = rng.randint(7, 11) if kind == 'fir' else rng.randint(9, 13)
            foliage_mass(scene, (end[0], end[1] + 3, end[2]), bearing, breadth, bed, height, leaves, rng)
            if j == 1 or (.46 <= fraction <= .74 and j == 0):
                foliage_mass(scene, (twig[0], twig[1] + 2, twig[2]), bearing - .21,
                             round(breadth * .74), round(bed * .80), height - 2, leaves, rng)

    # Offset upper shoots fill in the crown around the leader, with the overall top fixed to scale.
    tx, _, tz = trunk[-1]
    for i in range(5):
        angle = phase + i * 2.399963
        radius = (20 if kind == 'fir' else 37) - i * 3
        end = (tx + round(radius * cos(angle)), h - 35 + 4 * i, tz + round(radius * sin(angle)))
        taper(scene, (trunk[-2][0], h - 60, trunk[-2][2]), end, 4, 1, bark)
        foliage_mass(scene, end, angle, 22 if kind == 'fir' else 27, 18 if kind == 'fir' else 23,
                     10 + i % 3, leaves, rng)
    crown(scene, (tx, h - 8, tz), 15, 8, 13, main, inner=1)
    # Cap the few upper boughs at the declared usable height, including their foliage.
    for shape in scene.shapes:
        shape['bounds'][4]=min(h,shape['bounds'][4])


class RefinedPark(Park):
    def __init__(self):
        super().__init__()
        self.crossings=defaultdict(set)
        self.junctions=defaultdict(set)
        self.operation=Exclusions()
        self.pathbeds=Exclusions()
        self.pavement=Exclusions()
        self.lights=Exclusions()
        self.gardens=Exclusions()
        self.site_entries=Exclusions()
        self.lit_paths=[]
        self.grove_monuments=[]

    def architecture(self):
        data=super().architecture()
        data['scene']['palette'].update({k:'minecraft:'+v[0] for k,v in PALETTE.items()})
        data['scene']['previewColors'].update({k:v[1] for k,v in PALETTE.items()})
        return data

    def grow_templates(self):
        super().grow_templates()
        # The near-courtyard groves use ordinary trees; only relocated landmark trees use the giant templates.
        for key in [k for k in self.templates if '-giant-' in k]:
            del self.templates[key]
            del self.extents[key]
        def lanterns(post, style):
            tall={'avenue':11,'street':8,'trail':5,'quay':3}[style]
            post.box(centered(0,0,0),1,1,'stone')
            if style=='quay':
                post.box(centered(0,0,0),2,2,'floor_light')
                post.box((0,0,0,0),3,3,'bronze_cap')
                return
            post.box(centered(0,0,0),2,tall-1,'slate' if style=='avenue' else 'beam')
            post.box(centered(0,0,0),tall,tall,'copper')
            for arm in ((-2,2) if style=='avenue' else (2,) if style=='street' else (1,)):
                lo,hi=sorted((0,arm))
                post.box((lo,0,hi,0),tall-1,tall-1,'bronze_cap' if style=='avenue' else 'beam')
                if style!='trail':
                    post.box((arm,0,arm,0),tall-2,tall-2,'chain')
                post.box((arm,0,arm,0),tall-(2 if style=='trail' else 3),tall-(2 if style=='trail' else 3),'lamp')
                post.box((arm,0,arm,0),tall,tall,'slats')
            if style=='avenue':
                post.box(centered(0,0,0),3,3,'bronze_cap')
                post.box(centered(0,0,0),tall+1,tall+1,'copper')
        for style in ('avenue','street','trail','quay'):
            self.template(style+'-light',lambda post:lanterns(post,style))
        self.monuments={
            'mist-fir': (300,120,'fir',37), 'silver-birch': (240,110,'birch',59),
            'amber-oak': (280,134,'dark',161), 'star-oak': (285,134,'oak',263),
            'deep-wood-oak': (315,140,'oak',106), 'sentinel-fir': (315,123,'fir',81),
            'copper-oak': (315,135,'dark',171),
        }
        for name,(height,span,kind,seed) in self.monuments.items():
            self.template(name,lambda scene:ancient_tree(scene,height,span,kind,seed))

    def plant(self, x, z, kind, size='stand', y=0, placed=False):
        super().plant(x,z,kind,'stand' if size=='giant' else size,y,placed)

    def lamp(self, x, z, rotation=0):
        self.place_light(x,z,'trail',rotation,near_path=True)

    def place_light(self, x, z, kind, rotation, near_path=False):
        body=centered(x,z,2 if kind in ('avenue','street') else 1 if kind=='trail' else 0)
        if (not contains(ISLAND,body) or self.operation.hits(body) or self.envelopes.hits(body)
                or self.lanes.hits(body) or self.lights.hits(centered(x,z,7))
                or self.gardens.hits(body) or self.site_entries.hits(body)
                or (not near_path and self.pathbeds.hits(body))):
            return
        self.lights.add(body)
        self.setbacks.add(centered(x,z,3))
        self.instance(kind+'-light',x,z,rotation=rotation)

    def walk(self, points, width=3, center='mud', edge='setts', reserve=True):
        points=tuple(dict.fromkeys(points)) if len(points)==2 else tuple(p for i,p in enumerate(points) if i==0 or p!=points[i-1])
        for a,b in zip(points,points[1:]):
            count=max(1,round(hypot(b[0]-a[0],b[1]-a[1])/11))
            nodes=[tuple(round((u*(count-i)+v*i)/count) for u,v in zip(a,b)) for i in range(count+1)]
            for s,t in zip(nodes,nodes[1:]):
                self.pathbeds.add(stretch(s,t,width+1))
        super().walk(points,width,center,edge,reserve)

    def approach(self, points, width=4, public=True):
        """Start on the sidewalk, widen its landing, then feather stone into the trail."""
        x,z=points[0]
        a,b=points[1]
        length=hypot(a-x,b-z)
        dx,dz=(a-x)/length,(b-z)/length
        def at(along, across):
            return (round(x+dx*along-dz*across),round(z+dz*along+dx*across))
        self.walk(points,width,'mud','brick')
        self.prism([at(p,w) for p,w in ((0,-width-3),(7,-width-3),(16,-width),(20,-width+1),
                                        (20,width-1),(16,width),(7,width+3),(0,width+3))],0,0,'setts')
        self.prism([at(p,w) for p,w in ((0,-width-1),(6,-width-1),(15,-width+2),(15,width-2),
                                       (6,width+1),(0,width+1))],0,0,'block')
        # A broken set of stepping stones carries the edge texture out into the packed-earth path.
        for p,w,rx,rz,mat in ((15,-2,2,1,'tuff'),(19,1,2,1,'tuff'),(23,-2,1,1,'block'),
                              (24,3,2,1,'brick'),(28,0,2,1,'brick'),(10,-width-2,2,1,'brick')):
            self.disk(*at(p,w),rx,0,0,mat,rz)
        if public: self.lit_paths.append((points,width))

    def roads_at_grade(self):
        self.streets=[Street(x==u,z if x==u else x,v if x==u else u,x if x==u else z,r,kind)
                      for x,z,u,v,r,kind in self.roads]
        joins=[]
        for h in (s for s in self.streets if not s.vertical):
            for v in (s for s in self.streets if s.vertical):
                if h.start<=v.center<=h.end and v.start<=h.center<=v.end:
                    joins.append((h,v))
                    self.junctions[h].add((v.center,v.radius))
                    self.junctions[v].add((h.center,h.radius))
        for s in self.streets:
            self.setbacks.add(s.rect(s.start-2,s.end+2,-s.radius-14,s.radius+14))
            for along,w in sorted(self.junctions[s]):
                for sign in (-1,1):
                    p=along+sign*(w+18)
                    if s.start+6<=p<=s.end-6 and all(abs(p-c)>r+13 for c,r in self.junctions[s]):
                        self.crossings[s].add(p)
        # Nested union: each complete outline is sampled before the next one, so neither curb nor
        # gutter from any leg can survive in the carriageway belonging to another leg.
        for extra,material in ((8,'stone'),(7,'block'),(3,'setts'),(2,'curb'),(1,'dark'),(0,'road')):
            for s in self.streets:
                r=s.radius+extra
                rect=s.rect(s.start,s.end,-r,r)
                self.box(rect,0,0,material)
                if extra==8: self.pavement.add(rect)
                if extra==0: self.lanes.add(rect)
            for h,v in joins:
                x,z=v.center,h.center
                rx,rz=v.radius+extra,h.radius+extra
                # Match the outside curve of L bends as well as the inside chamfers of T and four-way joins.
                for sx in (-1,1):
                    for sz in (-1,1):
                        arms=(h.start<x if sx<0 else h.end>x,v.start<z if sz<0 else v.end>z)
                        if all(arms):
                            points=((rx,rz),(rx+7,rz),(rx,rz+7))
                        elif not any(arms):
                            points=((0,0),(rx,0),(rx,rz-4),(rx-4,rz),(0,rz))
                        else:
                            continue
                        p=[(x+sx*u,z+sz*w) for u,w in points]
                        self.prism(p,0,0,material)
                        xx,zz=zip(*p)
                        if extra==8: self.pavement.add((min(xx),min(zz),max(xx),max(zz)))
                        if extra==0: self.lanes.add((min(xx),min(zz),max(xx),max(zz)))

    def street(self, vertical, center, along):
        return next(s for s in self.streets if s.vertical==vertical and s.center==center and s.start<=along<=s.end)

    def street_details(self):
        for s in self.streets:
            r=s.radius
            crossings=sorted(self.crossings[s])
            for p in range((s.start//25+1)*25,s.end-8,25):
                if all(abs(p-j)>w+15 for j,w in self.junctions[s]) and all(abs(p-c)>11 for c in crossings):
                    self.box(s.rect(p,p+6,0,0),0,0,'sandstone' if s.kind=='arterial' else 'line')
            for p in crossings:
                # Ground-level curb cuts with aligned landing pads, tactile strips, and a subdued zebra.
                for sign in (-1,1):
                    a,b=sorted((sign*(r+1),sign*(r+8)))
                    self.box(s.rect(p-4,p+4,a,b),0,0,'setts')
                    self.box(s.rect(p-3,p+3,sign*(r+2),sign*(r+2)),0,0,'carved')
                    self.box(s.rect(p-3,p+3,sign*(r+1),sign*(r+1)),0,0,'road')
                    for d in (-4,4):
                        self.box(s.rect(p+d,p+d,a+1,b),0,0,'block')
                for i in range(-r+1,r-1,3):
                    self.box(s.rect(p-3,p+3,i,i+1),0,0,'line')
                for sign in (-1,1):
                    x,z=s.xy(p+sign*8,sign*(r+7))
                    self.place_light(x,z,'quay',0)
            spacing=26 if s.kind=='arterial' else 32 if s.kind=='ring' else 34
            for i,p in enumerate(range(s.start+15,s.end-12,spacing)):
                if any(abs(p-j)<=w+23 for j,w in self.junctions[s]) or any(abs(p-c)<12 for c in crossings):
                    continue
                sign=1 if i%2 else -1
                x,z=s.xy(p,sign*(r+9))
                rotation=0 if s.vertical and sign<0 else 180 if s.vertical else 90 if sign<0 else 270
                self.place_light(x,z,'avenue' if s.kind=='arterial' else 'street',rotation)
        for points,w in self.lit_paths:
            phase=17
            for (x,z),(u,v) in zip(points,points[1:]):
                length=hypot(u-x,v-z)
                while phase<length:
                    sign=1 if int(x+z+phase)%3 else -1
                    t=phase/length
                    px=round(x+(u-x)*t-sign*(v-z)/length*(w+4))
                    pz=round(z+(v-z)*t+sign*(u-x)/length*(w+4))
                    toward=round(atan2(z-pz,x-px)/(pi/2))*90%360
                    self.place_light(px,pz,'trail',toward)
                    phase+=31
                phase-=length

    def clear_for_garden(self, rect):
        return (contains(ISLAND,rect) and not self.operation.hits(rect) and not self.envelopes.hits(rect)
                and not self.pavement.hits(rect) and not self.pathbeds.hits(rect)
                and not self.gardens.hits(rect) and not self.lights.hits(rect))

    def garden_pocket(self, x, z, rx, rz, seed, tree=None):
        rect=centered(x,z,rx+2,rz+2)
        if not self.clear_for_garden(rect): return
        rng=Random(seed)
        self.gardens.add(rect)
        self.setbacks.add(rect)
        self.prism(list(circle(x,z,rx,rz,14,rng.random(),True)),0,0,'soil')
        self.disk(x,z,max(2,rx-3),0,0,'earth',max(1,rz-2))
        for i in range(4):
            a=round(x+rx*rng.uniform(-.66,.66)); b=round(z+rz*rng.uniform(-.52,.52))
            leaf='bloom' if i==2 and seed%4==0 else 'azalea' if i%2 else 'dark_leaf'
            self.disk(a,b,rng.randint(1,2),1,1,leaf,1)
            if i%3==0:
                self.shape('ellipsoid',centered(a,b+1,2,1),0,2,'tuff' if i==0 else 'mossy')
        if tree:
            name=self.rng.choice(self.trees[tree,'sapling'])
            if not (self.envelopes.hits(centered(x,z,self.extents[name]))
                    or self.operation.hits(centered(x,z,self.extents[name]))
                    or self.pavement.hits(centered(x,z,self.extents[name]))
                    or self.pathbeds.hits(centered(x,z,self.extents[name]))):
                self.instance(name,x,z,rotation=90*(seed%4))

    def workshop_streets(self, sites):
        lanes=defaultdict(list)
        for site in sites:
            if site.plot['stage']!='late' and not site.large: lanes[site.street].append(site)
        for street, group in lanes.items():
            r=street.radius
            for run in grouped_workshops(group):
                x,_,_,_=run[0].plot['courtBounds']
                _,_,u,_=run[-1].plot['courtBounds']
                z=street.center+r+7
                self.prism(bevel((x+1,z,u-1,z+6),4),0,0,'setts')
                self.box((x+4,z+1,u-4,z+3),0,0,'block')
                for i,s in enumerate(run):
                    l,_,h,b=s.work
                    fz=s.plot['z']; fx=s.front
                    edge=max(r+7,fz-street.center-3)+street.center
                    # One shared service promenade; the work decks only widen where the footprint needs it.
                    self.prism(bevel((l-2,edge,h+2,b+2),3),0,0,TOWNS[(i//2)%len(TOWNS)])
                    self.box((l,fz,h,b),0,0,'block')
                    self.box((l-1,b+1,h+1,b+1),0,0,'setts')
                    self.prism(bevel((min(fx-3,l-1),z+2,max(fx+3,h+1),fz+1),2),0,0,'block')
                    self.site_entries.add((fx-4,z-1,fx+4,fz))
                    if i%3!=1:
                        self.box((fx-1,z+3,fx+1,z+3),0,0,'brick')
                # Offsetting the gardens down the row avoids identical plots facing the street.
                for i,(a,b) in enumerate(zip(run,run[1:])):
                    l=a.clearance[2]+2; u=b.clearance[0]-2
                    if u-l<10: continue
                    mx=(l+u)//2; mz=max(a.plot['z'],b.plot['z'])+((i*7)%11)-1
                    self.garden_pocket(mx,mz,min(7,(u-l)//2-2),4+(i%3),1357+i+mx,
                                       ('fir','birch','oak')[i%3] if i%3!=2 else None)
                    if i%4==1:
                        self.place_light(mx+1,mz-9,'quay',0)
                for i in range(0,len(run),3):
                    s=run[i]
                    x,z,u,v=s.work
                    self.garden_pocket((x+u)//2+((-1)**i)*3,v+12+(i%3)*3,8,5,109+i+z,'oak' if i%2 else 'birch')

    def workyard(self, site):
        q,work,clear,large,s=site
        x,z,u,v=work; a,b,c,d=clear; f=site.front
        pavement=s.center+s.radius+7
        front=max(b,pavement)
        edge='tuff' if q['district'] in ('assembly','space','precision') else 'stone'
        # The flat operating apron reaches the kerb, while the outer paving breaks around retained green pockets.
        self.prism(bevel((a-5,front,c+5,d+6),12),0,0,'mossy')
        self.prism(bevel((a-2,front,c+2,d+3),8),0,0,edge)
        self.box((a,front,c,d),0,0,'setts')
        self.box((x-1,z-1,u+1,v+1),0,0,'flint')
        ingress=min(19 if large else 12,max(4,(u-x)//3+2))
        flare=min(12,max(4,(u-x)//6))
        self.prism(((f-ingress-flare,pavement-1),(f+ingress+flare,pavement-1),
                    (f+ingress,z-3),(f+ingress,z-1),(f-ingress,z-1),(f-ingress,z-3)),0,0,'block')
        self.site_entries.add((f-ingress-flare,pavement-2,f+ingress+flare,z))
        if large:
            # Fair-faced work bays sit inside a charcoal service circuit, with copper and clay wayfinding.
            shoulder='slate' if q['district'] in ('space','assembly','precision') else 'tuff'
            self.prism(bevel((a,front,c,d),8),0,0,shoulder)
            self.box((x,z,u,v),0,0,'flint')
            if min(u - x, v - z) >= 12:
                self.box((x+2,z+2,u-2,v-2),0,0,'setts')
                countx=max(1,(u-x)//32)
                countz=max(1,(v-z)//38)
                for j in range(countz):
                    top=z+3+round((v-z-6)*j/countz); bot=z+2+round((v-z-6)*(j+1)/countz)
                    for i in range(countx):
                        left=x+3+round((u-x-6)*i/countx); right=x+2+round((u-x-6)*(i+1)/countx)
                        self.box((left,top,right,bot),0,0,'block' if (i+j)%4==0 else 'flint')
                        if bot-top>=12 and right-left>=10:
                            for sx,sz in ((left,top),(right,bot)):
                                self.box(centered(sx,sz,1,1),0,0,'block')
                    if j and u-x>=30:
                        self.box((x,top,u,top),0,0,'setts')
                        self.box((x+3,top,u-3,top),0,0,'tuff')
            # Longitudinal shoulders read as service lanes and don't project into the working space.
            for gx in (a+2,c-2):
                self.box((gx,max(front,z-8),gx,d-3),0,0,'brick')
                for gz in range(z+8,v+1,20):
                    self.box(centered(gx,gz,1,1),0,0,'bronze')
                    self.box(centered(gx,gz,0),0,0,'floor_light')
            for gz in (max(front,z-5),v+4):
                for left,right in ((x+2,min(f-ingress-1,u-2)),(max(x+2,f+ingress+1),u-2)):
                    if left>right: continue
                    self.box((left,gz,right,gz),0,0,'brick')
                    for gx in range(left+2,right,11):
                        self.box(centered(gx,gz,0),0,0,'bronze_cap')
            # Clear, softly colored ground connects the circuit to landscaping outside the work envelope.
            self.prism(((f-ingress-flare,pavement-1),(f+ingress+flare,pavement-1),
                        (f+ingress,max(z-1,pavement)),(f-ingress,max(z-1,pavement))),0,0,'block')
            for offset in (-1,1):
                edge_x=a-3 if offset<0 else c+3
                for k,gz in enumerate(range(z+21,v,25)):
                    self.disk(edge_x+offset*(k%3),gz,4,0,0,'moss',6)
        for side in (-1,1):
            rail=a+3 if side<0 else c-3
            flank=a-15 if side<0 else c+15
            self.box((rail,max(front+3,z-8),rail,d-1),0,0,'tuff')
            for i,gz in enumerate(range(z+7,d+3,39 if large else 23)):
                self.garden_pocket(flank+side*((i%3)*3),gz,9 if large else 6,8 if large else 6,x+gz,
                                   ('oak','fir','birch')[(i+side)%3])
            if large:
                # Waiting shelters live beside or behind the site. No roof crosses the controller face.
                for px,pz in ((flank+side*6,z+32),(rail+side*6,d+21)):
                    r=centered(px,pz,12,9)
                    if self.clear_for_garden(r):
                        self.gardens.add(r); self.setbacks.add(expanded(r,3))
                        self.shelter(px,pz,7,4,9)
                        self.walk(((rail,pz-10),(px,pz-10),(px,pz-5)),2,'setts','mossy')
                        break
            for g in range(1,4 if large else 3):
                px=round(x+(u-x)*g/(4 if large else 3))
                self.garden_pocket(px,d+15+(g%2)*6,8 if large else 6,6,px+d,'oak' if g%2 else 'fir')
        if large:
            self.landmarks.append(dict(id='court-'+q['id'].split(':')[1]+'-'+str(q['slotIndex']),
                                       x=f,z=z-10,radius=[max(14,(u-x)//2),14]))

    def shelter(self, x, z, rx, rz, tall=8):
        # A splayed gravel skirt blends into the trail before the squared timber floor.
        self.prism(bevel(centered(x,z,rx+5,rz+5),4),0,0,'tuff')
        self.prism(bevel(centered(x,z,rx+4,rz+4),3),0,0,'setts')
        self.box(centered(x,z,rx+2,rz+2),0,0,'board')
        for a in (x-rx,x+rx):
            for b in (z-rz,z+rz):
                self.box(centered(a,b,1),1,1,'stone')
                self.box(centered(a,b,0),2,tall-1,'beam')
                self.box(centered(a,b,1),tall-1,tall-1,'slats')
        self.box(centered(x,z,rx+1,rz+1),tall,tall,'beam')
        self.box(centered(x,z,rx+3,rz+3),tall+1,tall+1,'roof_edge')
        for i in range(rz+1):
            width=rz+1-i
            self.box(centered(x,z,rx+2-i//3,width),tall+2+i//2,tall+2+i//2,'roof' if i%3 else 'roof_edge')
        self.box(centered(x,z,rx,0),tall+2+(rz+1)//2,tall+2+(rz+1)//2,'copper')
        for a in (x-rx//2,x+rx//2):
            self.box(centered(a,z,0),tall-1,tall-1,'lamp')
        for b in (-rz+1,rz-1):
            self.box(centered(x,z+b,max(1,rx-3),0),1,1,'bench')

    def glade(self, x, z, entry):
        rect=centered(x,z,14,12)
        if not self.clear_for_garden(rect): return
        self.gardens.add(rect)
        self.setbacks.add(expanded(rect,5))
        ex,ez=entry
        toward=1 if z>ez else -1
        self.walk((entry,((ex+x)//2,z-toward*13),(x,z-toward*6)),3,'mud','brick')
        self.prism(bevel(centered(x,z,14,11),5),0,0,'brick')
        self.shelter(x,z,7,4)
        for direction in (-1,1):
            self.garden_pocket(x+direction*17,z+direction*3,5,3,ex+ez+direction)

    def greenways(self):
        for z in (-1094,-710,-507,634,1071):
            self.crossings[self.street(True,0,z)].add(z)
            for sx in (-1,1):
                mid=[(sx*x,z+dz) for x,dz in ((23,0),(52,0),(106,9),(202,26),(314,15),(427,-22),(524,-28),
                                                       (638,-9),(705,27),(821,31),(925,7),(1034,-19),(1112,-16),(1180,0),(1201,0))]
                self.approach(mid[:5],public=False)
                self.walk(mid[4:-3],4,'mud','brick')
                self.approach(mid[:10:-1],public=False)
                self.lit_paths.append((mid,4))
                self.crossings[self.street(True,sx*1220,z)].add(z)
                if z not in (-710,634):
                    spur=[(sx*x,z+dz) for x,dz in ((1239,0),(1262,0),(1301,-6),(1338,7),(1370,6))]
                    self.approach(spur)
                    self.glade(sx*1372,z+33,spur[-1])
                for i in (3,7,10):
                    x,pz=mid[i]
                    self.glade(x,pz+(30 if i!=7 else -30),(x,pz))
            for sx in (-1,1):
                self.place_light(sx*32,z+8,'quay',0)
        for sx in (-1,1):
            for z in (-2230,-1398,-365,369,1060,2166):
                spur=[(sx*x,z+dz) for x,dz in ((2369,0),(2399,0),(2427,7),(2465,0))]
                self.approach(spur)
                self.glade(sx*2466,z+28,spur[-1])
        walk=[(531,810),(531,842),(536,868),(553,898),(587,917),(657,921),(728,946),(790,1004),(868,1034),(917,1080)]
        self.approach(walk)
        self.glade(642,954,walk[5])
        for x,z,kind in ((573,885,'birch'),(573,953,'fir'),(625,887,'fir'),(680,885,'fir'),
                         (690,947,'oak'),(729,977,'oak'),(558,916,'birch')):
            if self.clear_for_garden(centered(x,z,11)):
                self.plant(x,z,kind,'stand',placed=True)
        self.landmarks.append(dict(id='fusion-woodland-trail',x=587,z=917,radius=[105,42]))

    def bathymetry(self, x, z, rx, rz, phase, shoreline):
        # A shallow reef, a meandering channel, and broken streambeds share the same water line.
        self.prism(shoreline(1.04),0,0,'river_stone')
        self.prism(shoreline(1),-9,0,'water')
        step=4
        u,v=round(rx*1.16),round(rz*1.16)
        def bed(px,pz):
            ax,az=(px-x)/rx,(pz-z)/rz
            t=atan2(az,ax)
            q=hypot(ax,az)/(1+.085*sin(3*t+phase)+.052*cos(5*t-phase))
            if q>1.045: return None
            # Lit stone shelves drift across the current, instead of following concentric depth rings.
            shelf=exp(-((az+.31*sin(ax*4+phase)-.36*ax+.30)/.13)**2)
            channel=exp(-((az+.25*sin(ax*3.6+phase)-.49*ax-.25)/.29)**2)
            speckle=.60*sin(px*.119+pz*.089)+.49*cos(px*.157-pz*.108)+.35*sin(pz*.268+ax*5)
            bars=1.6*sin(ax*11-az*12+phase)*sin(az*9+ax*3)
            depth=round(2+5.0*min(1,max(0,(1-q)*2.5))-4.0*shelf+2.4*channel+bars+speckle)
            depth=max(1,min(9,depth))
            rose=sin(ax*17+az*8+phase)+.57*cos(az*23-ax*13)+speckle*.45
            if shelf>.39 or depth<=3: mat='light_stone' if rose>.66 else 'block' if rose<-.55 else 'river_stone'
            elif channel>.66: mat='algae' if rose<.18 else 'slate'
            else: mat='olive_stone' if rose>.66 else 'tuff' if rose<-.5 else 'river_stone'
            return depth,mat
        active={}
        for pz in range(z-v,z+v+step,step):
            rows=[]
            a=x-u
            current=bed(a+1,pz+1)
            for px in range(a+step,x+u+step,step):
                cell=bed(px+1,pz+1)
                if cell==current: continue
                if current: rows.append((a,px-1,*current))
                a,current=px,cell
            if current: rows.append((a,x+u+step-1,*current))
            next_active={row:active.pop(row,pz) for row in rows}
            for (a,b,depth,mat),az in active.items():
                self.box((a,az,b,pz-1),-9,-depth,mat)
            active=next_active
        for (a,b,depth,mat),az in active.items():
            self.box((a,az,b,pz+step-1),-9,-depth,mat)
        rng=Random(round(10000*phase))
        for _ in range(200):
            a=x+rng.randint(-rx,rx); b=z+rng.randint(-rz,rz)
            cell=bed(a,b)
            if not cell or cell[0]<4: continue
            depth,_=cell
            rock=rng.randint(2,8)
            self.shape('ellipsoid',centered(a,b,rock,rng.randint(2,5)),-depth-2,min(-1,-depth+rng.randint(1,3)),
                       rng.choice(('olive_stone','algae','rock','tuff')))
            if rock>=5 and rng.random()<.39:
                self.box(centered(a,b,0),-depth+1,-depth+1,'floor_light')

    def lake(self, name, x, z, rx, rz, phase, species, monument):
        self.setbacks.add(centered(x,z,round(rx*1.37),round(rz*1.36)))
        def shoreline(scale):
            return [(x+round(rx*r*cos(a)),z+round(rz*r*sin(a))) for i in range(48)
                    for a in (i*pi/24,) for r in (scale*(1+.085*sin(3*a+phase)+.052*cos(5*a-phase)),)]
        self.prism(shoreline(1.10),0,0,'earth')
        self.bathymetry(x,z,rx,rz,phase,shoreline)
        ring=shoreline(1.13)
        # Broken submerged rock gardens catch daylight on the flats and trace the bay after dusk.
        reef=shoreline(.79)
        for i in (4,7,11,16,20,28,33,38,44):
            a,b=reef[i]
            self.prism(list(circle(a,b,11+i%4,7+i%3,16,phase+i,True)),-6,-3,'olive_stone')
            self.shape('ellipsoid',centered(a-2,b,6,5),-5,-1,'river_stone')
            self.shape('ellipsoid',centered(a+6,b-2,5,4),-5,-2,'light_stone')
            for dx,dz in ((-3,4),(3,-1),(8,0)):
                self.box(centered(a+dx,b+dz,0),-2,-2,'floor_light')
        self.walk(ring+ring[:1],4,'mud','brick')
        self.lit_paths.append((ring+ring[:1],4))
        side=1 if x>0 else -1
        inner,outer=(ring[24],ring[0]) if side>0 else (ring[0],ring[24])
        inner_z=-710 if z<0 else 634
        for road,station in ((1220,inner_z),(2350,z)):
            self.crossings[self.street(True,side*road,station)].add(station)
        self.approach(((side*1239,inner_z),(side*1265,inner_z),(side*1335,inner_z+8),
                       ((inner[0]+side*1335)//2,z-12),(inner[0]-side*12,z),inner))
        self.approach(((side*2331,z),(side*2303,z),((outer[0]+side*2303)//2,z+10),(outer[0]+side*10,z),outer))
        self.approach(((side*2369,z),(side*2398,z),(side*2435,z+5),(side*2459,z+12)))
        self.glade(side*2463,z+38,(side*2459,z+12))

        tx=x-side*38; tz=z+8
        self.prism(list(circle(tx,tz,69,55,25,phase,True)),-6,0,'tuff')
        self.prism(list(circle(tx,tz,64,51,24,phase+.6,True)),-4,0,'earth')
        self.prism(list(circle(tx,tz,55,46,23,phase+1.3,True)),0,0,'grass')
        for k in range(8):
            a=phase+k*pi/4
            bx,bz=tx+round(31*cos(a)),tz+round(28*sin(a))
            self.shape('ellipsoid',centered(bx,bz,9+k%3,6),0,2+k%2,'mossy' if k%2 else 'tuff')
        self.disk(tx,tz,25,0,1,'moss',22)
        self.instance(monument,tx,tz,rotation=0)
        h=self.monuments[monument][0]
        self.landmarks.append(dict(id=name,x=x,z=z,radius=[rx,rz],tree=[tx,tz],treeHeight=h))

        # Slightly bent, low timber pier with a wide lookout and stone landings.
        dock=(tx-side*56,z-7)
        points=(inner,(inner[0]+side*22,z),(inner[0]+side*56,z-10),
                ((inner[0]+dock[0])//2,z-24),(dock[0]-side*27,z-19),dock)
        self.walk(points,5,'board','stone')
        self.prism(bevel(centered(*dock,10,10),4),0,0,'board')
        self.walk((dock,(tx-side*52,z+9),(tx-side*44,z+31)),3,'mud','gravel')
        for (a,b),(c,d) in zip(points,points[1:]):
            length=hypot(c-a,d-b)
            for j,i in enumerate(range(7,int(length)-3,12)):
                px=round(a+(c-a)*i/length); pz=round(b+(d-b)*i/length)
                for sign in (-1,1):
                    ox=round(sign*(d-b)*5/length); oz=round(-sign*(c-a)*5/length)
                    self.box(centered(px+ox,pz+oz,0),-8,1,'stone')
                    if j%2==0:
                        self.box(centered(px+ox,pz+oz,0),2,2,'lamp_upright')
                    else:
                        self.box(centered(px+ox,pz+oz,0),2,2,'bronze_cap')
            for sign in (-1,1):
                ox=round(sign*(d-b)*5/length); oz=round(-sign*(c-a)*5/length)
                # Rail breaks at junctions for the outlook and keep the ends open for entry.
                inset=min(.20,4/length)
                self.ribbon(((round(a+(c-a)*inset)+ox,round(b+(d-b)*inset)+oz),
                             (round(c-(c-a)*inset)+ox,round(d-(d-b)*inset)+oz)),1,1,1,'slats')
        for i in (7,15,32,41):
            a,b=ring[i]
            d=1 if b>z else -1
            px=a+round((a-x)*.075); pz=b+d*29
            self.glade(px,pz,(a,b))
        for i,(a,b) in enumerate(shoreline(1.19)):
            if i%3!=1 or abs(b-z)<31: continue
            self.garden_pocket(a,b,7+(i%3),5,1000*i+round(phase*77),species)
        for i,(a,b) in enumerate(shoreline(1.26)):
            if abs(b-z)<33 or not self.clear_for_garden(centered(a,b,12)): continue
            self.plant(a,b,species if i%3 else 'birch','stand',placed=True)

    def forest_landmarks(self):
        areas=(('deep-wood-oak',-785,-245),('sentinel-fir',784,-259),('copper-oak',-868,258),
               ('deep-wood-oak',849,285),('sentinel-fir',-943,-1103),('deep-wood-oak',908,-1099),
               ('copper-oak',-920,1052),('sentinel-fir',1027,962),('deep-wood-oak',628,1132))
        offsets=sorted(((x,z) for x in range(-112,113,14) for z in range(-126,127,14)),key=lambda a:hypot(*a))
        for i,(name,lon,lat) in enumerate(areas):
            for dx,dz in offsets:
                x,z=lon+dx,lat+dz
                r=centered(x,z,54)
                if (self.pavement.hits(r) or self.pathbeds.hits(r) or self.gardens.hits(r)
                        or any(hypot(x-u,z-v)<254 for u,v in self.grove_monuments)):
                    continue
                rotation=90*(i%4)
                instance=dict(template=name,x=x,y=0,z=z,rotation=rotation)
                bounds=[shape_bounds(s,instance) for s in self.templates[name]]
                if any(self.operation.hits(rect) or self.envelopes.hits(rect) or not contains(ISLAND,rect)
                       for rect,_,_ in bounds):
                    continue
                self.grove_monuments.append((x,z))
                self.prism(list(circle(x,z,53,49,29,i*.8,True)),0,0,'soil')
                self.prism(list(circle(x,z,44,38,25,i*.5,True)),0,0,'moss')
                self.setbacks.add(r)
                self.instances.append(instance)
                self.landmarks.append(dict(id='old-growth-grove-'+str(i+1),x=x,z=z,radius=[54,54],
                                           tree=[x,z],treeHeight=self.monuments[name][0]))
                break
            else:
                raise AssertionError(f'No unobstructed grove near {lon}, {lat}')


def grouped_workshops(group):
    run=[]
    for site in sorted(group,key=lambda s:s.plot['courtBounds'][0]):
        if run and site.plot['courtBounds'][0]-run[-1].plot['courtBounds'][2]>23:
            yield run
            run=[]
        run.append(site)
    if run: yield run


def shape_bounds(shape,instance=None):
    a,y,b,c,h,d=shape['bounds']
    if instance:
        x,z,r=instance['x'],instance['z'],instance['rotation']
        if r==90: a,b,c,d=-d,a,-b,c
        elif r==180: a,b,c,d=-c,-d,-a,-b
        elif r==270: a,b,c,d=b,-c,d,-a
        a+=x; c+=x; b+=z; d+=z
        y+=instance['y']; h+=instance['y']
    return (a,b,c,d),y,h


def make_park(layout,machines):
    park=RefinedPark()
    spans=defaultdict(set)
    for q in layout['plots']:
        x,z,u,v=q['courtBounds']
        sx=1 if u>0 else -1
        ends=(0,1220) if abs(x if sx>0 else u)<1220 else (1220,2350)
        spans[z-1].add(tuple(sorted(sx*n for n in ends)))
    for sign in (-1,1):
        a,b=sorted((sign*188,sign*2350))
        park.road(0,a,0,b,14,'arterial')
        park.road(a,0,b,0,14,'arterial')
        for r in (1220,2350):
            park.road(sign*r,-r,sign*r,r,12,'ring')
            park.road(-r,sign*r,r,sign*r,12,'ring')
    for z,arms in sorted(spans.items()):
        runs=[]
        for a,b in sorted(arms):
            if runs and runs[-1][1]==a: runs[-1]=(runs[-1][0],b)
            else: runs.append((a,b))
        for a,b in runs:
            park.road(a,z,b,z,10 if abs(z)>1220 else 7,'local')
    for z in (-419,252): park.road(-321,z,321,z,7,'local')

    park.grow_templates()
    park.roads_at_grade()
    for s in park.streets:
        if s.kind=='arterial': park.crossings[s].add(-204 if s.end<0 else 204)
    sites=[]
    for q in layout['plots']:
        w,h,d=machines[q['id']]['size']
        l,f,u,b=footprint(q['x'],q['z'],w,d)
        for m in q.get('controllerMarkers',[]):
            a,_,c=m['controller']; mw,_,md=m['size']
            r=footprint(a,c,mw,md)
            l,f,u,b=min(l,r[0]),min(f,r[1]),max(u,r[2]),max(b,r[3])
        park.envelopes.add((l,f,u,b))
        park.arrivals.add(centered(*q['forecourt'],3))
        park.setbacks.add(expanded(tuple(q['courtBounds']),2))
        large=max(w,h,d)>=75 or w*d>=2000
        pad=8 if large or q['stage']=='late' else 3
        clearance=(l-pad,f-(28 if large or q['stage']=='late' else 8),u+pad,b+pad+1)
        park.operation.add(clearance)
        street=park.street(False,q['courtBounds'][1]-1,q['forecourt'][0])
        sites.append(Site(q,(l,f,u,b),clearance,large,street))
    for hall in layout['halls']:
        park.envelopes.add(tuple(hall['productionBounds']))
        park.setbacks.add(expanded(footprint(hall['x'],hall['z'],hall['width'],hall['depth']),12))

    park.hub()
    for hall in layout['halls']: park.yard(hall)
    park.workshop_streets(sites)
    for site in sites:
        if site.large or site.plot['stage']=='late': park.workyard(site)
    park.greenways()
    for lake in (('mist-fir-lake',-1775,-686,268,203,.9,'fir','mist-fir'),
                 ('terraced-lake',1777,-711,289,221,1.7,'birch','silver-birch'),
                 ('amber-bay',-1760,714,293,210,3.1,'dark','amber-oak'),
                 ('star-mirror-lake',1795,718,279,218,4.8,'oak','star-oak')):
        park.lake(*lake)
    park.forest_landmarks()
    park.street_details()
    park.woodlands()
    lo,_,hi,_=ISLAND
    for y,inset,mat in ((-9,1,'dark'),(-5,2,'tuff'),(-1,3,'mossy')):
        for rect in ((lo,lo,lo+inset,hi),(hi-inset,lo,hi,hi),(lo,lo,hi,lo+inset),(lo,hi-inset,hi,hi)):
            park.box(rect,y,y,mat)
    return park


def check_geometry(park):
    references=0
    for instance,shapes in [(None,park.shapes),*((i,park.templates[i['template']]) for i in park.instances)]:
        for s in shapes:
            rect,y,h=shape_bounds(s,instance)
            a,b,c,d=rect
            item=(s,instance)
            assert a<=c and b<=d and y<=h and h<=315 and contains(ISLAND,rect),item
            if s['type']=='taper':
                p,q=s['endpoints']
                assert p[:3]!=q[:3] and all(s['bounds'][1]<=t[1]<=s['bounds'][4] for t in (p,q)),item
            if h>0 or s['material']=='water':
                assert not park.envelopes.hits(rect),('structure',item)
                assert not park.operation.hits(rect),('work apron',item)
            if h>=1 and y<=5:
                assert not park.arrivals.hits(rect) and not park.lanes.hits(rect),('passage',item)
            references+=(c//16-a//16+1)*(d//16-b//16+1)
    assert references<=1_000_000,references
    assert max(s['bounds'][4] for s in park.templates['deep-wood-oak'])>=63*5
    print(f'{references} scene tile references; {sum(i["template"].endswith("-light") for i in park.instances)} new light fixtures')


def main():
    catalog=(WORLDGEN/f'{PUBLISHED}_machines.json').read_bytes()
    layout=json.loads((WORLDGEN/f'{PUBLISHED}_layout.json').read_bytes())
    machines={m['id']:m for m in json.loads(catalog)['reservations']}
    park=make_park(layout,machines)
    check_geometry(park)
    layout['landmarks']=park.landmarks
    (WORLDGEN/f'{PRESET}_machines.json').write_bytes(catalog)
    for role,data in (('layout',layout),('architecture',park.architecture())):
        (WORLDGEN/f'{PRESET}_{role}.json').write_text(encode(data)+'\n',encoding='utf-8',newline='\n')


if __name__=='__main__':
    main()
