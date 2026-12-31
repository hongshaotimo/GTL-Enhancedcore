"""An alpine town served by six mill streets and four diagonal ice walks.

The selected rows, measurements and placement transform come from the common
catalogue. This file owns the new coordinates, fronts, levels and routes.
"""
from collections import Counter
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'danfeng'))
from inventory import DATA, FIXED, HANGING, ORDER, inventory, verify_survey
from estate import Court, HALF, SIZE, SURFACE, N, E, S, W
from woodland.plan import FACES, boundary, distance, place, turn

PRESET = 'cedar_court_v1'
SEED = 29122604
LANES = [288, 486, 684]
AVENUES = [906, 1388, 1952]


class Town:
    def __init__(self):
        self.rows = inventory()
        self.places = Counter()
        self.courts, self.paths, self.arcs = [], [], []
        self.add(51, 0, -464, S, 'forge', 12)
        self.add(1, 0, 397, N, 'ore', 6)
        self.workshops()
        self.inner()
        self.highlands()
        self.network()

    def add(self, key, x, z, facing, group, level=0):
        row = self.rows[key]
        i = self.places[key]
        self.places[key] += 1
        assert i < row['copies'] and (key not in FIXED or facing == N), (key, i, facing)
        w, h, d = row['size']
        side, front, rear = {
            'mill': (21-w//2, 23-d//2, 22-d//2),
            'atelier': (21-w//2, 26-d//2, 24-d//2),
            'forge': (55, 104, 40),
            'ore': (50, 89, 34),
            'grove': (26, 47, 25),
            'ridge': (50, 91, 40),
            'peak': (76, 128, 68),
        }[group]
        lift = HANGING.get(key, 0)
        if lift: level = 0
        p = place(row, i, x, z, facing, group)
        delta = level + lift - p['elevation']
        p.update(frontFacing=FACES[facing], upwardsFacing='up', platformHeight=level,
                 suspended=lift, elevation=level+lift)
        p['controller'][1] += delta
        for m in p.get('controllerMarkers', []):
            m['displayNameKey'] = 'block.' + m['id'].replace(':', '.')
            m['controller'][1] += delta
            for j in (1,4): m['bounds'][j] += delta
        r = Court(key, x, z, facing, group, level, lift, w, d, h, side, front, rear, p)
        p['courtBounds'] = list(r.rect(r.left-side, r.start-front, r.right+side, r.end+rear))
        p['forecourt'] = list(r.at(0, r.start-front+(4 if group in ('mill','atelier') else 7)))
        self.courts.append(r)
        return r

    def workshops(self):
        for a, north, south in [
            (-1, [136]*6, [136]*6+[171,172]),
            ( 1, [41]*6, [42,42,43,44,70,78,79,80]),
            (-2, [27]*8, [27,27,2,15,7,68,123,125]),
            ( 2, [88,89,90,96,103,104,118,177], [197]*4+[198,198,185,186]),
            (-3, [243,244,254,256,257,239], []),
            ( 3, [147]*3+[159]*3+[152]*2, [152,213,218,220,225,225,225,255]),
        ]:
            axis = LANES[abs(a)-1] * (1 if a>0 else -1)
            for sign, keys in ((-1,north),(1,south)):
                for j, key in enumerate(keys):
                    self.add(key, axis + (37 if j%2 else -37), sign*(42+48*(j//2)),
                             W if j%2 else E, 'mill')
        for x,key in zip([-192,-142,-92,-42,42,92,142,192], [23,26,234,252,253,215,215,215]):
            self.add(key,x,571,N,'atelier')

    def inner(self):
        for z, front, west, east in [
            (-339,S,[6,3,11],[91,93,94]), (-530,N,[12,67,46],[92,92,92]),
            (-715,S,[45,48,49],[95,98,210]), (339,N,[122,124,214],[199,199,200]),
            (530,S,[208,208,173],[150,190,194]), (715,N,[231,235,238],[195,196,193]),
        ]:
            for sign, keys in ((-1, west),(1,east)):
                for x,key in zip((326,514,704),keys):
                    self.add(key,x*sign,z,front,'grove',2+key%4)
        for x,key in [(-158,128),(0,132),(158,126)]:
            self.add(key,x,-716,N,'grove',5)
        for x,key in [(-158,227),(0,246),(158,202)]:
            self.add(key,x,723,N,'grove',4)
        for x,z in [(-828,-113),(828,-113),(828,113)]:
            self.add(224,x,z,S if z<0 else N,'grove',3)

    def highlands(self):
        # Two staggered ranks on each arm face the central streets. Leave the
        # diagonal sight lines free for the frozen streams coming down the hills.
        rows = [
            [14,13,55,54,22,24,4,47,52,50],
            [100,101,149,187,178,176,175,74,228,241],
            [133,121,129,130,201,209,131,222,248,242],
            [137,73,72,69,250,191,97,99,247,0],
        ]
        spots = [(-712,-1107),(-240,-1139),(240,-1118),(720,-1146),
                 (-1228,-1658),(-733,-1640),(-249,-1678),(260,-1647),(743,-1681),(1244,-1650)]
        peaks = [[127,174,226,249,53],[189,192,237,240,245],
                 [236,188,230,251,232],[233,223,5,229,71]]
        summits = [(-1688,-2400),(-846,-2248),(0,-2492),(855,-2260),(1688,-2416)]
        for n in range(4):
            for j,(key,pt) in enumerate(zip(rows[n],spots,strict=True)):
                if not key: continue
                self.add(key,*turn(*pt,n),N if key in FIXED else (n+2)%4,'ridge',6+2*((j+n)%3))
            for i,(key,pt) in enumerate(zip(peaks[n],summits,strict=True)):
                self.add(key,*turn(*pt,n),N if key in FIXED else (n+2)%4,'peak',10+2*((n+i)%3))

    def street(self,x,z,X,Z,r=6):
        assert x==X or z==Z
        self.paths.append([min(x,X),min(z,Z),max(x,X),max(z,Z),r])

    def network(self):
        for side in (-1,1):
            self.street(side*226,-907,side*226,907,6)
            self.street(0,side*235,side*906,side*235,7)
            for z in (427,622):
                for sign in (-1,1):
                    self.street(sign*226,z*side,sign*906,z*side,7)
            self.street(0,side*835,0,side*2190,10)
            self.street(0,0,side*2190,0,10)
            for x in LANES:
                self.street(side*x,-235,side*x,235,10)
            for n in range(4):
                x,z=turn(0,-AVENUES[0],n)
                self.street(x,z,*turn(side*AVENUES[0],-AVENUES[0],n),9)
                for edge in AVENUES[1:]:
                    self.street(*turn(0,-edge,n),*turn(side*edge,-edge,n),8)
        self.street(-226,-834,226,-834,6)
        self.street(-226,523,226,523,7)
        self.street(-226,622,226,622,7)
        self.street(-226,834,226,834,6)
        self.street(0,-260,0,257,10)
        # Every private arrival has its own straight connection. Even fixed-north
        # controllers on an east or west slope keep a level approach.
        for r in self.courts:
            x,z=r.plot['forecourt']
            if r.group in ('ridge','peak'):
                n = (r.n+2)%4
                a,b=turn(r.x,r.z,-n%4)
                target=1952 if r.group=='peak' else (906 if abs(b)<1388 else 1388)
                self.street(x,z,*turn(a,-target,n),7)
            elif r.group=='mill': self.street(x,z,r.x+(37 if r.n==E else -37),z,4)
            elif r.group=='atelier': self.street(x,z,x,523,4)
            elif r.group=='grove':
                cross=min((-834,-622,-427,-235,0,235,427,622,834),key=lambda d:abs(z-d))
                self.street(x,z,x,cross,5)

    def output(self):
        sites=sorted((r.plot for r in self.courts),
                     key=lambda p:(('early','mid','late').index(p['stage']),p['id'],p['slotIndex']))
        plan=dict(schemaVersion=1,bounds=[-HALF,-HALF,HALF-1,HALF-1],aeBounds=[-64,-64,64,64],
                  aeForecourt=[0,8],plots=sites,workshops=[],streets=self.paths,
                  maxStructureHeight=max(p['size'][1]+p['elevation']+1 for p in sites))
        return plan,dict(schemaVersion=1,reservations=list(self.rows.values()),effectiveSharedIds=[])

    def check(self):
        assert self.places=={k:r['copies'] for k,r in self.rows.items()}
        for i,r in enumerate(self.courts):
            assert max(map(abs,r.box))<HALF-24, (r.number,r.box)
            for t in self.courts[:i]:
                assert distance(r.box,t.box)>2,(r.number,t.number,r.box,t.box)
            for x,z,X,Z,h in self.paths:
                assert distance(boundary(r.plot),(x-h,z-h,X+h,Z+h))>2,('road',r.number,boundary(r.plot),(x,z,X,Z,h))
        gaps={}
        for cutoff,minimum in [(95,210),(200,370),(300,820)]:
            big=[r for r in self.courts if max(r.w,r.h,r.d)>=cutoff]
            gap,k,j=min((distance(boundary(r.plot),boundary(t.plot)),r.number,t.number)
                        for i,r in enumerate(big) for t in big[:i])
            assert gap>=minimum,(cutoff,gap,k,j)
            gaps[cutoff]=round(gap,1)
        return gaps

if __name__=='__main__':
    town=Town()
    print(town.check())
