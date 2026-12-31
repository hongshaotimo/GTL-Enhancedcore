"""Named courts, workshop aisles and the walks connecting them. Coordinates are block centres."""
from collections import Counter
from dataclasses import dataclass
import random

from inventory import FIXED, HANGING, inventory
from woodland.plan import boundary, dimensions, distance, face, FACES, place, translate, turn, union, box_turn

HALF = 2816
SIZE = HALF * 2
N, E, S, W = range(4)
SEED = 122929
SURFACE = -53


@dataclass
class Court:
    number: int
    x: int
    z: int
    n: int
    group: str
    level: int
    lift: int
    w: int
    d: int
    h: int
    side: int
    front: int
    rear: int
    plot: dict

    def at(self, u, v):
        x, z = turn(u, v, self.n)
        return self.x + x, self.z + z

    def rect(self, u0, v0, u1, v1):
        a, b = self.at(u0, v0), self.at(u1, v1)
        return tuple(f(x, y) for f in (min, max) for x, y in zip(a, b))

    @property
    def box(self):
        return self.plot['courtBounds']

    @property
    def left(self): return -(self.w // 2)

    @property
    def right(self): return self.left + self.w - 1

    @property
    def start(self): return -(self.d // 2)

    @property
    def end(self): return self.start + self.d - 1


class Estate:
    def __init__(self):
        self.rows = inventory()
        self.courts = []
        self.copies = Counter()
        self.paths = []
        self.halls = []
        self.rng = random.Random(SEED)
        self.add(51, 0, -313, S, 'sanctum', level=10)
        self.add(1, 0, 530, N, 'refinery', level=6)
        self.workshops()
        self.inner()
        self.highlands()
        self.horizon()
        self.roads()

    def add(self, key, x, z, n, group, level=None):
        row = self.rows[key]
        index = self.copies[key]
        self.copies[key] += 1
        assert index < row['copies'] and (key not in FIXED or n == N), (key, index, n)
        w,h,d = row['size']
        lift = HANGING.get(key, 0)
        # Side, front and rear margins. All arrivals stay at street height,
        # including at a stepped terrace. The game checks the floor at Y=0.
        if group == 'hall':
            a,b,c = 14-w//2, 22-d//2, 19-d//2
            level = 0
        elif group == 'studio':
            a,b,c = 16-w//2, 28-d//2, 20-d//2
            level = 0
        elif group == 'sanctum':
            a,b,c = 53, 92, 39
        elif group == 'refinery':
            a,b,c = 36, 80, 32
        elif group == 'garden':
            a,b,c = 26, 46, 23
            level = self.rng.choice([0, 3, 4, 5])
        elif group == 'ridge':
            a,b,c = 50, 89, 40
            level = self.rng.choice([5, 6, 8, 10])
        else:
            a,b,c = 94, 147, 68
            level = self.rng.choice([8, 10, 12, 14])
        if lift:
            level = 0
        p = place(row, index, x, z, n, group)
        delta = level + lift - p['elevation']
        p.update(frontFacing=FACES[n], upwardsFacing='up', elevation=level+lift,
                 platformHeight=level, suspended=lift)
        p['controller'][1] += delta
        for m in p.get('controllerMarkers', []):
            m['displayNameKey'] = 'block.' + m['id'].replace(':', '.')
            m['controller'][1] += delta
            for i in (1, 4):
                m['bounds'][i] += delta
        r = Court(key,x,z,n,group,level,lift,w,d,h,a,b,c,p)
        p['courtBounds'] = list(r.rect(r.left-a, r.start-b, r.right+a, r.end+c))
        # Hall entrances stand opposite the controller. Wider courts overlook the full front.
        arrive = r.start-b+6
        if group == 'hall': arrive = -16
        if group == 'studio': arrive = -21
        if group == 'sanctum': arrive = -222
        aim = row['groundOffset'][0] - w//2 if group in ('hall','studio') else 0
        p['forecourt'] = list(r.at(aim, arrive))
        self.courts.append(r)

    def path(self, x, z, xx, zz, half=5):
        assert x == xx or z == zz
        self.paths.append((min(x,xx),min(z,zz),max(x,xx),max(z,zz),half))

    def workshops(self):
        # The widest hall is 13 blocks from its aisle. Carve the wings into
        # shorter roofed runs so players can see through to the gardens.
        for axis, north, south in [
            (-148, [136]*6, [136]*6+[171,172]),
            (148, [41]*6, [42,42,43,44,70,78,79,80]),
            (-304, [27]*8, [27,27,2,15,7,68,123,125]),
            (304, [88,89,90,96,103,104,118,177], [197,197,197,197,198,198,185,186]),
            (460, [147,147,147,159,159,159,152,152], [152,213,218,220,225,225,225,255]),
            (-460, [], [243,244,254,256,257,239]),
        ]:
            for sign, ids in [(-1,north),(1,south)]:
                if not ids: continue
                zz = [sign*(25+i*32) for i in range(len(ids)//2)]
                self.halls.append((axis, min(zz)-15, max(zz)+15, max(self.rows[i]['size'][1] for i in ids)))
                for i,key in enumerate(ids):
                    self.add(key, axis+(-26 if i%2==0 else 26), zz[i//2], E if i%2==0 else W, 'hall')
            self.path(axis, -120 if abs(axis)==148 else -168, axis, 166, 5)
        for x, key in zip([-216,-176,-136,-96,96,136,176,216], [23,26,234,252,253,215,215,215]):
            self.add(key,x,224,N,'studio')

    def inner(self):
        # Linked open courtyards at the foot of the mountains.
        for sign, runs in [
            (-1, [(6,3,11),(12,67,46),(45,48,49)]),
            ( 1, [(91,93,94),(92,92,92),(95,98,210)])
        ]:
            for (z,n), keys in zip([(-262,N),(-456,S),(-666,S)],runs):
                for x,key in zip([354,508,674],keys):
                    self.add(key,sign*(x-8 if key==98 else x),z+10 if key==6 else z,n,'garden')
        for x,key in zip([-172,0,172],[128,132,126]):
            self.add(key,x,-666,S,'garden')
        for sign, runs in [
            (-1, [(122,124,214),(208,208,173),(231,235,238)]),
            ( 1, [(199,199,200),(150,190,194),(195,196,193)])
        ]:
            for (z,n),keys in zip([(262,S),(456,N),(666,N)],runs):
                for x,key in zip([354,508,674],keys):
                    self.add(key,sign*x,z,n,'garden')
        for x,z,key in [(-676,-80,224),(-676,80,224),(676,-80,224),(676,80,227),
                        (-177,480,246),(168,480,202)]:
            self.add(key,x,z, N if z>0 else S,'garden')

    def highlands(self):
        # Three offset groves between the industrial courts break up long vistas.
        for n, offset, keys in [
            (N, -1040, [14,13,55,54,52,50]),
            (S, -1456, [22,24,4,0,47,0,99,97]),
            (W, -1040, [137,73,72,69]),
            (E, -1456, [74,0,178,176,175,0]),
            (E,  1040, [100,101,149,187]),
            (W,  1456, [0,250,248,241,191,0]),
            (S,  1040, [133,121,129,130,201,209]),
            (N,  1456, [0,131,222,228,242,247,0,0]),
        ]:
            for k,key in enumerate(keys):
                if not key: continue
                along = (2*k+1-len(keys))*208 + self.rng.randint(-32,32)
                across = offset + self.rng.randint(-21,21)
                x,z = (along,across) if n%2==0 else (across,along)
                self.add(key,x,z, N if key in FIXED else n,'ridge')
        self.path(1248,-416,1664,-416,6)

    def horizon(self):
        # Independent skyline anchors. Fixed-facing controllers keep the
        # measurement orientation; all other plots look down their approach.
        for axis,n,keys in [
            (-2140, S, [5,53,127,249,245,237]),
            (2140, N, [188,230,229,226,223,232]),
            (-2160, E, [71,174,189,192]),
            (2160, W, [240,251,236,233]),
        ]:
            for along,key in zip(([-2180,-1270,-440,450,1290,2180] if n%2==0 else [-1260,-420,420,1260]),keys):
                along += self.rng.randint(-66,66)
                other = axis + self.rng.randint(-82,82)
                x,z = (along,other) if n%2==0 else (other,along)
                self.add(key,x+(70 if key==237 else 0),z+(60 if key==71 else 0),
                         N if key in FIXED else n,'summit')
        self.path(1664,-838,2500,-838,7)
        self.path(1664,0,2500,0,7)

    def roads(self):
        for edge in (832,1248,1664):
            for sign in (-1,1):
                self.path(-edge,sign*edge,edge,sign*edge,8)
                self.path(sign*edge,-edge,sign*edge,edge,8)
        for sign in (-1,1):
            self.path(-2536,sign*1664,2536,sign*1664,8)
            self.path(0,sign*832,0,sign*1664,8)
            self.path(sign*832,0,sign*1664,0,8)
            self.path(sign*832,-1664,sign*832,1664,7)
            self.path(-1664,sign*832,1664,sign*832,7)
            self.path(sign*248,-832,sign*248,832,7)
            self.path(sign*582,-832,sign*582,832,5)
            self.path(sign*82,-84,sign*82,168,6)
            self.path(sign*248,-168,sign*832,-168,6)
            self.path(sign*248,-352,sign*832,-352,6)
            self.path(sign*248,552,sign*832,552,6)
            self.path(sign*148,-120,sign*248,-120,6)
            self.path(sign*82,166,sign*248,166,6)
            self.path(sign*1248,-1664,sign*1248,1664,6)
        self.path(-832,0,832,0,8)
        self.path(-832,166,832,166,6)
        self.path(-832,352,832,352,7)
        self.path(-832,-552,832,-552,7)
        self.path(0,166,0,352,7)
        self.path(-248,192,248,192,5)
        self.path(-82,-84,82,-84,6)
        self.path(0,-84,0,94,8)
        # Outer valley promenades across the middle of the high courts.
        for z in (-1248,1248):
            self.path(-1664,z,1664,z,8)
        for r in self.courts:
            x,z=r.plot['forecourt']
            if r.group in ('hall','studio','sanctum'): continue
            # Walk forward to the first existing transverse avenue. Connections
            # never cross an independent plot or go through a pool.
            hit=[]
            for x0,z0,x1,z1,h in self.paths:
                if r.n in (N,S) and z0==z1 and x0<=x<=x1 and (z0-z)*(r.n-1)>0:
                    hit.append((abs(z-z0),x,z0))
                if r.n in (W,E) and x0==x1 and z0<=z<=z1 and (x0-x)*(2-r.n)>0:
                    hit.append((abs(x-x0),x0,z))
            assert hit, (r.number,x,z,r.n)
            _,tx,tz=min(hit)
            self.path(x,z,tx,tz,4 if r.group=='garden' else 7)

    def output(self):
        plots = [r.plot for r in self.courts]
        plots.sort(key=lambda p:(('early','mid','late').index(p['stage']),p['id'],p['slotIndex']))
        plan=dict(schemaVersion=1,bounds=[-HALF,-HALF,HALF-1,HALF-1],aeBounds=[-64,-64,64,64],
                  aeForecourt=[0,8],plots=plots,workshops=[],streets=self.paths,
                  maxStructureHeight=max(p['size'][1]+p['elevation']+1 for p in plots))
        return plan, dict(schemaVersion=1,reservations=list(self.rows.values()),effectiveSharedIds=[])

    def check(self):
        assert self.copies == {k:r['copies'] for k,r in self.rows.items()}, self.copies
        limits = {95:215,200:350,300:600}
        for i,r in enumerate(self.courts):
            p = r.plot
            assert max(map(abs, r.box)) < HALF-50
            assert p['elevation']+r.h+1<=319-SURFACE
            for t in self.courts[:i]:
                assert distance(r.box,t.box)>=1,(r.number,t.number,r.box,t.box)
            for x,z,xx,zz,half in self.paths:
                road = x-half,z-half,xx+half,zz+half
                assert distance(boundary(p),road)>1, ('road',r.number,boundary(p),road)
        gaps = {}
        for cutoff,minimum in limits.items():
            rr = [r for r in self.courts if max(r.w,r.d,r.h)>=cutoff]
            gap,k,j=min((distance(boundary(r.plot),boundary(t.plot)),r.number,t.number)
                        for i,r in enumerate(rr) for t in rr[:i])
            assert gap>=minimum,(cutoff,gap,k,j)
            gaps[cutoff]=round(gap,1)
        return gaps


if __name__=='__main__':
    estate=Estate()
    print(Counter(r.group for r in estate.courts),estate.check())
