"""Author a tiled world in block units. The server only reads the result, independently of Python and OpenCV."""
import gzip
from math import cos, sin, pi, hypot
import struct

import cv2
import numpy as np

from plan import HALF, FACES, turn, boundary

N = HALF * 2
SEED = 19770523
# Material names here are the same states used by the chunk generator. Colours are the map's daylight swatches.
MATS = {
    'grass': ('grass_block', 0x98b767), 'moss': ('moss_block', 0x829e52), 'rock': ('andesite', 0x959a91),
    'sand': ('sandstone', 0xd2b986), 'pebble': ('tuff', 0x8a8b80), 'earth': ('rooted_dirt', 0x8f714d),
    'stone': ('stone_bricks', 0x868d89), 'slate': ('deepslate_tiles', 0x414b50),
    'brick': ('mud_bricks', 0xa37a5d), 'gold': ('yellow_terracotta', 0xcb873c),
    'copper': ('waxed_exposed_cut_copper', 0xb77351), 'jade': ('waxed_oxidized_cut_copper', 0x43877d),
    'patina': ('waxed_weathered_cut_copper', 0x629980), 'warm': ('ochre_froglight', 0xffdf95),
    'sea': ('sea_lantern', 0xb9eddb), 'white': ('smooth_quartz', 0xeeeade),
    'rim': ('quartz_bricks', 0xe5ded2), 'paver': ('polished_andesite', 0xa1a59e),
    'clay': ('white_terracotta', 0xd9bfa9), 'cream': ('smooth_sandstone', 0xf2da9b),
    'tile': ('polished_diorite', 0xcdcdc2), 'plank': ('spruce_planks', 0xa37748),
    'oak': ('oak_planks', 0xc79d65), 'dark': ('dark_oak_planks', 0x704a34),
    'teak': ('stripped_spruce_wood', 0x976d47), 'log': ('stripped_dark_oak_wood', 0x583f30),
    'rose': ('cherry_planks', 0xe6b4ab), 'plum': ('red_terracotta', 0xa64f40),
    'leaf': ('oak_leaves[persistent=true]', 0x556f38), 'hedge': ('azalea_leaves[persistent=true]', 0x688b42),
    'bloom': ('flowering_azalea_leaves[persistent=true]', 0x84945a),
    'flower': ('azure_bluet', 0xdedbb0), 'lily': ('lily_pad', 0x537955),
    'water': ('water', 0x4c9faa), 'dirt': ('dirt', 0x986c50), 'shore': ('mossy_cobblestone', 0x829077),
}
ACCENT = {'metallurgy':'copper', 'chemistry':'patina', 'biology':'jade', 'cosmic':'jade',
          'assembly':'gold', 'energy':'gold', 'space':'jade', 'steam':'brick', 'ore':'copper'}
SIZE = (N, N)
RINGS = {'orchard': (239, 5, 4), 'mill': (369, 13, 4), 'terrace': (524, 18, 4),
         'grove': (729, 14, 5), 'ridge': (1102, 37, 5), 'horizon': (1572, 39, 6)}


def state(key):
    return 'minecraft:' + MATS.get(key, (key,))[0]


def circle(layer, x, z, radius, value, thickness=-1):
    cv2.circle(layer, (x+HALF,z+HALF), radius, int(value), thickness)


def box(layer, bounds, value):
    x, z, xx, zz = bounds
    layer[z+HALF:zz+HALF+1, x+HALF:xx+HALF+1] = value


def points(poly):
    return np.rint(np.array(poly)+HALF).astype(np.int32)


def poly(layer, pts, value):
    cv2.fillPoly(layer, [points(pts)], int(value))


def chamfer(x, z, xx, zz, cut):
    k = min(cut, (xx-x)//2, (zz-z)//2)
    return [(x+k,z),(xx-k,z),(xx,z+k),(xx,zz-k),(xx-k,zz),(x+k,zz),(x,zz-k),(x,z+k)]


def path(layer, pts, width, value=1, closed=False):
    cv2.polylines(layer, [points(pts)], closed, int(value), width)


def spline(pts, closed=False):
    p = np.array(pts, np.float64)
    p = np.vstack([p[-1], p, p[:2]]) if closed else np.vstack([p[0],p,p[-1]])
    a,b,c,d = [p[i:len(p)-3+i,None,:] for i in range(4)]
    t = np.linspace(0,1,40)[None,:,None]
    return (.5*(2*b+(c-a)*t+(2*a-5*b+4*c-d)*t*t+(3*b-a-3*c+d)*t*t*t)).reshape(-1,2)


def field(rng, scale):
    size = N//scale + 2
    return cv2.resize(rng.standard_normal((size,size),dtype=np.float32), SIZE, interpolation=cv2.INTER_CUBIC)


def dist(mask):
    return cv2.distanceTransform(mask, cv2.DIST_L2, cv2.DIST_MASK_5)


def rect_clear(layer, x, z, r):
    return not layer[z+HALF-r:z+HALF+r+1, x+HALF-r:x+HALF+r+1].any()


def center(plot):
    x,z,xx,zz = boundary(plot)
    n = FACES.index(plot['upwardsFacing'] if plot['frontFacing']=='down' else plot['frontFacing'])
    w,h,d = plot['size'] if n%2==0 else plot['size'][::-1]
    x0, z0 = -(w//2), -(d//2)
    dx, dz = turn(x0,z0,n)
    cx,cz = (x if n in (0,3) else xx)-dx, (z if n in (0,1) else zz)-dz
    return cx,cz,n,w,d


class Land:
    def __init__(self, plan, catalog):
        self.plots = plan['plots']
        self.rows = {v['id']:v for v in catalog['reservations']}
        self.rng = np.random.default_rng(SEED)
        self.profiles, self.names = [], {}
        self.profile('grass')
        self.floor = np.zeros(SIZE,np.uint8)
        self.forbid = np.zeros(SIZE,np.uint8)
        self.paths = np.zeros(SIZE,np.uint8)
        self.lakes = np.zeros(SIZE,np.uint8)
        self.bridges = []
        self.lanes = []
        self.trees = []

    def profile(self, base, *, below=(), above=(), habitat=-1, color=None):
        key = (base, tuple(below), tuple(above), habitat, color)
        if key in self.names:
            return self.names[key]
        i = len(self.profiles)
        assert i < 256
        self.names[key] = i
        self.profiles.append(dict(surface=state(base), below=list(map(state,below)), above=list(map(state,above)),
                                  habitat=habitat, color=color if color is not None else MATS[base][1]))
        return i

    def ground(self, x, z):
        return self.floor[z+HALF,x+HALF]

    def lock(self, x, z, radius):
        box(self.forbid, (x-radius,z-radius,x+radius,z+radius),1)
        box(self.bridge_edges, (x-radius,z-radius,x+radius,z+radius),0)

    def lake(self, x, z, a, b, angle, seed):
        # Broken shores. Long lobes carry the silhouette and the smaller ones make coves.
        t = np.arange(192)*2*pi/192
        r = 1 + .18*np.sin(3*t+seed) + .12*np.cos(5*t-seed) + .07*np.sin(9*t-2*seed) + .038*np.cos(17*t+seed)
        xx,zz = a*r*np.cos(t),b*r*np.sin(t)
        poly(self.lakes, np.column_stack([x+xx*cos(angle)-zz*sin(angle),z+xx*sin(angle)+zz*cos(angle)]), 1)

    def watercourses(self):
        # Four arms of the lake, island chains and independent pools. Never mirror the shore itself.
        for side in range(4):
            rng = self.rng
            def chain(pts, radius):
                pts = spline([turn(*pt,side) for pt in pts])
                for i, (x,z) in enumerate(pts):
                    circle(self.lakes,round(x),round(z),int(radius*(1+.23*sin(i*.068+side)+.12*cos(.135*i))),1)
            chain([(100,2110),(-128,1890),(40,1688),(350,1530),(438,1300),(276,1116),
                   (-62,1001),(-151,818),(-307,773),(-235,689),(-74,538),(4,396)], 30+side*4)
            chain([(-1880,1910),(-1630,1559),(-1430,1536),(-1225,1443),(-1100,1120),
                   (-804,930),(-774,687),(-523,558),(-413,444),(-305,301),(-205,256)], 31+side*3)
            chain([(-1577,1548),(-1380,1583),(-879,1680),(-528,1547),(-127,1651),(185,1570)],48)
            chain([(1260,1117),(897,1222),(683,1116),(310,1146),(-107,1015),(-525,1211),(-874,1075),(-1111,1121)],24)
            for tx,tz,a,b in [(-1600,1640,352,184),(-890,1660,221,90),(82,1675,292,123),
                              (960,1627,320,132),(1453,1342,150,260),(-921,1073,211,128),
                              (-392,1156,171,111),(289,1111,243,101),(695,1122,183,76),
                              (-762,709,157,79),(-272,764,135,74),(236,732,166,80),(511,532,95,57),
                              (77,521,148,55),(-188,580,93,45),(-295,363,83,42),(136,349,92,31)]:
                x,z = turn(tx+int(rng.integers(-38,39)),tz+int(rng.integers(-22,23)),side)
                self.lake(x,z,a,b,rng.uniform(-.52,.52)+side*pi*.5,rng.random()*8)
        # Displace only the natural shores, never a machine pad or a paved jetty.
        coords = np.arange(N, dtype=np.float32)
        self.lakes = cv2.remap(self.lakes, coords[None,:] + 5*field(self.rng,25) + field(self.rng,7),
                               coords[:,None] + 5*field(self.rng,29) + field(self.rng,8), cv2.INTER_NEAREST)
        for plot in self.plots:
            if plot['elevation']:
                cx,cz,n,w,d = center(plot)
                self.lake(cx,cz,w*.83+38,d*.76+32,n*pi*.5,self.rng.uniform(0,6))
        for plot in self.plots:
            x,z,xx,zz = plot['courtBounds']
            margin = 12 if max(plot['size']) < 90 else 25
            if not plot['elevation']:
                cv2.ellipse(self.lakes,((x+xx)//2+HALF,(z+zz)//2+HALF),
                            (int(.67*(xx-x))+margin,int(.67*(zz-z))+margin),0,0,360,0,-1)
                box(self.lakes,(x-2,z-2,xx+2,zz+2),0)
            else:
                box(self.lakes,(x-10,z-10,xx+10,zz+10),1)
            box(self.forbid,plot['courtBounds'],1)
        box(self.forbid,(-223,-223,223,223),1)
        box(self.lakes,(-225,-225,225,225),0)
        # A low perimeter boardwalk keeps the water in the park.
        for layer, v in ((self.forbid,1),(self.lakes,0)):
            cv2.rectangle(layer,(0,0),(N-1,N-1),v,38)

    @staticmethod
    def radius(district, t, n):
        r, wave, _ = RINGS[district]
        phase = t/r
        return r + round(wave*(.72*sin(phase*6+n*1.95)+.24*sin(phase*11+n)+.2*cos(phase*4+n)))

    def routes(self):
        # Main avenues, curved promenades and diagonal woodland shortcuts.
        for district,(r,_,half) in RINGS.items():
            limit = round(r*.91)
            lanes = []
            for n in range(4):
                arc = [turn(x,self.radius(district,x,n),n) for x in range(-limit,limit+1,6)]
                # Traversal around a square is counter-clockwise in map space.
                lanes.append(arc)
                self.lanes.append((arc,half))
                path(self.paths,arc,2*(half-1),1)
            for n in range(4):
                a, b = lanes[n][-1], lanes[n-1][0]
                path(self.paths,spline([a,turn(round(r*.967),round(r*.967),n),b]),2*(half-1))
        for n in range(4):
            path(self.paths, [turn(0,0,n),turn(0,1589,n)],12)
            for lo, hi in ((65,235),(241,361),(373,520),(530,731),(736,1100),(1110,1570)):
                self.lanes.append(([turn(0,z,n) for z in range(lo,hi,5)],7))
            path(self.paths,spline([turn(t,z,n) for t,z in [(222,222),(266,268),(330,331),
                 (409,419),(542,540),(609,607),(763,760),(848,858),(1040,1044),(1178,1171),
                 (1281,1255),(1418,1416),(1532,1533)]]),5)
        # Avoid sharp diagonal corners where rings meet avenues. No automatic paving in a court.
        public = self.paths.copy()
        for p in self.plots:
            cx,cz,n,w,d = center(p)
            def pt(u,v):
                a,b = turn(u,v,n)
                return (cx+a,cz+b)
            name = p['district']
            # Use an exact odd or even strip, including the one-block shift when facing west/south.
            t,r = turn(cx,cz,-n)
            width = 4 if max(w,d) >= 96 else 3 if max(w,d) >= 28 else 2
            a,b = -width, width-(w%2==0)
            first = -(d//2)-2
            last = first
            while last >= -r:
                x,z=pt(0,last)
                if public[z+HALF,x+HALF]:
                    break
                last -= 1
            assert last >= -r, p['id']
            last -= 3
            poly(self.paths,[pt(a,first),pt(b,first),pt(b,last),pt(a,last)],1)
        # Some loops cross bays. A continuous wooden deck follows the path, with stone abutments.
        self.paths = cv2.morphologyEx(self.paths, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(7,7)))
        for p in self.plots:
            x,z,xx,zz=boundary(p)
            assert not self.paths[z+HALF:zz+HALF+1,x+HALF:xx+HALF+1].any(), ('road crosses',p['id'],boundary(p))

    def landscape(self):
        rng = self.rng
        self.watercourses()
        self.routes()
        verge = dist(1-self.paths)
        bank = dist(1-self.lakes)
        outside = dist(1-self.forbid)
        space = np.minimum(np.minimum(np.maximum(verge-4,0),bank),outside)
        # Low ridges between routes. Shores and all machine areas stay level, including frame edges.
        folds = np.clip(.56 + .28*field(rng,153)+.11*field(rng,48),0,1)
        grade = np.minimum(20, np.maximum(0, space-5)*.235)*folds
        grade = np.rint(cv2.GaussianBlur(grade,(15,15),3)).astype(np.uint8)
        grade[space < 5] = 0
        forest = field(rng,75) + field(rng,19)*.46 + (grade.astype(np.float32)/16)
        woodland = forest > -.05
        # Sculpt using palette indices. The uppermost surface alone receives ground cover.
        meadow, woods = [], []
        for y in range(int(grade.max())+1):
            below = ['dirt']*2
            above = ['dirt']*(y-1)+['grass'] if y else []
            turf = 'dirt' if y else 'grass'
            meadow.append(self.profile(turf, below=below, above=above, habitat=0, color=0x99b966 - (y//2)*0x020100))
            woods.append(self.profile(turf, below=below, above=above, habitat=1, color=0x577e51 - (y//2)*0x010101))
        self.floor[:] = np.where(woodland, np.array(woods, np.uint8)[grade], np.array(meadow,np.uint8)[grade])
        self.floor[(bank<4)&(grade==0)] = self.profile('grass', below=['dirt','earth'],habitat=2,color=0xa7b86c)
        rocks = field(rng,8)
        for material, mask in [('moss', rocks<-.6), ('shore',rocks<-1.07), ('pebble',rocks<-1.47), ('sand',rocks>.72)]:
            self.floor[(bank<2.4)&(grade==0)&mask] = self.profile(material, below=['earth','dirt'])
        scatter = rng.random(SIZE,dtype=np.float32)
        for material, upper, mask in [('moss','hedge',rocks<-.3),('moss','bloom',rocks<-.82),
                                       ('pebble','rock',rocks<-1.48),('pebble','shore',rocks<-1.78)]:
            self.floor[(grade==0)&(bank<8)&(scatter<.26)&mask] = self.profile(material,above=[upper])
        # Boulders and cushions of flowering azalea sit above the high-water line.
        depth = np.clip((1.2+dist(self.lakes)*.16+field(rng,42)*.5),1,6).astype(np.uint8)
        lakecolors = [0x67b7b7,0x55aeb3,0x449fae,0x378fa1,0x327e97,0x2a718b]
        for level in range(1,7):
            at = (self.lakes>0)&(depth==level)
            for material,mask in (('pebble',at),('shore',at&(rocks>.54))):
                self.floor[mask] = self.profile('water',below=['water']*(level-1)+[material],color=lakecolors[level-1])
        self.floor[(self.lakes>0)&(depth==1)&(scatter<.12)&(rocks<-.25)] = self.profile(
            'water',below=['shore'],above=['lily'],color=0x659774)
        self.floor[(self.lakes>0)&(depth==2)&(scatter<.016)] = self.profile('water',below=['water','sea'],color=lakecolors[1])
        # One outline for the entire path union, with timber bridges where the paths cross water.
        inside = dist(self.paths)
        deck = (bank<2.1)&(self.paths>0)
        self.floor[self.paths>0] = self.profile('clay')
        self.floor[(inside>0)&(inside<1.42)] = self.profile('rim')
        self.floor[(inside>=2)&(inside<2.3)&(verge==0)] = self.profile('cream')
        self.floor[(inside>=4.94)&(inside<=5.12)] = self.profile('cream')
        self.floor[deck] = self.profile('plank',below=['water','water','pebble'])
        self.floor[deck&(inside<=1.42)] = self.profile('log',below=['water','water','pebble'])
        self.floor[deck&(inside>1.42)&(inside<=2.4)] = self.profile('oak',below=['water','water','pebble'])
        # Inlaid night lights do not occupy walking space, including junctions.
        a,b=np.where((inside>0)&(inside<=1.42))
        lights = ((a%13==0)&(np.abs(cv2.Sobel(inside,cv2.CV_32F,1,0)[a,b])>3)) | (
            (b%13==0)&(np.abs(cv2.Sobel(inside,cv2.CV_32F,0,1)[a,b])>3))
        self.floor[a[lights],b[lights]] = self.profile('warm')
        self.bridge_edges = deck & (inside<=1.42) & (outside>2)
        self.forbid[verge<2.1]=1
        self.grade = grade
        self.woodland = forest
        self.shore = bank
        self.verge = verge

    def plant(self):
        # Jittered Poisson candidates, swept against the *whole* crown and every authored fixture.
        rng = self.rng
        clear = (self.forbid == 0) & (self.shore>5) & (self.verge>5)
        blocked = cv2.dilate((~clear).astype(np.uint8),np.ones((9,9),np.uint8))
        density = np.clip(.008 + self.woodland*.035, .0003, .070)
        density[self.woodland < -.42] *= .2
        candidates = (rng.random(SIZE,dtype=np.float32)<density)&(blocked==0)
        z,x = np.where(candidates)
        order = rng.permutation(len(z))
        biome = field(rng,107)
        def zone(xx,zz):
            if abs(zz) > abs(xx):
                return 0 if zz>0 else 2
            return 1 if xx<0 else 3
        choices = ((0,0,2,5,5,5), (0,1,0,1,2,3), (3,3,3,3,2,1), (2,2,2,0,4,0))
        for i in order:
            u,v=int(x[i]),int(z[i])
            if blocked[v,u]: continue
            # Closer crowns make woodland, open gaps frame the water.
            sep = 7 if self.woodland[v,u]>.85 else 9
            circle(blocked,u-HALF,v-HALF,sep,1)
            choice = int(rng.integers(0,6))
            sp = choices[zone(u-HALF,v-HALF)][choice]
            if biome[v,u] > .67: sp = (2,0,2,3,2,0)[choice]
            elif biome[v,u]<-.84: sp = (1,1,0,0,3,3)[choice]
            if self.shore[v,u]<20 and sp==3: sp=2
            self.trees.append((u,v,sp))

    def encode(self):
        buf = bytearray(struct.pack('>4sIII',b'WLG1',N,N,len(self.profiles)))
        buf.extend(self.floor.tobytes())
        buf.extend(struct.pack('>I',len(self.trees)))
        for x,z,kind in sorted(self.trees,key=lambda v:(v[1],v[0])):
            buf.extend(struct.pack('>HHB',x,z,kind))
        return gzip.compress(buf,compresslevel=6,mtime=0)
